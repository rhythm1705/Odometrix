use std::net::SocketAddr;

use odometrix_api::oem_dev_api::{build_router, OemDevState};
use tokio::net::TcpListener;

#[tokio::main]
async fn main() -> anyhow::Result<()> {
    let bind_addr =
        std::env::var("OEM_DEV_API_BIND_ADDR").unwrap_or_else(|_| "127.0.0.1".to_owned());
    let port: u16 = std::env::var("DEV_OEM_API_PORT")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(3010);

    let addr: SocketAddr = format!("{bind_addr}:{port}").parse()?;
    let state = OemDevState::new();
    let tick_state = state.clone();
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(std::time::Duration::from_secs(2));
        loop {
            interval.tick().await;
            let _ = tick_state.step_seconds(2.0).await;
        }
    });

    let listener = TcpListener::bind(addr).await?;
    println!("odometrix-oem-dev-api listening on http://{addr}");
    println!("  Tesla Fleet API : http://{addr}/tesla");
    println!("  Volvo v2 API    : http://{addr}/volvo/connected-vehicle/v2");
    println!("  Rivian GraphQL  : http://{addr}/rivian/graphql");
    println!("  Dev Controls    : http://{addr}/_dev/status");

    axum::serve(listener, build_router(state)).await?;
    Ok(())
}
