use anyhow::Context;
use sqlx::postgres::PgPoolOptions;
use std::{net::SocketAddr, process::ExitCode, sync::Arc};
use tokio::net::TcpListener;

use odometrix_api::{
    config::Config,
    db::{self, pool::create_pool, timescale::ExtensionUpdate},
    ingestion, keys, logging,
    middleware::auth::{AppState, JwtKeys},
    routes, services,
};

#[tokio::main]
async fn main() -> ExitCode {
    logging::run(run()).await
}

async fn run() -> anyhow::Result<()> {
    tracing::info!(version = env!("CARGO_PKG_VERSION"), "api starting");
    let mut config = Config::from_env().context("loading configuration from the environment")?;
    if config.is_production() && config.allow_insecure_lan_http_auth {
        tracing::warn!(
            setting = "ALLOW_INSECURE_LAN_HTTP_AUTH",
            "insecure LAN HTTP auth enabled; browser credentials and telemetry may be intercepted on this LAN; use HTTPS behind an authenticated gateway whenever possible"
        );
    }
    update_timescale_extension(&config.database_url).await;
    let pool = create_pool(&config.database_url)
        .await
        .context("connecting to the database")?;
    tracing::info!("database connected");

    let migration_pool = PgPoolOptions::new()
        .max_connections(1)
        .after_connect(|connection, _| {
            Box::pin(async move {
                sqlx::query("SET search_path = public, odometrix, timeseries")
                    .execute(connection)
                    .await?;
                Ok(())
            })
        })
        .connect(&config.database_url)
        .await
        .context("connecting the migration connection")?;
    let migration = db::migrations::run_current_migrations(&migration_pool)
        .await
        .context("applying database migrations")?;
    migration_pool.close().await;
    tracing::info!(
        latest_version = migration.latest_version,
        "database schema is current"
    );

    match services::backups::reconcile_running_runs(&pool).await {
        Ok(count) if count > 0 => {
            tracing::warn!(count, "backup running jobs reconciled after API startup")
        }
        Ok(_) => {}
        Err(error) => tracing::error!(error = %error, "backup running job reconciliation failed"),
    }
    match services::restore_jobs::reconcile_completed_jobs(&pool, &config).await {
        Ok(()) => tracing::debug!("restore job journal reconciled"),
        Err(error) => tracing::error!(error = %error, "restore job journal reconciliation failed"),
    }
    match services::backups::reconcile_local_catalog(&pool, &config).await {
        Ok(count) if count > 0 => {
            tracing::info!(count, "local backup catalog reconciled from disk")
        }
        Ok(_) => {}
        Err(error) => tracing::error!(error = %error, "local backup catalog reconciliation failed"),
    }

    routes::dashboards::seed_defaults(&pool)
        .await
        .context("seeding dashboard defaults")?;
    tracing::debug!("dashboard defaults seeded");
    services::chart_registry::seed_defaults(&pool)
        .await
        .context("seeding chart defaults")?;
    tracing::debug!("chart defaults seeded");

    services::external_connections::ensure_defaults(&pool)
        .await
        .context("ensuring external connection defaults")?;
    tracing::debug!("external connection defaults ensured");

    let active_keys = keys::bootstrap_keys(
        &pool,
        config.jwt_secret.clone(),
        config.jwt_public_key.clone(),
        config.age_encryption_key.clone(),
    )
    .await
    .context("bootstrapping application keys")?;
    tracing::debug!(
        key_source = config.cryptographic_key_source(),
        database_key_shared_fate = config.cryptographic_key_source() == "database",
        "application cryptographic keys ready"
    );

    let jwt_keys = Arc::new(
        JwtKeys::new(&active_keys.jwt_private_pem, &active_keys.jwt_public_pem)
            .context("loading the JWT signing keys")?,
    );

    let redis = redis::Client::open(config.redis_url.clone()).context("parsing the Redis URL")?;
    services::redis_health::ping(&redis).await.map_err(|error| {
        anyhow::anyhow!(
            "secure session store unavailable; Redis authentication failed or Redis is unreachable: {error}"
        )
    })?;
    tracing::info!("secure session store ready");

    let age_key = active_keys.age_key;
    config.age_encryption_key = Some(age_key.clone());

    let charge_identity_backfill_config =
        services::charge_payload_identity::BackfillConfig::from_env()
            .context("loading charge payload identity backfill settings")?;

    // Before the workers start, so a capture that was running across a
    // restart keeps recording from the first frame.
    services::ingestion_capture::init(pool.clone())
        .await
        .context("initialising ingestion capture")?;

    maybe_start_embedded_oem_dev_api(&config).await;

    let supervisor =
        ingestion::start_workers(pool.clone(), redis.clone(), age_key.clone(), config.clone())
            .await
            .context("starting ingestion workers")?;
    // start_workers has already read this flag and rejected an invalid value,
    // so this read cannot newly fail.
    let rivian_workers_enabled =
        ingestion::rivian_workers_enabled().context("reading the Rivian workers setting")?;
    tracing::info!(
        environment = config.odometrix_env.as_deref().unwrap_or("unset"),
        port = config.port,
        rivian_workers_enabled,
        log_filter = std::env::var("RUST_LOG")
            .as_deref()
            .unwrap_or(logging::DEFAULT_FILTER),
        "effective configuration"
    );

    let state = AppState {
        pool: pool.clone(),
        redis: redis.clone(),
        jwt_keys,
        age_key: age_key.clone(),
        config: config.clone(),
        nominatim_cache: Arc::new(tokio::sync::RwLock::new(std::collections::HashMap::new())),
        supervisor,
        resources: Default::default(),
    };
    let _backup_scheduler = services::backups::start_backup_scheduler(pool.clone(), config.clone());
    let _basemap_cache_maintenance = services::basemap_cache::start_maintenance(redis.clone());
    let _restore_job_reconciler =
        services::restore_jobs::start_reconciler(pool.clone(), config.clone());
    let _weather_enrichment_worker =
        services::weather_enrichment::start_worker(pool.clone(), age_key.clone());
    let _trip_enrichment_reconciler =
        services::trip_enrichment::start_reconciliation_worker(pool.clone());
    let _security_audit_retention = services::security_audit::start_retention_worker(pool.clone());
    let _charge_identity_backfill = services::charge_payload_identity::start_worker(
        pool.clone(),
        charge_identity_backfill_config,
    );
    tracing::info!("background tasks started");

    let docs_state = state.clone();
    let mut app = routes::build_router(state);
    if let Ok(docs_dir) = std::env::var("ODOMETRIX_DOCS_DIST_DIR") {
        let docs_root = std::path::PathBuf::from(&docs_dir);
        let docs_html_dir = if docs_root.join("docs").is_dir() {
            docs_root.join("docs")
        } else {
            docs_root.clone()
        };
        if docs_html_dir.is_dir() {
            tracing::info!(dir = %docs_html_dir.display(), "serving admin-protected docs at /docs");
            let docs_index = docs_html_dir.join("index.html");
            let docs_service = tower_http::services::ServeDir::new(&docs_html_dir)
                .append_index_html_on_directories(true);
            let docs_auth_layer =
                axum::middleware::from_fn_with_state(docs_state.clone(), require_admin_docs_auth);
            let docs_router = axum::Router::new()
                .fallback_service(docs_service)
                .layer(docs_auth_layer.clone());
            app = app
                .route(
                    "/docs/",
                    axum::routing::get_service(tower_http::services::ServeFile::new(&docs_index))
                        .layer(docs_auth_layer),
                )
                .nest("/docs", docs_router);

            let assets_dir = docs_root.join("assets");
            if assets_dir.is_dir() {
                let assets_service = tower_http::services::ServeDir::new(&assets_dir);
                let assets_router = axum::Router::new().fallback_service(assets_service).layer(
                    axum::middleware::from_fn_with_state(
                        docs_state.clone(),
                        require_admin_docs_auth,
                    ),
                );
                app = app.nest("/assets", assets_router);
            }

            // Docusaurus references root-level static files (favicon, logos,
            // search indexes). When no bundled web app owns the root, serve
            // them from the docs build behind the same admin docs auth.
            if std::env::var("ODOMETRIX_WEB_DIST_DIR").is_err() {
                let root_service = tower_http::services::ServeDir::new(&docs_root);
                app =
                    app.fallback_service(axum::Router::new().fallback_service(root_service).layer(
                        axum::middleware::from_fn_with_state(docs_state, require_admin_docs_auth),
                    ));
            }
        } else {
            tracing::warn!(
                dir = %docs_html_dir.display(),
                "ODOMETRIX_DOCS_DIST_DIR is set but directory was not found; skipping /docs"
            );
        }
    }
    if let Ok(admin_dir) = std::env::var("ODOMETRIX_ADMIN_DIST_DIR") {
        let admin_dir = std::path::PathBuf::from(admin_dir);
        let admin_index = admin_dir.join("index.html");
        if admin_index.is_file() {
            tracing::info!(dir = %admin_dir.display(), "serving Leptos admin app at /admin/");
            let admin_connect_src = if config.is_production() {
                "connect-src 'self' wss:;"
            } else {
                "connect-src 'self' https: wss: ws:;"
            };
            let admin_csp_value = http::HeaderValue::from_str(&format!(
                "default-src 'self'; img-src 'self' data: blob:; \
                 style-src 'self' 'unsafe-inline'; \
                 script-src 'self' 'unsafe-inline' 'wasm-unsafe-eval'; \
                 {admin_connect_src} font-src 'self' data:; \
                 frame-ancestors 'none'"
            ))
            .expect("static admin CSP header must be valid");
            let admin_csp = axum::middleware::from_fn(
                move |req: axum::extract::Request, next: axum::middleware::Next| {
                    let csp = admin_csp_value.clone();
                    async move {
                        let mut response = next.run(req).await;
                        response
                            .headers_mut()
                            .insert(http::header::CONTENT_SECURITY_POLICY, csp);
                        response
                    }
                },
            );
            let admin_service = tower_http::services::ServeDir::new(&admin_dir)
                .not_found_service(tower_http::services::ServeFile::new(&admin_index));
            let admin_router = axum::Router::new()
                .fallback_service(admin_service)
                .layer(admin_csp.clone());
            app = app
                .route(
                    "/admin",
                    axum::routing::get(|| async { axum::response::Redirect::temporary("/admin/") }),
                )
                .route(
                    "/admin/",
                    axum::routing::get_service(tower_http::services::ServeFile::new(&admin_index))
                        .layer(admin_csp),
                )
                .nest("/admin", admin_router);
        } else {
            tracing::warn!(
                dir = %admin_dir.display(),
                "ODOMETRIX_ADMIN_DIST_DIR is set but index.html was not found; skipping /admin/"
            );
        }
    }
    if let Ok(web_dir) = std::env::var("ODOMETRIX_WEB_DIST_DIR") {
        let web_dir = std::path::PathBuf::from(web_dir);
        let index_file = web_dir.join("index.html");
        if index_file.is_file() {
            tracing::info!(dir = %web_dir.display(), "serving bundled web app");
            let static_service = tower_http::services::ServeDir::new(&web_dir)
                .not_found_service(tower_http::services::ServeFile::new(&index_file));
            app = app.fallback_service(static_service);
        } else {
            tracing::warn!(
                dir = %web_dir.display(),
                "ODOMETRIX_WEB_DIST_DIR is set but index.html was not found; skipping web app serving"
            );
        }
    }

    if std::env::var("ODOMETRIX_WEB_DIST_DIR").is_err() {
        app = app
            .route("/", axum::routing::get(public_landing_page))
            .route("/privacy", axum::routing::get(public_privacy_page))
            .route("/terms", axum::routing::get(public_terms_page))
            .route(
                "/delete-account",
                axum::routing::get(public_delete_account_page),
            );
    }

    // Apply baseline security headers across routes mounted after `build_router`
    // (such as /admin/, /docs/, and public legal pages) without overriding
    // route-specific CSP or X-Frame-Options values.
    app = app
        .layer(
            tower_http::set_header::SetResponseHeaderLayer::if_not_present(
                http::header::STRICT_TRANSPORT_SECURITY,
                http::HeaderValue::from_static("max-age=31536000; includeSubDomains"),
            ),
        )
        .layer(
            tower_http::set_header::SetResponseHeaderLayer::if_not_present(
                http::header::X_CONTENT_TYPE_OPTIONS,
                http::HeaderValue::from_static("nosniff"),
            ),
        )
        .layer(
            tower_http::set_header::SetResponseHeaderLayer::if_not_present(
                http::header::X_FRAME_OPTIONS,
                http::HeaderValue::from_static("DENY"),
            ),
        )
        .layer(
            tower_http::set_header::SetResponseHeaderLayer::if_not_present(
                http::header::REFERRER_POLICY,
                http::HeaderValue::from_static("no-referrer"),
            ),
        )
        .layer(tower_http::request_id::PropagateRequestIdLayer::x_request_id())
        .layer(tower_http::request_id::SetRequestIdLayer::x_request_id(
            tower_http::request_id::MakeRequestUuid,
        ));

    let addr: SocketAddr = format!(
        "{}:{}",
        config.origin_bind.odometrix_bind_address, config.port
    )
    .parse()
    .context("parsing the API listen address")?;
    let listener = TcpListener::bind(addr)
        .await
        .with_context(|| format!("binding {addr}"))?;
    tracing::info!(listen_addr = %addr, "api listening");
    let (shutdown_tx, shutdown_rx) = tokio::sync::oneshot::channel::<()>();
    let serve = std::future::IntoFuture::into_future(
        axum::serve(
            listener,
            app.into_make_service_with_connect_info::<SocketAddr>(),
        )
        .with_graceful_shutdown(async move {
            let _ = shutdown_rx.await;
        }),
    );
    tokio::pin!(serve);
    tokio::select! {
        result = &mut serve => result.context("serving HTTP")?,
        signal = logging::shutdown_signal() => {
            tracing::info!(signal, "shutdown signal received; draining connections");
            let _ = shutdown_tx.send(());
            match tokio::time::timeout(std::time::Duration::from_secs(20), &mut serve).await {
                Ok(result) => result.context("serving HTTP during graceful shutdown")?,
                Err(_) => tracing::warn!("graceful shutdown drain timed out after 20s; exiting"),
            }
        }
    }
    Ok(())
}

