use axum::{
    extract::{Path, Query, State},
    routing::{get, patch, post},
    Json, Router,
};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use sqlx::Row;
use uuid::Uuid;

use crate::{
    db::users::{
        can_manage_user, get_user_role, require_admin_or_super_user, require_super_user, UserRole,
    },
    errors::AppError,
    middleware::auth::{AppState, AuthUser},
    routes::users_support::{parse_membership_role, parse_role},
    services::security_audit::SecurityAuditEvent,
    services::{authentication_settings, oidc},
};

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/admin/overview", get(admin_overview))
        .route("/admin/audit-events", get(list_audit_events))
        .route(
            "/admin/docs-session",
            post(create_admin_docs_session).delete(clear_admin_docs_session),
        )
        .route("/admin/users", get(list_users))
        .route("/admin/vehicles", get(list_admin_vehicle_options))
        .route("/admin/fleet", get(list_admin_fleet))
        .route(
            "/admin/account-invitations",
            get(list_account_invitations).post(create_account_invitation),
        )
        .route(
            "/admin/account-invitations/{id}",
            axum::routing::delete(revoke_account_invitation),
        )
        .route("/admin/users/{id}", patch(update_user).delete(delete_user))
        .route("/admin/users/{id}/detail", get(get_user_detail))
        .route("/admin/imports", get(list_user_imports))
        .route(
            "/admin/users/{id}/vehicles",
            get(list_user_vehicle_memberships),
        )
        .route("/admin/users/{id}/invites", get(list_user_invites))
        .route(
            "/admin/users/{id}/invites/{invite_id}/revoke",
            post(revoke_user_invite),
        )
        .route(
            "/admin/users/{id}/vehicles/{vehicle_id}",
            post(grant_user_vehicle_membership)
                .patch(update_user_vehicle_membership)
                .delete(remove_user_vehicle_membership),
        )
}

pub fn import_router() -> Router<AppState> {
    Router::new().route(
        "/admin/users/{id}/import-riviamigo",
        post(import_riviamigo_for_user),
    )
}

#[derive(Deserialize)]
struct PaginationQuery {
    limit: Option<i64>,
    offset: Option<i64>,
}

fn clamp_pagination(limit: Option<i64>, offset: Option<i64>) -> (i64, i64) {
    let limit = limit.unwrap_or(50).clamp(1, 200);
    let offset = offset.unwrap_or(0).max(0);
    (limit, offset)
}

fn escape_like(input: &str) -> String {
    input
        .replace('\\', "\\\\")
        .replace('%', "\\%")
        .replace('_', "\\_")
}

#[derive(Deserialize)]
struct ListUsersQuery {
    search: Option<String>,
    limit: Option<i64>,
    offset: Option<i64>,
}

#[derive(Deserialize)]
struct CreateAccountInvitationBody {
    email: String,
    #[serde(default)]
    vehicle_ids: Option<Vec<Uuid>>,
    /// Legacy clients may continue sending one vehicle.
    vehicle_id: Option<Uuid>,
    expires_in_days: Option<i32>,
    auth_methods: Option<String>,
}

#[derive(Deserialize)]
struct UpdateUserBody {
    email: Option<String>,
    role: Option<String>,
    is_disabled: Option<bool>,
    plan_tier: Option<String>,
    max_vehicles: Option<i32>,
}

fn validate_max_vehicles(value: i32) -> Result<i32, AppError> {
    if (1..=1000).contains(&value) {
        Ok(value)
    } else {
        Err(AppError::Validation(
            "max_vehicles must be between 1 and 1000".into(),
        ))
    }
}

fn validate_plan_tier(value: &str) -> Result<String, AppError> {
    let normalized = value.trim().to_ascii_lowercase();
    if matches!(
        normalized.as_str(),
        "free" | "pro" | "fleet" | "self_hosted"
    ) {
        Ok(normalized)
    } else {
        Err(AppError::Validation(
            "plan_tier must be one of: free, pro, fleet, self_hosted".into(),
        ))
    }
}

#[derive(Deserialize)]
struct RepairMembershipBody {
    role: String,
}

async fn list_users(
    State(state): State<AppState>,
    auth: AuthUser,
    Query(query): Query<ListUsersQuery>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;

    let (limit, offset) = clamp_pagination(query.limit, query.offset);
    let search = query.search.unwrap_or_default().trim().to_string();
    let pattern = if search.is_empty() {
        "%".to_string()
    } else {
        format!("%{}%", escape_like(&search.to_lowercase()))
    };

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*)::BIGINT FROM odometrix.users u WHERE lower(u.email) LIKE $1 ESCAPE '\\'",
    )
    .bind(&pattern)
    .fetch_one(&state.pool)
    .await?;

    let rows = sqlx::query(
        "SELECT u.id, u.email, u.role, u.is_disabled, u.plan_tier, u.max_vehicles,
                u.signup_source, u.email_verified_at, u.created_at, u.updated_at,
                COUNT(vm.vehicle_id)::INT AS vehicle_count
         FROM odometrix.users u
         LEFT JOIN odometrix.vehicle_memberships vm ON vm.user_id = u.id
         WHERE lower(u.email) LIKE $1 ESCAPE '\\'
         GROUP BY u.id
         ORDER BY u.created_at DESC
         LIMIT $2 OFFSET $3",
    )
    .bind(pattern)
    .bind(limit)
    .bind(offset)
    .fetch_all(&state.pool)
    .await?;

    let users: Vec<serde_json::Value> = rows
        .into_iter()
        .map(|row| {
            serde_json::json!({
                "id": row.get::<Uuid, _>("id"),
                "email": row.get::<String, _>("email"),
                "role": row.get::<String, _>("role"),
                "is_disabled": row.get::<bool, _>("is_disabled"),
                "plan_tier": row.get::<String, _>("plan_tier"),
                "max_vehicles": row.get::<i32, _>("max_vehicles"),
                "signup_source": row.get::<String, _>("signup_source"),
                "email_verified_at": row.get::<Option<chrono::DateTime<chrono::Utc>>, _>("email_verified_at"),
                "vehicle_count": row.get::<i32, _>("vehicle_count"),
                "created_at": row.get::<chrono::DateTime<chrono::Utc>, _>("created_at"),
                "updated_at": row.get::<chrono::DateTime<chrono::Utc>, _>("updated_at"),
            })
        })
        .collect();

    Ok(Json(serde_json::json!({
        "users": users,
        "total": total,
        "limit": limit,
        "offset": offset,
    })))
}

