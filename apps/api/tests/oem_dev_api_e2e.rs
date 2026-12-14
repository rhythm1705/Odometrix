use std::net::SocketAddr;

use odometrix_api::{
    ingestion::providers::{
        encrypt_provider_credentials, rivian::RivianProvider, tesla::TeslaProvider,
        volvo::VolvoProvider, CloudProvider, DecryptedCredentials, ProviderError,
        ProviderVehicleContext, RivianDevCredentials, TeslaCredentials, VolvoCredentials,
    },
    models::canonical::{
        ConnectionMode, Powertrain, ProviderKind, VehicleCapabilities, VehicleType,
    },
    oem_dev_api::{
        build_router,
        sim::{
            DEV_RIVIAN_ACCESS_TOKEN, DEV_TESLA_ACCESS_TOKEN, DEV_TESLA_REFRESH_TOKEN,
            DEV_VOLVO_ACCESS_TOKEN, DEV_VOLVO_REFRESH_TOKEN, DEV_VOLVO_VCC_KEY,
        },
        OemDevState,
    },
};
use serde_json::json;
use tokio::{
    net::TcpListener,
    sync::{broadcast, mpsc},
    time::{timeout, Duration},
};
use uuid::Uuid;

async fn spawn_emulator() -> (String, OemDevState, tokio::task::JoinHandle<()>) {
    let state = OemDevState::new();
    let app = build_router(state.clone());
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr: SocketAddr = listener.local_addr().unwrap();
    let handle = tokio::spawn(async move {
        axum::serve(listener, app).await.unwrap();
    });
    (format!("http://{addr}"), state, handle)
}

#[tokio::test]
async fn tesla_emulator_discovery_rest_ws_refresh_and_faults_work_end_to_end() {
    let (base, state, _handle) = spawn_emulator().await;
    let ws_base = base.replacen("http://", "ws://", 1);
    let provider = TeslaProvider::new();

    let creds = DecryptedCredentials::Tesla(TeslaCredentials {
        access_token: DEV_TESLA_ACCESS_TOKEN.to_owned(),
        refresh_token: DEV_TESLA_REFRESH_TOKEN.to_owned(),
        client_id: Some("odometrix-dev-client".to_owned()),
        client_secret: None,
        region_base_url: Some(format!("{base}/tesla")),
        token_url: Some(format!("{base}/tesla/oauth2/v3/token")),
        fleet_telemetry_ws_url: Some(format!(
            "{ws_base}/tesla/ws/fleet-telemetry/7SAYGDEE5SF000001"
        )),
        poll_interval_secs: Some(2),
        expires_at: None,
    });

    // 1. Discovery
    let vehicles = provider.discover_vehicles(&creds).await.unwrap();
    assert_eq!(vehicles.len(), 2);
    assert!(vehicles
        .iter()
        .any(|v| v.vin.as_deref() == Some("7SAYGDEE5SF000001")));
    assert!(vehicles
        .iter()
        .any(|v| v.vin.as_deref() == Some("5YJ3E1EC9TF000002")));

    // 2. Snapshot + drive_loop scenario
    let ctx = ProviderVehicleContext {
        vehicle_id: Uuid::new_v4(),
        provider_vehicle_id: Some("sim-tesla-modely".to_owned()),
        vin: Some("7SAYGDEE5SF000001".to_owned()),
        capabilities: VehicleCapabilities::default_for(
            VehicleType::Car,
            Powertrain::Ev,
            ConnectionMode::Cloud,
        ),
    };
    let client = reqwest::Client::builder().no_proxy().build().unwrap();
    client
        .post(format!("{base}/_dev/vehicles/7SAYGDEE5SF000001/scenario"))
        .json(&json!({ "scenario": "drive_loop" }))
        .send()
        .await
        .unwrap();
    state.step_seconds(10.0).await;

    let frame = provider
        .fetch_snapshot(&ctx, &creds)
        .await
        .unwrap()
        .unwrap();
    assert_eq!(frame.source_provider, ProviderKind::Tesla);
    assert!(frame.speed_mps.unwrap() > 1.0);
    assert_eq!(frame.status_flags.gear_status.as_deref(), Some("drive"));
    assert_eq!(frame.status_flags.power_state.as_deref(), Some("drive"));

    // 3. Fleet Telemetry WS streaming
    let (tx, mut rx) = mpsc::channel(8);
    let (shutdown_tx, shutdown_rx) = broadcast::channel(1);
    let stream_creds = creds.clone();
    let stream_ctx = ctx.clone();
    let stream_task = tokio::spawn(async move {
        let p = TeslaProvider::new();
        p.stream_telemetry(&stream_ctx, &stream_creds, tx, shutdown_rx)
            .await
    });
    let first = timeout(Duration::from_secs(5), rx.recv())
        .await
        .unwrap()
        .unwrap();
    assert_eq!(first.source_provider, ProviderKind::Tesla);
    state.step_seconds(5.0).await;
    let second = timeout(Duration::from_secs(5), rx.recv())
        .await
        .unwrap()
        .unwrap();
    assert!(second.speed_mps.unwrap() > 1.0);
    let _ = shutdown_tx.send(());
    let _ = stream_task.await;

    // 4. Rate limit fault (429 Retry-After)
    client
        .post(format!("{base}/_dev/vehicles/7SAYGDEE5SF000001/fault"))
        .json(&json!({ "action": "rate_limit", "count": 1, "retry_after_secs": 3 }))
        .send()
        .await
        .unwrap();
    let err = provider.fetch_snapshot(&ctx, &creds).await.unwrap_err();
    assert!(matches!(
        err,
        ProviderError::RateLimited {
            retry_after_secs: 3,
            ..
        }
    ));

    // 5. Expired token -> 401 -> refresh_credentials -> recovery
    client
        .post(format!("{base}/_dev/vehicles/7SAYGDEE5SF000001/fault"))
        .json(&json!({ "action": "expire_token" }))
        .send()
        .await
        .unwrap();
    let auth_err = provider.fetch_snapshot(&ctx, &creds).await.unwrap_err();
    assert!(matches!(auth_err, ProviderError::AuthFailed(_)));

    let identity = age::x25519::Identity::generate();
    let encrypted = encrypt_provider_credentials(&creds, &identity).unwrap();
    let refreshed = provider
        .refresh_credentials(ctx.vehicle_id, &encrypted, &identity)
        .await
        .unwrap();
    let recovered = provider
        .fetch_snapshot(&ctx, &refreshed.credentials)
        .await
        .unwrap()
        .unwrap();
    assert!(recovered.primary_energy_pct.is_some());

    // 6. Revoked token -> refresh fails
    client
        .post(format!("{base}/_dev/vehicles/7SAYGDEE5SF000001/fault"))
        .json(&json!({ "action": "revoke_token" }))
        .send()
        .await
        .unwrap();
    assert!(matches!(
        provider
            .refresh_credentials(ctx.vehicle_id, &refreshed.encrypted_blob, &identity)
            .await,
        Err(ProviderError::AuthFailed(_))
    ));
}

