use uuid::Uuid;

use crate::{
    errors::AppError,
    ingestion::{
        pipeline::IngestionPipeline,
        providers::{
            encrypt_provider_credentials, DecryptedCredentials, ProviderError, ProviderRegistry,
            ProviderVehicleContext,
        },
        supervisor::SupervisorCommand,
    },
    middleware::auth::AppState,
    models::canonical::{
        ConnectionMode, Powertrain, ProviderKind, VehicleCapabilities, VehicleType,
    },
};

pub struct UpsertProviderVehicleParams {
    pub user_id: Uuid,
    pub provider: ProviderKind,
    pub provider_vehicle_id: String,
    pub rivian_vehicle_id: Option<String>,
    pub display_name: String,
    pub model: String,
    pub vin: Option<String>,
    pub trim: Option<String>,
    pub color: Option<String>,
    pub vehicle_type: VehicleType,
    pub powertrain: Powertrain,
    pub capabilities: VehicleCapabilities,
    pub battery_capacity_kwh: Option<f64>,
    pub credentials: DecryptedCredentials,
    pub enforce_quota: bool,
}

pub fn map_provider_err(err: ProviderError) -> AppError {
    match err {
        ProviderError::CredentialsInvalid(m) | ProviderError::Unsupported(m) => {
            AppError::Validation(m)
        }
        ProviderError::AuthFailed(m) => AppError::Validation(format!("Authentication failed: {m}")),
        ProviderError::RateLimited {
            retry_after_secs,
            message,
        } => {
            AppError::DependencyUnavailable(format!("{message} (retry after {retry_after_secs}s)"))
        }
        ProviderError::Transport(m) | ProviderError::Payload(m) => {
            AppError::DependencyUnavailable(m)
        }
    }
}