async fn list_admin_vehicle_options(
    State(state): State<AppState>,
    auth: AuthUser,
    Query(query): Query<PaginationQuery>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let (limit, offset) = clamp_pagination(query.limit, query.offset);

    let rows = sqlx::query(
        "SELECT id, COALESCE(name, model) AS display_name, model
         FROM odometrix.vehicles
         ORDER BY created_at DESC
         LIMIT $1 OFFSET $2",
    )
    .bind(limit)
    .bind(offset)
    .fetch_all(&state.pool)
    .await?;

    let vehicles: Vec<serde_json::Value> = rows
        .into_iter()
        .map(|row| {
            serde_json::json!({
                "id": row.get::<Uuid, _>("id"),
                "display_name": row.get::<String, _>("display_name"),
                "model": row.get::<String, _>("model"),
            })
        })
        .collect();

    Ok(Json(serde_json::json!({
        "vehicles": vehicles,
        "limit": limit,
        "offset": offset,
    })))
}

async fn list_admin_fleet(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;

    let rows = sqlx::query(
        "SELECT v.id,
                COALESCE(v.name, v.model) AS display_name,
                v.model,
                v.provider,
                v.collection_paused,
                u.email AS owner_email,
                r.worker_health,
                r.last_seen_at,
                r.last_persisted_at
         FROM odometrix.vehicles v
         LEFT JOIN odometrix.users u ON u.id = v.user_id
         LEFT JOIN odometrix.vehicle_runtime_state r ON r.vehicle_id = v.id
         ORDER BY v.created_at DESC",
    )
    .fetch_all(&state.pool)
    .await?;

    let vehicles: Vec<serde_json::Value> = rows
        .into_iter()
        .map(|row| {
            serde_json::json!({
                "id": row.get::<Uuid, _>("id"),
                "display_name": row.get::<String, _>("display_name"),
                "model": row.get::<String, _>("model"),
                "provider": row.get::<String, _>("provider"),
                "collection_paused": row.get::<bool, _>("collection_paused"),
                "owner_email": row.get::<Option<String>, _>("owner_email"),
                "worker_health": row.get::<Option<String>, _>("worker_health"),
                "last_seen_at": row.get::<Option<chrono::DateTime<chrono::Utc>>, _>("last_seen_at"),
                "last_persisted_at": row.get::<Option<chrono::DateTime<chrono::Utc>>, _>("last_persisted_at"),
            })
        })
        .collect();

    Ok(Json(serde_json::json!({ "vehicles": vehicles })))
}

#[derive(Serialize, sqlx::FromRow)]
struct AccountInvitationPayload {
    id: Uuid,
    invitee_email: String,
    vehicle_id: Option<Uuid>,
    vehicle_name: Option<String>,
    vehicle_ids: Vec<Uuid>,
    vehicle_names: Vec<String>,
    expires_at: chrono::DateTime<chrono::Utc>,
    accepted_at: Option<chrono::DateTime<chrono::Utc>>,
    revoked_at: Option<chrono::DateTime<chrono::Utc>>,
    created_at: chrono::DateTime<chrono::Utc>,
    auth_methods: String,
}