#[tokio::test]
async fn volvo_emulator_bev_phev_demo_car_and_refuel_work_end_to_end() {
    let (base, _state, _handle) = spawn_emulator().await;
    let provider = VolvoProvider::new();

    let creds = DecryptedCredentials::Volvo(VolvoCredentials {
        access_token: DEV_VOLVO_ACCESS_TOKEN.to_owned(),
        refresh_token: Some(DEV_VOLVO_REFRESH_TOKEN.to_owned()),
        vcc_api_key: DEV_VOLVO_VCC_KEY.to_owned(),
        client_id: Some("odometrix-dev-client".to_owned()),
        client_secret: None,
        api_base_url: Some(format!("{base}/volvo/connected-vehicle/v2")),
        token_url: Some(format!("{base}/volvo/as/token.oauth2")),
        sandbox_demo: false,
        poll_interval_secs: Some(2),
        expires_at: None,
    });

    // 1. Discovery finds BEV EX40 and PHEV XC60
    let vehicles = provider.discover_vehicles(&creds).await.unwrap();
    assert_eq!(vehicles.len(), 2);
    let ex40 = vehicles
        .iter()
        .find(|v| v.vin.as_deref() == Some("YV4ED3GM7S2000001"))
        .unwrap();
    assert_eq!(ex40.powertrain, Powertrain::Ev);
    let xc60 = vehicles
        .iter()
        .find(|v| v.vin.as_deref() == Some("YV4H60RM3S1000002"))
        .unwrap();
    assert_eq!(xc60.powertrain, Powertrain::Phev);

    // 2. EX40 BEV snapshot (handles 404 /fuel gracefully)
    let ex40_ctx = ProviderVehicleContext {
        vehicle_id: Uuid::new_v4(),
        provider_vehicle_id: Some(ex40.provider_vehicle_id.clone()),
        vin: ex40.vin.clone(),
        capabilities: ex40.capabilities.clone(),
    };
    let ex40_frame = provider
        .fetch_snapshot(&ex40_ctx, &creds)
        .await
        .unwrap()
        .unwrap();
    assert_eq!(ex40_frame.source_provider, ProviderKind::Volvo);
    assert!(ex40_frame.primary_energy_pct.is_some());
    assert!(ex40_frame.secondary_energy_pct.is_none());

    // 3. XC60 PHEV snapshot + refuel jump
    let xc60_ctx = ProviderVehicleContext {
        vehicle_id: Uuid::new_v4(),
        provider_vehicle_id: Some(xc60.provider_vehicle_id.clone()),
        vin: xc60.vin.clone(),
        capabilities: xc60.capabilities.clone(),
    };
    let before = provider
        .fetch_snapshot(&xc60_ctx, &creds)
        .await
        .unwrap()
        .unwrap();
    let fuel_before = before.secondary_energy_pct.unwrap();
    reqwest::Client::builder()
        .no_proxy()
        .build()
        .unwrap()
        .post(format!("{base}/_dev/vehicles/YV4H60RM3S1000002/scenario"))
        .json(&json!({ "scenario": "refuel" }))
        .send()
        .await
        .unwrap();
    let after = provider
        .fetch_snapshot(&xc60_ctx, &creds)
        .await
        .unwrap()
        .unwrap();
    assert!(after.secondary_energy_pct.unwrap() > fuel_before + 10.0);

    // 4. Demo Car (sandbox_demo: true, no refresh token) refresh is a safe no-op
    let identity = age::x25519::Identity::generate();
    let demo_creds = DecryptedCredentials::Volvo(VolvoCredentials {
        access_token: DEV_VOLVO_ACCESS_TOKEN.to_owned(),
        refresh_token: None,
        vcc_api_key: DEV_VOLVO_VCC_KEY.to_owned(),
        client_id: None,
        client_secret: None,
        api_base_url: Some(format!("{base}/volvo/connected-vehicle/v2")),
        token_url: None,
        sandbox_demo: true,
        poll_interval_secs: None,
        expires_at: None,
    });
    let enc_demo = encrypt_provider_credentials(&demo_creds, &identity).unwrap();
    let ref_demo = provider
        .refresh_credentials(xc60_ctx.vehicle_id, &enc_demo, &identity)
        .await
        .unwrap();
    assert!(matches!(
        ref_demo.credentials,
        DecryptedCredentials::Volvo(_)
    ));
}