pub async fn upsert_provider_vehicle(
    state: &AppState,
    params: UpsertProviderVehicleParams,
) -> Result<Uuid, AppError> {
    let identity = state
        .age_key
        .parse::<age::x25519::Identity>()
        .map_err(|e| AppError::Internal(anyhow::anyhow!(e)))?;
    let encrypted_blob =
        encrypt_provider_credentials(&params.credentials, &identity).map_err(map_provider_err)?;
    let cap_json =
        serde_json::to_value(&params.capabilities).map_err(|e| AppError::Internal(e.into()))?;
    let battery_wh = params.battery_capacity_kwh.map(|kwh| kwh * 1000.0);

    let mut tx = state.pool.begin().await?;
    let existing: Option<Uuid> = sqlx::query_scalar(
        "SELECT id FROM odometrix.vehicles
         WHERE user_id = $1 AND provider = $2 AND provider_vehicle_id = $3",
    )
    .bind(params.user_id)
    .bind(params.provider.as_str())
    .bind(&params.provider_vehicle_id)
    .fetch_optional(&mut *tx)
    .await?;

    let vehicle_id = if let Some(vid) = existing {
        sqlx::query(
            "UPDATE odometrix.vehicles
             SET model = $2, trim = COALESCE($3, trim), vin = COALESCE($4, vin),
                 color = COALESCE($5, color), name = $6, display_name = $6,
                 powertrain = $7, capabilities = $8,
                 battery_capacity_wh = COALESCE($9, battery_capacity_wh),
                 rivian_vehicle_id = COALESCE($10, rivian_vehicle_id)
             WHERE id = $1",
        )
        .bind(vid)
        .bind(&params.model)
        .bind(params.trim.as_deref())
        .bind(params.vin.as_deref())
        .bind(params.color.as_deref())
        .bind(&params.display_name)
        .bind(params.powertrain.as_str())
        .bind(&cap_json)
        .bind(battery_wh)
        .bind(params.rivian_vehicle_id.as_deref())
        .execute(&mut *tx)
        .await?;
        vid
    } else {
        if params.enforce_quota {
            let (user_role, max_vehicles): (String, i32) =
                sqlx::query_as("SELECT role, max_vehicles FROM odometrix.users WHERE id = $1")
                    .bind(params.user_id)
                    .fetch_one(&mut *tx)
                    .await?;
            if !matches!(user_role.as_str(), "admin" | "super_user") {
                let owned_count: i64 = sqlx::query_scalar(
                    "SELECT COUNT(*) FROM odometrix.vehicle_memberships WHERE user_id = $1 AND role = 'owner'",
                )
                .bind(params.user_id)
                .fetch_one(&mut *tx)
                .await?;
                if owned_count >= i64::from(max_vehicles) {
                    return Err(AppError::ResourceLimited("vehicle quota reached"));
                }
            }
        }
        let has_default: bool = sqlx::query_scalar(
            "SELECT EXISTS(SELECT 1 FROM odometrix.vehicle_memberships WHERE user_id = $1 AND is_default)",
        )
        .bind(params.user_id)
        .fetch_one(&mut *tx)
        .await?;

        let vid: Uuid = sqlx::query_scalar(
            "INSERT INTO odometrix.vehicles
                (user_id, rivian_vehicle_id, model, trim, vin, color, name, display_name, provider,
                 provider_vehicle_id, vehicle_type, powertrain, connection_mode, capabilities, battery_capacity_wh)
             VALUES ($1, $2, $3, $4, $5, $6, $7, $7, $8, $9, $10, $11, 'cloud', $12, $13)
             RETURNING id",
        )
        .bind(params.user_id)
        .bind(params.rivian_vehicle_id.as_deref())
        .bind(&params.model)
        .bind(params.trim.as_deref())
        .bind(params.vin.as_deref())
        .bind(params.color.as_deref())
        .bind(&params.display_name)
        .bind(params.provider.as_str())
        .bind(&params.provider_vehicle_id)
        .bind(params.vehicle_type.as_str())
        .bind(params.powertrain.as_str())
        .bind(&cap_json)
        .bind(battery_wh)
        .fetch_one(&mut *tx)
        .await?;

        sqlx::query(
            "INSERT INTO odometrix.vehicle_memberships (vehicle_id, user_id, role, is_default)
             VALUES ($1, $2, 'owner', $3)
             ON CONFLICT (vehicle_id, user_id) DO NOTHING",
        )
        .bind(vid)
        .bind(params.user_id)
        .bind(!has_default)
        .execute(&mut *tx)
        .await?;
        vid
    };

    sqlx::query(
        "INSERT INTO odometrix.vehicle_user_settings (vehicle_id, user_id)
         VALUES ($1, $2) ON CONFLICT (vehicle_id, user_id) DO NOTHING",
    )
    .bind(vehicle_id)
    .bind(params.user_id)
    .execute(&mut *tx)
    .await?;

    sqlx::query(
        "INSERT INTO odometrix.vehicle_connections
            (vehicle_id, user_id, provider, connection_mode, encrypted_credentials, status, last_refreshed_at)
         VALUES ($1, $2, $3, 'cloud', $4, 'connected', now())
         ON CONFLICT (vehicle_id) DO UPDATE SET
            encrypted_credentials = EXCLUDED.encrypted_credentials,
            status = 'connected',
            last_error = NULL,
            last_refreshed_at = now(),
            updated_at = now()",
    )
    .bind(vehicle_id)
    .bind(params.user_id)
    .bind(params.provider.as_str())
    .bind(&encrypted_blob)
    .execute(&mut *tx)
    .await?;

    tx.commit().await?;

    let registry = ProviderRegistry::with_defaults(&state.config);
    if let Some(provider) = registry.get(params.provider) {
        let ctx = ProviderVehicleContext {
            vehicle_id,
            provider_vehicle_id: Some(params.provider_vehicle_id),
            vin: params.vin,
            capabilities: params.capabilities.clone(),
        };
        if let Ok(Some(frame)) = provider.fetch_snapshot(&ctx, &params.credentials).await {
            let mut pipeline = IngestionPipeline::new(
                state.pool.clone(),
                state.redis.clone(),
                vehicle_id,
                params.capabilities,
            );
            let _ = pipeline.ingest_frame(&frame).await;
        }
    }

    let _ = state
        .supervisor
        .send(SupervisorCommand::RestartWorker { vehicle_id })
        .await;

    Ok(vehicle_id)
}

pub fn default_cloud_capabilities(powertrain: Powertrain) -> VehicleCapabilities {
    VehicleCapabilities::default_for(VehicleType::Car, powertrain, ConnectionMode::Cloud)
}