async fn create_account_invitation(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(body): Json<CreateAccountInvitationBody>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let email = body.email.trim().to_lowercase();
    if email.is_empty() || !email.contains('@') {
        return Err(AppError::Validation("valid email required".into()));
    }
    let mut tx = state.pool.begin().await?;
    sqlx::query("SELECT pg_advisory_xact_lock(hashtextextended(lower($1), 0))")
        .bind(&email)
        .execute(&mut *tx)
        .await?;
    let mut vehicle_ids = body.vehicle_ids.unwrap_or_default();
    if vehicle_ids.is_empty() {
        if let Some(vehicle_id) = body.vehicle_id {
            vehicle_ids.push(vehicle_id);
        }
    }
    vehicle_ids.sort_unstable();
    vehicle_ids.dedup();
    let exists: bool =
        sqlx::query_scalar("SELECT EXISTS(SELECT 1 FROM odometrix.users WHERE lower(email) = $1)")
            .bind(&email)
            .fetch_one(&mut *tx)
            .await?;
    if exists {
        return Err(AppError::Validation("email already registered".into()));
    }
    let valid_vehicle_count: i64 =
        sqlx::query_scalar("SELECT COUNT(*) FROM odometrix.vehicles WHERE id = ANY($1)")
            .bind(&vehicle_ids)
            .fetch_one(&mut *tx)
            .await?;
    if valid_vehicle_count != vehicle_ids.len() as i64 {
        return Err(AppError::Validation(
            "one or more vehicles not found".into(),
        ));
    }
    let days = body.expires_in_days.unwrap_or(7);
    if !(1..=30).contains(&days) {
        return Err(AppError::Validation(
            "expires_in_days must be between 1 and 30".into(),
        ));
    }
    let settings = authentication_settings::load_effective(&mut *tx, &state.age_key).await?;
    let password_available = settings.password_login_enabled;
    let sso_available = settings.oidc_enabled && oidc::provider_configuration_ready(&settings);
    let auth_methods = match body.auth_methods.as_deref().map(str::trim) {
        None => match (password_available, sso_available) {
            (true, true) => "both",
            (true, false) => "password",
            (false, true) => "sso",
            (false, false) => {
                return Err(AppError::Validation(
                    "no authentication method is available".into(),
                ))
            }
        },
        Some("password") if password_available => "password",
        Some("sso") if sso_available => "sso",
        Some("both") if password_available && sso_available => "both",
        Some(_) => {
            return Err(AppError::Validation(
                "requested authentication method is unavailable".into(),
            ))
        }
    };
    let token = random_invitation_token();
    let token_hash = hash_token(&token);
    let expires_at = chrono::Utc::now() + chrono::Duration::days(i64::from(days));
    let legacy_vehicle_id = vehicle_ids.first().copied();
    let id: Uuid = sqlx::query_scalar(
        "INSERT INTO odometrix.account_invitations (invited_by, invitee_email, vehicle_id, token_hash, expires_at, auth_methods)
         VALUES ($1, $2, $3, $4, $5, $6) RETURNING id",
    )
    .bind(auth.user_id)
    .bind(&email)
    .bind(legacy_vehicle_id)
    .bind(token_hash)
    .bind(expires_at)
    .bind(auth_methods)
    .fetch_one(&mut *tx)
    .await
    .map_err(|error| match error {
        sqlx::Error::Database(ref db) if db.constraint() == Some("account_invitations_active_email_idx") => {
            AppError::Validation("an active invitation already exists for this email".into())
        }
        other => AppError::Database(other),
    })?;
    for vehicle_id in &vehicle_ids {
        sqlx::query("INSERT INTO odometrix.account_invitation_vehicles (invitation_id, vehicle_id) VALUES ($1, $2) ON CONFLICT DO NOTHING")
            .bind(id)
            .bind(vehicle_id)
            .execute(&mut *tx)
            .await?;
    }
    tx.commit().await?;
    tracing::info!(
        actor_user_id = %auth.user_id,
        invitation_id = %id,
        count = vehicle_ids.len(),
        "account invitation created"
    );
    audit_log(
        &state.pool,
        "account_invitation_created",
        auth.user_id,
        format!("invite_id={id} email={email}"),
    );
    Ok(Json(
        serde_json::json!({ "id": id, "invitee_email": email, "vehicle_id": legacy_vehicle_id, "vehicle_ids": vehicle_ids, "expires_at": expires_at, "auth_methods": auth_methods, "activation_token": token }),
    ))
}

async fn list_account_invitations(
    State(state): State<AppState>,
    auth: AuthUser,
    Query(query): Query<PaginationQuery>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let (limit, offset) = clamp_pagination(query.limit, query.offset);
    let invitations = sqlx::query_as::<_, AccountInvitationPayload>(
        "SELECT ai.id, ai.invitee_email, ai.vehicle_id,
                COALESCE(v.name, v.model) AS vehicle_name,
                COALESCE(array_agg(aiv.vehicle_id ORDER BY aiv.vehicle_id) FILTER (WHERE aiv.vehicle_id IS NOT NULL), ARRAY[]::uuid[]) AS vehicle_ids,
                COALESCE(array_agg(COALESCE(v2.name, v2.model) ORDER BY aiv.vehicle_id) FILTER (WHERE v2.id IS NOT NULL), ARRAY[]::text[]) AS vehicle_names,
                ai.expires_at, ai.accepted_at, ai.revoked_at, ai.created_at, ai.auth_methods
         FROM odometrix.account_invitations ai
         LEFT JOIN odometrix.vehicles v ON v.id = ai.vehicle_id
         LEFT JOIN odometrix.account_invitation_vehicles aiv ON aiv.invitation_id = ai.id
         LEFT JOIN odometrix.vehicles v2 ON v2.id = aiv.vehicle_id
         GROUP BY ai.id, v.name, v.model
         ORDER BY ai.created_at DESC
         LIMIT $1 OFFSET $2",
    )
    .bind(limit)
    .bind(offset)
    .fetch_all(&state.pool)
    .await?;
    Ok(Json(serde_json::json!({
        "invitations": invitations,
        "limit": limit,
        "offset": offset,
    })))
}

async fn revoke_account_invitation(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<Uuid>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    sqlx::query("UPDATE odometrix.account_invitations SET revoked_at = now(), updated_at = now() WHERE id = $1 AND accepted_at IS NULL")
        .bind(id).execute(&state.pool).await?;
    tracing::info!(
        actor_user_id = %auth.user_id,
        invitation_id = %id,
        "account invitation revoked"
    );
    audit_log(
        &state.pool,
        "account_invitation_revoked",
        auth.user_id,
        format!("invite_id={id}"),
    );
    Ok(Json(serde_json::json!({ "ok": true })))
}

fn random_invitation_token() -> String {
    use rand::Rng;
    (0..48)
        .map(|_| rand::thread_rng().sample(rand::distributions::Alphanumeric) as char)
        .collect()
}