async fn public_landing_page() -> axum::response::Html<&'static str> {
    axum::response::Html(
        "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Odometrix</title><style>body{font-family:system-ui,-apple-system,sans-serif;max-width:680px;margin:48px auto;padding:0 20px;line-height:1.5;color:#111;background:#f8fafc}a{color:#2563eb;margin-right:16px}h1{margin-bottom:8px}</style></head><body><h1>Odometrix</h1><p>Multi-vehicle telemetry API service.</p><p><a href=\"/privacy\">Privacy Policy</a><a href=\"/terms\">Terms of Service</a><a href=\"/delete-account\">Account Deletion</a></p></body></html>",
    )
}

async fn public_privacy_page() -> axum::response::Html<&'static str> {
    axum::response::Html(
        "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Privacy Policy — Odometrix</title><style>body{font-family:system-ui,-apple-system,sans-serif;max-width:720px;margin:48px auto;padding:0 20px;line-height:1.6;color:#111;background:#f8fafc}a{color:#2563eb}</style></head><body><h1>Odometrix Privacy Policy</h1><p>Odometrix processes your account email, encrypted vehicle provider credentials, vehicle identifiers, and vehicle telemetry (including trip routes, charging sessions, and health metrics) solely to provide the Odometrix telemetry service.</p><p>We do not sell personal data or include third-party advertising trackers. External feature requests (weather, geocoding, and basemap tiles) are proxied through our server.</p><p>You may delete your account and associated data at any time from the app under Settings &rarr; Account, or see <a href=\"/delete-account\">Account Deletion</a>.</p><p><a href=\"/\">Back</a></p></body></html>",
    )
}