#[tokio::test]
async fn rivian_emulator_discovers_r1s_r1t_and_r2_and_streams_ws() {
    let (base, state, _handle) = spawn_emulator().await;
    let ws_base = base.replacen("http://", "ws://", 1);
    let provider = RivianProvider::new();

    let creds = DecryptedCredentials::RivianDev(RivianDevCredentials {
        api_base_url: format!("{base}/rivian"),
        ws_url: format!("{ws_base}/rivian/ws/telemetry/7PDR2ABA2TN000003"),
        access_token: DEV_RIVIAN_ACCESS_TOKEN.to_owned(),
        poll_interval_secs: Some(2),
    });

    let vehicles = provider.discover_vehicles(&creds).await.unwrap();
    assert_eq!(vehicles.len(), 3);
    assert!(vehicles.iter().any(|v| v.model == "R1S"));
    assert!(vehicles.iter().any(|v| v.model == "R1T"));
    let r2 = vehicles.iter().find(|v| v.model == "R2").unwrap();

    // Update R2 SoC & frunk via controls and verify snapshot + WS
    reqwest::Client::builder()
        .no_proxy()
        .build()
        .unwrap()
        .post(format!("{base}/_dev/vehicles/7PDR2ABA2TN000003/controls"))
        .json(&json!({ "soc_pct": 55.5, "frunk_open": true }))
        .send()
        .await
        .unwrap();

    let ctx = ProviderVehicleContext {
        vehicle_id: Uuid::new_v4(),
        provider_vehicle_id: Some(r2.provider_vehicle_id.clone()),
        vin: r2.vin.clone(),
        capabilities: r2.capabilities.clone(),
    };
    let frame = provider
        .fetch_snapshot(&ctx, &creds)
        .await
        .unwrap()
        .unwrap();
    assert_eq!(frame.source_provider, ProviderKind::Rivian);
    assert!((frame.primary_energy_pct.unwrap() - 55.5).abs() < 1e-6);

    let (tx, mut rx) = mpsc::channel(8);
    let (shutdown_tx, shutdown_rx) = broadcast::channel(1);
    let stream_creds = creds.clone();
    let stream_ctx = ctx.clone();
    let stream_task = tokio::spawn(async move {
        let p = RivianProvider::new();
        p.stream_telemetry(&stream_ctx, &stream_creds, tx, shutdown_rx)
            .await
    });
    let first = timeout(Duration::from_secs(5), rx.recv())
        .await
        .unwrap()
        .unwrap();
    assert!((first.primary_energy_pct.unwrap() - 55.5).abs() < 1e-6);
    state.step_seconds(2.0).await;
    let second = timeout(Duration::from_secs(5), rx.recv())
        .await
        .unwrap()
        .unwrap();
    assert_eq!(second.source_provider, ProviderKind::Rivian);
    let _ = shutdown_tx.send(());
    let _ = stream_task.await;
}