fn hash_token(token: &str) -> Vec<u8> {
    Sha256::digest(token.as_bytes()).to_vec()
}

fn audit_log(pool: &sqlx::PgPool, event: &'static str, user_id: Uuid, detail: String) {
    let pool = pool.clone();
    tokio::spawn(async move {
        if let Err(error) = SecurityAuditEvent::success(event, Some(user_id))
            .target(detail)
            .record(&pool)
            .await
        {
            tracing::error!(error = %error, event, "account invitation audit record failed");
        }
    });
}

async fn update_user(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(target_user_id): Path<Uuid>,
    Json(body): Json<UpdateUserBody>,
) -> Result<Json<serde_json::Value>, AppError> {
    let actor_role = require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let target_role = get_user_role(&state.pool, target_user_id).await?;
    if !can_manage_user(actor_role, target_role) {
        return Err(AppError::Forbidden);
    }

    if let Some(role_value) = body.role.as_deref() {
        let new_role = parse_role(role_value)?;
        if !can_manage_user(actor_role, new_role) {
            return Err(AppError::Forbidden);
        }
        if target_user_id == auth.user_id
            && target_role == UserRole::SuperUser
            && new_role != UserRole::SuperUser
        {
            return Err(AppError::Validation(
                "cannot demote yourself from super_user".into(),
            ));
        }
    }

    if target_role == UserRole::SuperUser && body.is_disabled == Some(true) {
        let super_user_count: i64 = sqlx::query_scalar::<_, i64>(
            "SELECT COUNT(*) FROM odometrix.users WHERE role = 'super_user' AND is_disabled = FALSE",
        )
        .fetch_one(&state.pool)
        .await?;
        if super_user_count <= 1 {
            return Err(AppError::Validation(
                "cannot disable the last super_user".into(),
            ));
        }
    }

    let email = if let Some(raw_email) = body.email.as_deref() {
        let normalized = raw_email.trim().to_ascii_lowercase();
        if normalized.is_empty() || normalized.len() > 254 || !normalized.contains('@') {
            return Err(AppError::Validation("valid email required".into()));
        }
        Some(normalized)
    } else {
        None
    };
    let role_str = body
        .role
        .as_deref()
        .map(parse_role)
        .transpose()?
        .map(|role| role.as_str().to_string());
    let plan_tier = body
        .plan_tier
        .as_deref()
        .map(validate_plan_tier)
        .transpose()?;
    let max_vehicles = body.max_vehicles.map(validate_max_vehicles).transpose()?;

    let mut tx = state.pool.begin().await?;
    sqlx::query(
        "UPDATE odometrix.users
         SET email = COALESCE($2, email),
             role = COALESCE($3, role),
             is_disabled = COALESCE($4, is_disabled),
             plan_tier = COALESCE($5, plan_tier),
             max_vehicles = COALESCE($6, max_vehicles),
             updated_at = now()
         WHERE id = $1",
    )
    .bind(target_user_id)
    .bind(email)
    .bind(role_str)
    .bind(body.is_disabled)
    .bind(plan_tier)
    .bind(max_vehicles)
    .execute(&mut *tx)
    .await?;
    if body.is_disabled == Some(true) {
        crate::services::sessions::revoke_user_sessions(&mut tx, target_user_id).await?;
    }
    tx.commit().await?;
    if body.is_disabled == Some(true) {
        crate::services::sessions::invalidate_user_cache(target_user_id);
    }
    tracing::info!(
        actor_user_id = %auth.user_id,
        user_id = %target_user_id,
        email_changed = body.email.is_some(),
        role_changed = body.role.is_some(),
        is_disabled = body.is_disabled,
        "user updated by administrator"
    );
    support_audit(
        state.pool.clone(),
        "admin_user_update",
        Some(auth.user_id),
        format!("target_user_id={target_user_id}"),
    );

    Ok(Json(serde_json::json!({ "ok": true })))
}

async fn delete_user(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(target_user_id): Path<Uuid>,
) -> Result<Json<serde_json::Value>, AppError> {
    if auth.user_id == target_user_id {
        return Err(AppError::Validation("cannot delete yourself".into()));
    }
    require_super_user(&state.pool, auth.user_id).await?;
    let target_role = get_user_role(&state.pool, target_user_id).await?;
    if target_role == UserRole::SuperUser {
        let super_user_count: i64 = sqlx::query_scalar::<_, i64>(
            "SELECT COUNT(*) FROM odometrix.users WHERE role = 'super_user'",
        )
        .fetch_one(&state.pool)
        .await?;
        if super_user_count <= 1 {
            return Err(AppError::Validation(
                "cannot delete the last super_user".into(),
            ));
        }
    }

    let mut tx = state.pool.begin().await?;
    // user_preferences has historically not had an account FK. Clear it
    // before the custom-theme revisions so its deferred revision reference
    // cannot prevent the owner cleanup.
    sqlx::query("DELETE FROM odometrix.user_preferences WHERE user_id = $1")
        .bind(target_user_id)
        .execute(&mut *tx)
        .await?;
    sqlx::query("SELECT set_config('odometrix.allow_theme_revision_delete', 'on', true)")
        .execute(&mut *tx)
        .await?;
    sqlx::query(
        "DELETE FROM odometrix.user_theme_publications
         WHERE theme_id IN (
             SELECT id FROM odometrix.user_themes WHERE owner_id = $1
         )",
    )
    .bind(target_user_id)
    .execute(&mut *tx)
    .await?;
    sqlx::query(
        "DELETE FROM odometrix.user_theme_revisions
         WHERE theme_id IN (
             SELECT id FROM odometrix.user_themes WHERE owner_id = $1
         )",
    )
    .bind(target_user_id)
    .execute(&mut *tx)
    .await?;
    sqlx::query("DELETE FROM odometrix.user_themes WHERE owner_id = $1")
        .bind(target_user_id)
        .execute(&mut *tx)
        .await?;
    sqlx::query("DELETE FROM odometrix.users WHERE id = $1")
        .bind(target_user_id)
        .execute(&mut *tx)
        .await?;
    tx.commit().await?;
    crate::services::sessions::invalidate_user_cache(target_user_id);
    tracing::info!(
        actor_user_id = %auth.user_id,
        user_id = %target_user_id,
        "user deleted by administrator"
    );
    support_audit(
        state.pool.clone(),
        "admin_user_delete",
        Some(auth.user_id),
        format!("target_user_id={target_user_id}"),
    );

    Ok(Json(serde_json::json!({ "ok": true })))
}