async fn public_terms_page() -> axum::response::Html<&'static str> {
    axum::response::Html(
        "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Terms of Service — Odometrix</title><style>body{font-family:system-ui,-apple-system,sans-serif;max-width:720px;margin:48px auto;padding:0 20px;line-height:1.6;color:#111;background:#f8fafc}a{color:#2563eb}</style></head><body><h1>Odometrix Terms of Service</h1><p>Odometrix beta is provided as-is without warranty of uninterrupted availability. You are responsible for safeguarding your account credentials and complying with the terms of any connected vehicle provider.</p><p>See our <a href=\"/privacy\">Privacy Policy</a> and <a href=\"/delete-account\">Account Deletion</a> instructions.</p><p><a href=\"/\">Back</a></p></body></html>",
    )
}

async fn public_delete_account_page() -> axum::response::Html<&'static str> {
    axum::response::Html(
        "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Delete Account — Odometrix</title><style>body{font-family:system-ui,-apple-system,sans-serif;max-width:720px;margin:48px auto;padding:0 20px;line-height:1.6;color:#111;background:#f8fafc}a{color:#2563eb}code{background:#e2e8f0;padding:2px 6px;border-radius:4px}</style></head><body><h1>Delete Your Odometrix Account</h1><p>You can permanently delete your account and associated data directly inside the Odometrix mobile app under <strong>Settings &rarr; Account &rarr; Delete Account</strong>.</p><p>Alternatively, authenticated clients can call <code>DELETE /v1/auth/account</code> with password confirmation (or <code>confirm_email</code> for SSO-only accounts). Deletion revokes all active sessions and removes your user record, preferences, custom themes, and account memberships.</p><p><a href=\"/\">Back</a></p></body></html>",
    )
}

