use std::net::IpAddr;

use url::Url;

use crate::{config::Config, errors::AppError, services::outbound};

const TESLA_REST_HOSTS: &[&str] = &[
    "fleet-api.prd.na.vn.cloud.tesla.com",
    "fleet-api.prd.eu.vn.cloud.tesla.com",
    "fleet-api.prd.cn.vn.cloud.tesla.cn",
];
const TESLA_AUTH_HOSTS: &[&str] = &["fleet-auth.prd.vn.cloud.tesla.com", "auth.tesla.com"];
const VOLVO_REST_HOSTS: &[&str] = &["api.volvocars.com"];
const VOLVO_AUTH_HOSTS: &[&str] = &["volvoid.eu.volvocars.com"];

fn matches_dev_origin(url: &Url, dev_base: Option<&str>, allow_ws: bool) -> bool {
    let Some(base_str) = dev_base else {
        return false;
    };
    let Ok(base) = Url::parse(base_str) else {
        return false;
    };
    let scheme_ok = if allow_ws {
        (base.scheme() == "http" && matches!(url.scheme(), "http" | "ws"))
            || (base.scheme() == "https" && matches!(url.scheme(), "https" | "wss"))
    } else {
        url.scheme() == base.scheme()
    };
    scheme_ok
        && url.host_str() == base.host_str()
        && url.port_or_known_default() == base.port_or_known_default()
}

fn parse_clean_url(raw: &str, label: &str) -> Result<Url, AppError> {
    let url =
        Url::parse(raw.trim()).map_err(|_| AppError::Validation(format!("invalid {label} URL")))?;
    if !url.username().is_empty() || url.password().is_some() || url.fragment().is_some() {
        return Err(AppError::Validation(format!(
            "{label} URL must not contain credentials or fragments"
        )));
    }
    Ok(url)
}

fn validate_https_allowlist(
    raw: &str,
    allowed_hosts: &[&str],
    dev_base: Option<&str>,
    label: &str,
) -> Result<(), AppError> {
    let url = parse_clean_url(raw, label)?;
    if matches_dev_origin(&url, dev_base, false) {
        return Ok(());
    }
    if url.scheme() != "https" {
        return Err(AppError::Validation(format!("{label} must use HTTPS")));
    }
    let host = url
        .host_str()
        .map(str::to_ascii_lowercase)
        .unwrap_or_default();
    if !allowed_hosts.iter().any(|allowed| *allowed == host) {
        return Err(AppError::Validation(format!(
            "{label} host '{host}' is not an allowlisted manufacturer endpoint"
        )));
    }
    Ok(())
}

pub fn validate_tesla_rest_url(raw: &str, config: &Config) -> Result<(), AppError> {
    validate_https_allowlist(
        raw,
        TESLA_REST_HOSTS,
        config.effective_oem_dev_api_base_url(),
        "Tesla Fleet API URL",
    )
}

pub fn validate_tesla_token_url(raw: &str, config: &Config) -> Result<(), AppError> {
    validate_https_allowlist(
        raw,
        TESLA_AUTH_HOSTS,
        config.effective_oem_dev_api_base_url(),
        "Tesla OAuth token URL",
    )
}

pub fn validate_tesla_ws_url(raw: &str, config: &Config) -> Result<(), AppError> {
    let url = parse_clean_url(raw, "Tesla Fleet Telemetry WebSocket")?;
    if matches_dev_origin(&url, config.effective_oem_dev_api_base_url(), true)
        && matches!(url.scheme(), "ws" | "wss")
    {
        return Ok(());
    }
    if url.scheme() != "wss" {
        return Err(AppError::Validation(
            "Tesla Fleet Telemetry WebSocket URL must use WSS".to_owned(),
        ));
    }
    let host = url
        .host_str()
        .ok_or_else(|| AppError::Validation("Tesla WebSocket host is required".to_owned()))?;
    if host.eq_ignore_ascii_case("localhost") || outbound::is_link_local_or_metadata(host) {
        return Err(AppError::Validation(
            "Tesla Fleet Telemetry WebSocket cannot target localhost or metadata addresses"
                .to_owned(),
        ));
    }
    if let Ok(ip) = host
        .trim_start_matches('[')
        .trim_end_matches(']')
        .parse::<IpAddr>()
    {
        if outbound::is_forbidden_ip(ip) || outbound::is_private_ip(ip) {
            return Err(AppError::Validation(
                "Tesla Fleet Telemetry WebSocket cannot target private or loopback IP addresses"
                    .to_owned(),
            ));
        }
    }
    Ok(())
}

pub fn validate_volvo_rest_url(raw: &str, config: &Config) -> Result<(), AppError> {
    validate_https_allowlist(
        raw,
        VOLVO_REST_HOSTS,
        config.effective_oem_dev_api_base_url(),
        "Volvo Connected Vehicle API URL",
    )
}

pub fn validate_volvo_token_url(raw: &str, config: &Config) -> Result<(), AppError> {
    validate_https_allowlist(
        raw,
        VOLVO_AUTH_HOSTS,
        config.effective_oem_dev_api_base_url(),
        "Volvo OAuth token URL",
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    fn prod_config() -> Config {
        Config {
            odometrix_env: Some("production".to_owned()),
            ..Config::test_default()
        }
    }

    fn dev_config() -> Config {
        let mut cfg = Config {
            odometrix_env: Some("development".to_owned()),
            ..Config::test_default()
        };
        cfg.oem_providers.oem_dev_api_base_url = Some("http://127.0.0.1:3010".to_owned());
        cfg
    }

    #[test]
    fn production_rejects_local_and_private_endpoints() {
        let cfg = prod_config();
        assert!(validate_tesla_rest_url("http://127.0.0.1:3010/tesla", &cfg).is_err());
        assert!(validate_tesla_rest_url("https://169.254.169.254/latest", &cfg).is_err());
        assert!(validate_tesla_ws_url("ws://127.0.0.1:3010/tesla/ws", &cfg).is_err());
        assert!(validate_tesla_ws_url("wss://10.0.0.5/ws", &cfg).is_err());
        assert!(validate_volvo_rest_url("http://127.0.0.1:3010/volvo", &cfg).is_err());
        assert!(
            validate_tesla_rest_url("https://fleet-api.prd.na.vn.cloud.tesla.com", &cfg).is_ok()
        );
        assert!(
            validate_volvo_rest_url("https://api.volvocars.com/connected-vehicle/v2", &cfg).is_ok()
        );
        assert!(validate_tesla_ws_url("wss://telemetry.example.com/ws", &cfg).is_ok());
    }

    #[test]
    fn development_allows_exact_configured_emulator_origin() {
        let cfg = dev_config();
        assert!(validate_tesla_rest_url("http://127.0.0.1:3010/tesla", &cfg).is_ok());
        assert!(
            validate_tesla_ws_url("ws://127.0.0.1:3010/tesla/ws/fleet-telemetry/VIN", &cfg).is_ok()
        );
        assert!(
            validate_volvo_rest_url("http://127.0.0.1:3010/volvo/connected-vehicle/v2", &cfg)
                .is_ok()
        );
        assert!(validate_volvo_rest_url("http://127.0.0.1:9999/volvo", &cfg).is_err());
    }
}