async fn get_user_detail(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(target_user_id): Path<Uuid>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let user_row = sqlx::query(
        "SELECT id, email, role, is_disabled, created_at, updated_at
         FROM odometrix.users
         WHERE id = $1",
    )
    .bind(target_user_id)
    .fetch_optional(&state.pool)
    .await?
    .ok_or(AppError::NotFound)?;

    let memberships = list_user_memberships_payload(&state.pool, target_user_id).await?;
    let email = user_row.get::<String, _>("email");
    let invites = list_user_invites_payload(&state.pool, &email).await?;

    Ok(Json(serde_json::json!({
        "user": {
            "id": user_row.get::<Uuid, _>("id"),
            "email": email,
            "role": user_row.get::<String, _>("role"),
            "is_disabled": user_row.get::<bool, _>("is_disabled"),
            "created_at": user_row.get::<chrono::DateTime<chrono::Utc>, _>("created_at"),
            "updated_at": user_row.get::<chrono::DateTime<chrono::Utc>, _>("updated_at"),
        },
        "memberships": memberships,
        "invites": invites,
    })))
}

async fn list_user_vehicle_memberships(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(target_user_id): Path<Uuid>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let memberships = list_user_memberships_payload(&state.pool, target_user_id).await?;
    Ok(Json(serde_json::json!({ "memberships": memberships })))
}

async fn list_user_invites(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(target_user_id): Path<Uuid>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let email =
        sqlx::query_scalar::<_, Option<String>>("SELECT email FROM odometrix.users WHERE id = $1")
            .bind(target_user_id)
            .fetch_optional(&state.pool)
            .await?
            .flatten()
            .ok_or(AppError::NotFound)?;
    let invites = list_user_invites_payload(&state.pool, &email).await?;
    Ok(Json(serde_json::json!({ "invites": invites })))
}

async fn revoke_user_invite(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((target_user_id, invite_id)): Path<(Uuid, Uuid)>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let email =
        sqlx::query_scalar::<_, Option<String>>("SELECT email FROM odometrix.users WHERE id = $1")
            .bind(target_user_id)
            .fetch_optional(&state.pool)
            .await?
            .flatten()
            .ok_or(AppError::NotFound)?;

    sqlx::query(
        "UPDATE odometrix.vehicle_invites
         SET revoked_at = now(), updated_at = now()
         WHERE id = $1 AND lower(invitee_email) = lower($2) AND accepted_at IS NULL",
    )
    .bind(invite_id)
    .bind(email)
    .execute(&state.pool)
    .await?;
    tracing::debug!(
        actor_user_id = %auth.user_id,
        user_id = %target_user_id,
        invitation_id = %invite_id,
        "vehicle invite revoked"
    );
    support_audit(
        state.pool.clone(),
        "admin_invite_revoke",
        Some(auth.user_id),
        format!("invite_id={invite_id} target_user_id={target_user_id}"),
    );
    Ok(Json(serde_json::json!({ "ok": true })))
}

async fn grant_user_vehicle_membership(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((target_user_id, vehicle_id)): Path<(Uuid, Uuid)>,
    Json(body): Json<RepairMembershipBody>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let role = parse_membership_role(&body.role)?;

    sqlx::query(
        "INSERT INTO odometrix.vehicle_memberships (vehicle_id, user_id, role, is_default)
         VALUES ($1, $2, $3, FALSE)
         ON CONFLICT (vehicle_id, user_id) DO UPDATE
         SET role = EXCLUDED.role, updated_at = now()",
    )
    .bind(vehicle_id)
    .bind(target_user_id)
    .bind(role)
    .execute(&state.pool)
    .await?;

    sqlx::query(
        "INSERT INTO odometrix.vehicle_user_settings (vehicle_id, user_id)
         VALUES ($1, $2)
         ON CONFLICT (vehicle_id, user_id) DO NOTHING",
    )
    .bind(vehicle_id)
    .bind(target_user_id)
    .execute(&state.pool)
    .await?;
    tracing::debug!(
        actor_user_id = %auth.user_id,
        user_id = %target_user_id,
        vehicle_id = %vehicle_id,
        role,
        "vehicle membership granted"
    );
    support_audit(
        state.pool.clone(),
        "admin_membership_grant",
        Some(auth.user_id),
        format!("target_user_id={target_user_id} vehicle_id={vehicle_id} role={role}"),
    );

    Ok(Json(serde_json::json!({ "ok": true })))
}