fn extract_docs_token(headers: &axum::http::HeaderMap) -> Option<String> {
    if let Some(auth) = headers
        .get(axum::http::header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
    {
        if let Some(bearer) = auth.strip_prefix("Bearer ").map(str::trim) {
            if !bearer.is_empty() {
                return Some(bearer.to_owned());
            }
        }
    }
    headers
        .get(axum::http::header::COOKIE)
        .and_then(|v| v.to_str().ok())
        .and_then(|cookies| {
            cookies
                .split(';')
                .find_map(|part| part.trim().strip_prefix("odometrix_docs_token="))
                .map(str::trim)
                .filter(|v| !v.is_empty())
                .map(str::to_owned)
        })
}

async fn require_admin_docs_auth(
    axum::extract::State(state): axum::extract::State<AppState>,
    req: axum::extract::Request,
    next: axum::middleware::Next,
) -> Result<axum::response::Response, http::StatusCode> {
    let token = extract_docs_token(req.headers()).ok_or(http::StatusCode::UNAUTHORIZED)?;
    let mut validation = jsonwebtoken::Validation::new(jsonwebtoken::Algorithm::RS256);
    validation.set_issuer(&["odometrix.app"]);
    validation.leeway = 0;
    let claims = jsonwebtoken::decode::<odometrix_api::middleware::auth::Claims>(
        &token,
        &state.jwt_keys.decoding,
        &validation,
    )
    .map_err(|_| http::StatusCode::UNAUTHORIZED)?
    .claims;

    odometrix_api::services::sessions::require_enabled_session(&state.pool, &claims)
        .await
        .map_err(|_| http::StatusCode::UNAUTHORIZED)?;

    let row: Option<(String, bool)> =
        sqlx::query_as("SELECT role, is_disabled FROM odometrix.users WHERE id = $1")
            .bind(claims.sub)
            .fetch_optional(&state.pool)
            .await
            .map_err(|_| http::StatusCode::INTERNAL_SERVER_ERROR)?;

    match row {
        Some((role, false)) if matches!(role.as_str(), "admin" | "super_user") => {}
        _ => return Err(http::StatusCode::FORBIDDEN),
    }

    let mut response = next.run(req).await;
    response.headers_mut().insert(
        http::header::X_FRAME_OPTIONS,
        http::HeaderValue::from_static("SAMEORIGIN"),
    );
    // Docusaurus ships small inline bootstrap scripts (theme/color mode).
    response.headers_mut().insert(
        http::header::CONTENT_SECURITY_POLICY,
        http::HeaderValue::from_static(
            "default-src 'self'; img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; \
             script-src 'self' 'unsafe-inline'; connect-src 'self'; font-src 'self' data:; \
             frame-ancestors 'self'",
        ),
    );
    Ok(response)
}

/// Brings the TimescaleDB extension up to the server's version before any
/// pool loads the old library. A failure leaves the installed version, and
/// startup continues: that works while the image still ships the installed
/// version's library, as each image does for a window of older releases.
async fn update_timescale_extension(database_url: &str) {
    match db::timescale::update_timescaledb_extension(database_url).await {
        Ok(ExtensionUpdate::Updated { from, to }) => {
            tracing::info!(from = %from, to = %to, "timescaledb extension updated")
        }
        Ok(ExtensionUpdate::Current { version }) => {
            tracing::debug!(version = %version, "timescaledb extension is current")
        }
        Ok(ExtensionUpdate::NewerThanServer {
            installed,
            available,
        }) => tracing::warn!(
            installed = %installed,
            available = %available,
            "timescaledb extension is newer than the database server ships; use the newer database image"
        ),
        Ok(ExtensionUpdate::NotInstalled) => {}
        Err(error) => tracing::warn!(
            error = %error,
            "timescaledb extension update failed; continuing on the installed version"
        ),
    }
}

/// Starts the in-process OEM Dev API emulator on loopback when explicitly
/// enabled via `OEM_DEV_API_AUTOSTART=true` in a non-production environment.
async fn maybe_start_embedded_oem_dev_api(config: &Config) {
    if !config.oem_providers.oem_dev_api_autostart {
        return;
    }
    let Some(base_url) = config.effective_oem_dev_api_base_url() else {
        tracing::warn!(
            "OEM_DEV_API_AUTOSTART is ignored because OEM_DEV_API_BASE_URL is unset or ODOMETRIX_ENV=production"
        );
        return;
    };
    let Ok(parsed) = url::Url::parse(base_url) else {
        tracing::warn!(
            base_url,
            "invalid OEM_DEV_API_BASE_URL for embedded autostart"
        );
        return;
    };
    let port = parsed.port_or_known_default().unwrap_or(3010);
    let ip: std::net::IpAddr = match parsed.host_str() {
        Some("127.0.0.1") | Some("localhost") => std::net::Ipv4Addr::LOCALHOST.into(),
        Some("::1") | Some("[::1]") => std::net::Ipv6Addr::LOCALHOST.into(),
        other => {
            tracing::warn!(
                host = ?other,
                "OEM_DEV_API_AUTOSTART only binds loopback hosts (127.0.0.1, localhost, ::1)"
            );
            return;
        }
    };
    let addr = SocketAddr::new(ip, port);
    let listener = match TcpListener::bind(addr).await {
        Ok(l) => l,
        Err(error) => {
            tracing::warn!(%addr, error = %error, "embedded OEM dev API bind failed; continuing");
            return;
        }
    };
    let state = odometrix_api::oem_dev_api::OemDevState::new();
    let tick_state = state.clone();
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(std::time::Duration::from_secs(2));
        loop {
            interval.tick().await;
            let _ = tick_state.step_seconds(2.0).await;
        }
    });
    tokio::spawn(async move {
        if let Err(error) =
            axum::serve(listener, odometrix_api::oem_dev_api::build_router(state)).await
        {
            tracing::error!(error = %error, "embedded OEM dev API server exited");
        }
    });
    tracing::info!(%addr, "embedded OEM dev API emulator listening");
}
