use std::net::{IpAddr, SocketAddr};

use http::{header::AUTHORIZATION, HeaderMap, Request};
use jsonwebtoken::{decode, Algorithm, DecodingKey, Validation};
use sha2::{Digest, Sha256};
use tower_governor::{key_extractor::KeyExtractor, GovernorError};

use crate::middleware::auth::Claims;

#[derive(Clone, Debug)]
pub struct TrustedProxyIpKeyExtractor;

#[derive(Clone)]
pub struct AuthIdentityKeyExtractor {
    decoding_key: DecodingKey,
}

#[derive(Clone, Copy, Debug)]
pub enum RateLimitClass {
    AuthPublic,
    AuthMetadata,
    AuthRead,
    AuthWrite,
    HeavyRead,
}

impl RateLimitClass {
    pub fn as_header_value(self) -> &'static str {
        match self {
            Self::AuthPublic => "auth_public",
            Self::AuthMetadata => "auth_metadata",
            Self::AuthRead => "auth_read",
            Self::AuthWrite => "auth_write",
            Self::HeavyRead => "heavy_read",
        }
    }
}

impl AuthIdentityKeyExtractor {
    pub fn new(decoding_key: DecodingKey) -> Self {
        Self { decoding_key }
    }
}

impl KeyExtractor for TrustedProxyIpKeyExtractor {
    type Key = String;

    fn extract<T>(&self, req: &Request<T>) -> Result<Self::Key, GovernorError> {
        Ok(format!(
            "ip:{}",
            trusted_client_ip(req).ok_or(GovernorError::UnableToExtractKey)?
        ))
    }
}

impl KeyExtractor for AuthIdentityKeyExtractor {
    type Key = String;

    fn extract<T>(&self, req: &Request<T>) -> Result<Self::Key, GovernorError> {
        if let Some(identity) = infer_identity_key(req.headers(), &self.decoding_key) {
            return Ok(identity);
        }

        Ok(format!(
            "ip:{}",
            trusted_client_ip(req).ok_or(GovernorError::UnableToExtractKey)?
        ))
    }
}

pub fn infer_key_type(headers: &HeaderMap, decoding_key: &DecodingKey) -> &'static str {
    let auth_header = headers
        .get(AUTHORIZATION)
        .and_then(|value| value.to_str().ok())
        .unwrap_or_default();
    let token = auth_header.strip_prefix("Bearer ").unwrap_or_default();

    if token.starts_with("rmigo_") {
        return "api_key";
    }

    if decode_jwt_sub(token, decoding_key).is_some() {
        return "jwt_user";
    }

    "ip_fallback"
}

fn infer_identity_key(headers: &HeaderMap, decoding_key: &DecodingKey) -> Option<String> {
    let auth_header = headers
        .get(AUTHORIZATION)
        .and_then(|value| value.to_str().ok())?;
    let token = auth_header.strip_prefix("Bearer ")?;

    if token.starts_with("rmigo_") {
        return Some(format!("api:{}", hash_token(token)));
    }

    decode_jwt_sub(token, decoding_key).map(|sub| format!("user:{sub}"))
}

fn decode_jwt_sub(token: &str, decoding_key: &DecodingKey) -> Option<uuid::Uuid> {
    if token.is_empty() {
        return None;
    }
    let mut validation = Validation::new(Algorithm::RS256);
    validation.set_issuer(&["odometrix.app"]);
    validation.leeway = 0;

    decode::<Claims>(token, decoding_key, &validation)
        .ok()
        .map(|decoded| decoded.claims.sub)
}

fn hash_token(token: &str) -> String {
    let mut hasher = Sha256::new();
    hasher.update(token.as_bytes());
    hex::encode(hasher.finalize())
}

fn trusted_client_ip<T>(req: &Request<T>) -> Option<IpAddr> {
    let peer_ip = req
        .extensions()
        .get::<axum::extract::ConnectInfo<SocketAddr>>()
        .map(|addr| addr.ip());

    let Some(peer_ip) = peer_ip else {
        // In some non-socket test/proxy contexts we do not get a connect-info
        // extension. Fall back to loopback so the rate limiter can still key
        // the request instead of turning the request into a hard failure.
        return Some(IpAddr::from([127, 0, 0, 1]));
    };

    if !is_trusted_proxy(peer_ip) {
        return Some(peer_ip);
    }

    parse_forwarded_ip(req.headers()).or(Some(peer_ip))
}