async fn update_user_vehicle_membership(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((target_user_id, vehicle_id)): Path<(Uuid, Uuid)>,
    Json(body): Json<RepairMembershipBody>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let role = parse_membership_role(&body.role)?;
    sqlx::query(
        "UPDATE odometrix.vehicle_memberships
         SET role = $3, updated_at = now()
         WHERE user_id = $1 AND vehicle_id = $2",
    )
    .bind(target_user_id)
    .bind(vehicle_id)
    .bind(role)
    .execute(&state.pool)
    .await?;
    tracing::debug!(
        actor_user_id = %auth.user_id,
        user_id = %target_user_id,
        vehicle_id = %vehicle_id,
        role,
        "vehicle membership updated"
    );
    support_audit(
        state.pool.clone(),
        "admin_membership_update",
        Some(auth.user_id),
        format!("target_user_id={target_user_id} vehicle_id={vehicle_id} role={role}"),
    );
    Ok(Json(serde_json::json!({ "ok": true })))
}

async fn remove_user_vehicle_membership(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((target_user_id, vehicle_id)): Path<(Uuid, Uuid)>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;

    let current_role = sqlx::query_scalar::<_, Option<String>>(
        "SELECT role FROM odometrix.vehicle_memberships WHERE user_id = $1 AND vehicle_id = $2",
    )
    .bind(target_user_id)
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?
    .flatten()
    .ok_or(AppError::NotFound)?;

    if current_role == "owner" {
        let owner_count: i64 = sqlx::query_scalar::<_, i64>(
            "SELECT COUNT(*) FROM odometrix.vehicle_memberships WHERE vehicle_id = $1 AND role = 'owner'",
        )
        .bind(vehicle_id)
        .fetch_one(&state.pool)
        .await?;
        if owner_count <= 1 {
            return Err(AppError::Validation(
                "vehicle must keep at least one owner".into(),
            ));
        }
    }

    sqlx::query("DELETE FROM odometrix.vehicle_memberships WHERE user_id = $1 AND vehicle_id = $2")
        .bind(target_user_id)
        .bind(vehicle_id)
        .execute(&state.pool)
        .await?;
    tracing::debug!(
        actor_user_id = %auth.user_id,
        user_id = %target_user_id,
        vehicle_id = %vehicle_id,
        "vehicle membership removed"
    );
    support_audit(
        state.pool.clone(),
        "admin_membership_remove",
        Some(auth.user_id),
        format!("target_user_id={target_user_id} vehicle_id={vehicle_id}"),
    );

    Ok(Json(serde_json::json!({ "ok": true })))
}

async fn list_user_memberships_payload(
    pool: &sqlx::PgPool,
    target_user_id: Uuid,
) -> Result<Vec<serde_json::Value>, AppError> {
    let rows = sqlx::query(
        "SELECT vm.vehicle_id, vm.role, vm.is_default, vm.created_at, v.model, COALESCE(vus.display_name, v.name) AS display_name
         FROM odometrix.vehicle_memberships vm
         JOIN odometrix.vehicles v ON v.id = vm.vehicle_id
         LEFT JOIN odometrix.vehicle_user_settings vus ON vus.vehicle_id = vm.vehicle_id AND vus.user_id = vm.user_id
         WHERE vm.user_id = $1
         ORDER BY vm.created_at DESC",
    )
    .bind(target_user_id)
    .fetch_all(pool)
    .await?;

    Ok(rows
        .into_iter()
        .map(|row| {
            serde_json::json!({
                "vehicle_id": row.get::<Uuid, _>("vehicle_id"),
                "role": row.get::<String, _>("role"),
                "is_default": row.get::<bool, _>("is_default"),
                "created_at": row.get::<chrono::DateTime<chrono::Utc>, _>("created_at"),
                "model": row.get::<String, _>("model"),
                "display_name": row.get::<Option<String>, _>("display_name"),
            })
        })
        .collect())
}

async fn list_user_invites_payload(
    pool: &sqlx::PgPool,
    email: &str,
) -> Result<Vec<serde_json::Value>, AppError> {
    let rows = sqlx::query(
        "SELECT i.id, i.vehicle_id, i.invitee_email, i.role, i.expires_at, i.accepted_at, i.revoked_at,
                i.created_at, COALESCE(v.name, v.model) AS vehicle_name
         FROM odometrix.vehicle_invites i
         JOIN odometrix.vehicles v ON v.id = i.vehicle_id
         WHERE lower(i.invitee_email) = lower($1)
         ORDER BY i.created_at DESC",
    )
    .bind(email)
    .fetch_all(pool)
    .await?;
    Ok(rows
        .into_iter()
        .map(|row| {
            serde_json::json!({
                "id": row.get::<Uuid, _>("id"),
                "vehicle_id": row.get::<Uuid, _>("vehicle_id"),
                "vehicle_name": row.get::<String, _>("vehicle_name"),
                "invitee_email": row.get::<String, _>("invitee_email"),
                "role": row.get::<String, _>("role"),
                "expires_at": row.get::<chrono::DateTime<chrono::Utc>, _>("expires_at"),
                "accepted_at": row.get::<Option<chrono::DateTime<chrono::Utc>>, _>("accepted_at"),
                "revoked_at": row.get::<Option<chrono::DateTime<chrono::Utc>>, _>("revoked_at"),
                "created_at": row.get::<chrono::DateTime<chrono::Utc>, _>("created_at"),
            })
        })
        .collect())
}

fn support_audit(pool: sqlx::PgPool, event: &'static str, user_id: Option<Uuid>, detail: String) {
    tokio::spawn(async move {
        let result = SecurityAuditEvent::success(event, user_id)
            .target(detail)
            .record(&pool)
            .await;
        if let Err(error) = result {
            tracing::error!(error = %error, event, "admin audit record failed");
        }
    });
}

async fn admin_overview(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;

    let (total_users, active_users, disabled_users): (i64, i64, i64) = sqlx::query_as(
        "SELECT COUNT(*),
                COUNT(*) FILTER (WHERE NOT is_disabled),
                COUNT(*) FILTER (WHERE is_disabled)
         FROM odometrix.users",
    )
    .fetch_one(&state.pool)
    .await?;

    let total_vehicles: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM odometrix.vehicles")
        .fetch_one(&state.pool)
        .await?;

    let provider_rows = sqlx::query(
        "SELECT provider, COUNT(*)::BIGINT AS count
         FROM odometrix.vehicles
         GROUP BY provider
         ORDER BY count DESC, provider ASC",
    )
    .fetch_all(&state.pool)
    .await?;
    let vehicles_by_provider: Vec<serde_json::Value> = provider_rows
        .into_iter()
        .map(|row| {
            serde_json::json!({
                "provider": row.get::<String, _>("provider"),
                "count": row.get::<i64, _>("count"),
            })
        })
        .collect();

    let saas_open_signup: bool = sqlx::query_scalar(
        "SELECT saas_open_signup FROM odometrix.authentication_settings WHERE id = TRUE",
    )
    .fetch_optional(&state.pool)
    .await?
    .unwrap_or(false);

    let audit_rows = sqlx::query(
        "SELECT event_type, user_id, target, outcome, detail, created_at
         FROM odometrix.security_events
         ORDER BY created_at DESC
         LIMIT 20",
    )
    .fetch_all(&state.pool)
    .await?;
    let recent_audit_events: Vec<serde_json::Value> = audit_rows
        .into_iter()
        .map(|row| {
            let target: Option<String> = row.get("target");
            let detail: Option<String> = row.get("detail");
            let outcome: String = row.get("outcome");
            serde_json::json!({
                "event": row.get::<String, _>("event_type"),
                "actor_user_id": row.get::<Option<Uuid>, _>("user_id"),
                "target": target.or(detail),
                "outcome": outcome,
                "created_at": row.get::<chrono::DateTime<chrono::Utc>, _>("created_at"),
            })
        })
        .collect();

    Ok(Json(serde_json::json!({
        "total_users": total_users,
        "active_users": active_users,
        "disabled_users": disabled_users,
        "total_vehicles": total_vehicles,
        "vehicles_by_provider": vehicles_by_provider,
        "saas_open_signup": saas_open_signup,
        "recent_audit_events": recent_audit_events,
    })))
}

#[derive(Deserialize)]
struct ListAuditEventsQuery {
    event: Option<String>,
    target: Option<String>,
    limit: Option<i64>,
    offset: Option<i64>,
}

async fn list_audit_events(
    State(state): State<AppState>,
    auth: AuthUser,
    Query(query): Query<ListAuditEventsQuery>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;

    let limit = query.limit.unwrap_or(50).clamp(1, 200);
    let offset = query.offset.unwrap_or(0).max(0);
    let event_filter = query
        .event
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned);
    let target_filter = query
        .target
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned);

    let total: i64 = sqlx::query_scalar(
        "SELECT COUNT(*)::BIGINT
         FROM odometrix.security_events
         WHERE ($1::text IS NULL OR event_type ILIKE '%' || $1 || '%')
           AND ($2::text IS NULL OR COALESCE(detail, '') ILIKE '%' || $2 || '%')",
    )
    .bind(event_filter.as_deref())
    .bind(target_filter.as_deref())
    .fetch_one(&state.pool)
    .await?;

    let rows = sqlx::query(
        "SELECT event_type, user_id, detail, created_at
         FROM odometrix.security_events
         WHERE ($1::text IS NULL OR event_type ILIKE '%' || $1 || '%')
           AND ($2::text IS NULL OR COALESCE(detail, '') ILIKE '%' || $2 || '%')
         ORDER BY created_at DESC
         LIMIT $3 OFFSET $4",
    )
    .bind(event_filter.as_deref())
    .bind(target_filter.as_deref())
    .bind(limit)
    .bind(offset)
    .fetch_all(&state.pool)
    .await?;

    let events: Vec<serde_json::Value> = rows
        .into_iter()
        .map(|row| {
            serde_json::json!({
                "event": row.get::<String, _>("event_type"),
                "actor_user_id": row.get::<Option<Uuid>, _>("user_id"),
                "target": row.get::<Option<String>, _>("detail"),
                "outcome": "recorded",
                "created_at": row.get::<chrono::DateTime<chrono::Utc>, _>("created_at"),
            })
        })
        .collect();

    Ok(Json(serde_json::json!({
        "events": events,
        "total": total,
        "limit": limit,
        "offset": offset,
    })))
}