fn parse_forwarded_ip(headers: &HeaderMap) -> Option<IpAddr> {
    if let Some(xff_raw) = headers
        .get("x-forwarded-for")
        .and_then(|value| value.to_str().ok())
    {
        let mut last_parsed: Option<IpAddr> = None;
        for part in xff_raw.split(',').rev().map(str::trim) {
            if part.is_empty() {
                continue;
            }
            if let Ok(ip) = part.parse::<IpAddr>() {
                last_parsed = Some(ip);
                if !is_trusted_proxy(ip) {
                    return Some(ip);
                }
            }
        }
        if last_parsed.is_some() {
            return last_parsed;
        }
    }

    headers
        .get("x-real-ip")
        .and_then(|value| value.to_str().ok())
        .and_then(|raw| raw.trim().parse().ok())
}

fn is_trusted_proxy(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => {
            let octets = v4.octets();
            v4.is_loopback()
                || v4.is_private()
                || v4.is_link_local()
                // RFC 6598 CGNAT / Railway internal proxy space (100.64.0.0/10)
                || (octets[0] == 100 && (octets[1] & 0b1100_0000) == 64)
        }
        IpAddr::V6(v6) => v6.is_loopback() || ((v6.segments()[0] & 0xfe00) == 0xfc00),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::http::Request;

    #[test]
    fn trusted_proxy_key_extractor_falls_back_without_connect_info() {
        let extractor = TrustedProxyIpKeyExtractor;
        let req = Request::builder()
            .uri("/v1/charging/chart-series")
            .body(())
            .unwrap();

        let key = extractor.extract(&req).expect("key should be extractable");

        assert_eq!(key, "ip:127.0.0.1");
    }

    #[test]
    fn trusted_client_ip_falls_back_without_connect_info() {
        let req = Request::builder()
            .uri("/v1/charging/chart-series")
            .body(())
            .unwrap();

        assert_eq!(trusted_client_ip(&req), Some(IpAddr::from([127, 0, 0, 1])));
    }

    #[test]
    fn trusted_private_proxy_extracts_rightmost_untrusted_forwarded_for_ip() {
        let mut req = Request::builder()
            .uri("/v1/auth/login")
            .header("x-forwarded-for", "1.2.3.4, 198.51.100.42, 10.0.0.5")
            .body(())
            .unwrap();
        req.extensions_mut()
            .insert(axum::extract::ConnectInfo(SocketAddr::from((
                [100, 64, 0, 12],
                443,
            ))));
        assert_eq!(
            trusted_client_ip(&req),
            Some(IpAddr::from([198, 51, 100, 42]))
        );
    }

    #[test]
    fn spoofed_x_real_ip_is_ignored_when_x_forwarded_for_present() {
        let mut req = Request::builder()
            .uri("/v1/auth/login")
            .header("x-real-ip", "9.9.9.9")
            .header("x-forwarded-for", "198.51.100.42")
            .body(())
            .unwrap();
        req.extensions_mut()
            .insert(axum::extract::ConnectInfo(SocketAddr::from((
                [100, 64, 0, 12],
                443,
            ))));
        assert_eq!(
            trusted_client_ip(&req),
            Some(IpAddr::from([198, 51, 100, 42]))
        );
    }

    #[test]
    fn untrusted_public_peer_ignores_forwarded_headers() {
        let mut req = Request::builder()
            .uri("/v1/auth/login")
            .header("x-forwarded-for", "198.51.100.42")
            .body(())
            .unwrap();
        req.extensions_mut()
            .insert(axum::extract::ConnectInfo(SocketAddr::from((
                [203, 0, 113, 9],
                12345,
            ))));
        assert_eq!(
            trusted_client_ip(&req),
            Some(IpAddr::from([203, 0, 113, 9]))
        );
    }
}