async fn import_riviamigo_for_user(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(target_user_id): Path<Uuid>,
    Json(bundle): Json<crate::services::riviamigo_user_import::RiviamigoUserBundle>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;

    let job_id: Uuid = sqlx::query_scalar(
        "INSERT INTO odometrix.user_import_jobs (target_user_id, requested_by, source_type, status)
         VALUES ($1, $2, 'riviamigo_bundle', 'running')
         RETURNING id",
    )
    .bind(target_user_id)
    .bind(auth.user_id)
    .fetch_one(&state.pool)
    .await?;

    match crate::services::riviamigo_user_import::import_bundle_for_user(
        &state.pool,
        target_user_id,
        bundle,
    )
    .await
    {
        Ok(summary) => {
            let summary_json = serde_json::to_value(&summary)
                .map_err(|e| AppError::Internal(anyhow::anyhow!(e)))?;
            sqlx::query(
                "UPDATE odometrix.user_import_jobs
                 SET status = 'completed', summary_json = $2, completed_at = now()
                 WHERE id = $1",
            )
            .bind(job_id)
            .bind(&summary_json)
            .execute(&state.pool)
            .await?;

            support_audit(
                state.pool.clone(),
                "riviamigo_user_import_completed",
                Some(auth.user_id),
                format!("user:{target_user_id}"),
            );

            Ok(Json(serde_json::json!({
                "job_id": job_id,
                "status": "completed",
                "target_user_id": target_user_id,
                "summary": summary,
            })))
        }
        Err(error) => {
            let _ = sqlx::query(
                "UPDATE odometrix.user_import_jobs
                 SET status = 'failed', error_message = $2, completed_at = now()
                 WHERE id = $1",
            )
            .bind(job_id)
            .bind(error.to_string())
            .execute(&state.pool)
            .await;
            Err(error)
        }
    }
}

async fn list_user_imports(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<Json<serde_json::Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;

    let rows = sqlx::query(
        "SELECT j.id, j.target_user_id, u.email AS target_email,
                j.source_type, j.status, j.summary_json, j.error_message,
                j.created_at, j.completed_at
         FROM odometrix.user_import_jobs j
         JOIN odometrix.users u ON u.id = j.target_user_id
         ORDER BY j.created_at DESC
         LIMIT 50",
    )
    .fetch_all(&state.pool)
    .await?;

    let jobs: Vec<serde_json::Value> = rows
        .into_iter()
        .map(|row| {
            serde_json::json!({
                "id": row.get::<Uuid, _>("id"),
                "target_user_id": row.get::<Uuid, _>("target_user_id"),
                "target_email": row.get::<String, _>("target_email"),
                "source_type": row.get::<String, _>("source_type"),
                "status": row.get::<String, _>("status"),
                "summary": row.get::<serde_json::Value, _>("summary_json"),
                "error_message": row.get::<Option<String>, _>("error_message"),
                "created_at": row.get::<chrono::DateTime<chrono::Utc>, _>("created_at"),
                "completed_at": row.get::<Option<chrono::DateTime<chrono::Utc>>, _>("completed_at"),
            })
        })
        .collect();

    Ok(Json(serde_json::json!({ "jobs": jobs })))
}

async fn create_admin_docs_session(
    State(state): State<AppState>,
    auth: AuthUser,
    headers: axum::http::HeaderMap,
) -> Result<axum::response::Response, AppError> {
    use axum::http::header::{AUTHORIZATION, SET_COOKIE};
    use axum::response::IntoResponse;

    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let session_id = headers
        .get(AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.strip_prefix("Bearer "))
        .map(str::trim)
        .and_then(|bearer| {
            let mut validation = jsonwebtoken::Validation::new(jsonwebtoken::Algorithm::RS256);
            validation.set_issuer(&["odometrix.app"]);
            validation.leeway = 0;
            jsonwebtoken::decode::<crate::middleware::auth::Claims>(
                bearer,
                &state.jwt_keys.decoding,
                &validation,
            )
            .ok()
            .and_then(|data| data.claims.sid)
        });
    let token = crate::middleware::auth::issue_session_access_token(
        auth.user_id,
        None,
        session_id,
        &state.jwt_keys,
    )?;
    let secure = if state.config.allows_insecure_refresh_cookies() {
        ""
    } else {
        "; Secure"
    };
    let cookie = format!(
        "odometrix_docs_token={token}; HttpOnly{secure}; SameSite=Strict; Path=/; Max-Age=900"
    );
    Ok((
        [(SET_COOKIE, cookie)],
        Json(serde_json::json!({ "ok": true, "docs_url": "/docs/" })),
    )
        .into_response())
}

async fn clear_admin_docs_session(
    State(state): State<AppState>,
) -> Result<axum::response::Response, AppError> {
    use axum::http::header::SET_COOKIE;
    use axum::response::IntoResponse;

    let secure = if state.config.allows_insecure_refresh_cookies() {
        ""
    } else {
        "; Secure"
    };
    let cookie =
        format!("odometrix_docs_token=; HttpOnly{secure}; SameSite=Strict; Path=/; Max-Age=0");
    Ok((
        [(SET_COOKIE, cookie)],
        Json(serde_json::json!({ "ok": true })),
    )
        .into_response())
}

#[cfg(test)]
mod quota_tests {
    use super::{validate_max_vehicles, validate_plan_tier};

    #[test]
    fn validates_max_vehicles_bounds() {
        assert_eq!(validate_max_vehicles(1).unwrap(), 1);
        assert_eq!(validate_max_vehicles(1000).unwrap(), 1000);
        assert!(validate_max_vehicles(0).is_err());
        assert!(validate_max_vehicles(1001).is_err());
    }

    #[test]
    fn validates_plan_tiers() {
        assert_eq!(validate_plan_tier("Free").unwrap(), "free");
        assert_eq!(validate_plan_tier("PRO").unwrap(), "pro");
        assert_eq!(validate_plan_tier("fleet").unwrap(), "fleet");
        assert_eq!(validate_plan_tier("self_hosted").unwrap(), "self_hosted");
        assert!(validate_plan_tier("enterprise_invalid").is_err());
    }
}
