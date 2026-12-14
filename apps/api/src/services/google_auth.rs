use std::sync::{Arc, OnceLock};
use std::time::{Duration, Instant};

use jsonwebtoken::{decode, decode_header, Algorithm, DecodingKey, Validation};
use serde::{Deserialize, Serialize};
use sqlx::{PgPool, Row};
use tokio::sync::RwLock;
use uuid::Uuid;

use crate::{
    errors::AppError,
    ingestion::session_store::{decrypt_json, encrypt_json},
};

pub const GOOGLE_ISSUER: &str = "https://accounts.google.com";
pub const GOOGLE_JWKS_URL: &str = "https://www.googleapis.com/oauth2/v3/certs";
const JWKS_CACHE_TTL: Duration = Duration::from_secs(3600);

#[derive(Debug, Clone)]
pub struct GoogleProviderSettings {
    pub enabled: bool,
    pub client_id: Option<String>,
    pub native_client_ids: Vec<String>,
    pub client_secret: Option<String>,
    pub client_secret_configured: bool,
    pub auto_signup: bool,
    pub auto_link_verified_email: bool,
}

impl GoogleProviderSettings {
    pub fn all_audiences(&self) -> Vec<String> {
        let mut out = Vec::new();
        if let Some(id) = self
            .client_id
            .as_deref()
            .map(str::trim)
            .filter(|v| !v.is_empty())
        {
            out.push(id.to_owned());
        }
        for id in &self.native_client_ids {
            let trimmed = id.trim();
            if !trimmed.is_empty() && !out.iter().any(|existing| existing == trimmed) {
                out.push(trimmed.to_owned());
            }
        }
        out
    }
}

#[derive(Debug, Clone, Deserialize, Default)]
pub struct GoogleProviderUpdate {
    pub enabled: Option<bool>,
    pub client_id: Option<Option<String>>,
    pub native_client_ids: Option<Vec<String>>,
    pub client_secret: Option<Option<String>>,
    pub auto_signup: Option<bool>,
    pub auto_link_verified_email: Option<bool>,
}

pub async fn load_google_settings(
    pool: &PgPool,
    age_key: &str,
) -> Result<GoogleProviderSettings, AppError> {
    let row = sqlx::query(
        "SELECT enabled, client_id, client_secret_encrypted, native_client_ids,
                auto_signup, auto_link_verified_email
         FROM odometrix.auth_providers
         WHERE provider_key = 'google'",
    )
    .fetch_optional(pool)
    .await?;

    let (
        mut enabled,
        mut client_id,
        secret_bytes,
        mut native_client_ids,
        auto_signup,
        auto_link_verified_email,
    ) = match row {
        Some(row) => (
            row.try_get::<bool, _>("enabled")?,
            row.try_get::<Option<String>, _>("client_id")?,
            row.try_get::<Option<Vec<u8>>, _>("client_secret_encrypted")?,
            row.try_get::<Vec<String>, _>("native_client_ids")?,
            row.try_get::<bool, _>("auto_signup")?,
            row.try_get::<bool, _>("auto_link_verified_email")?,
        ),
        None => (false, None, None, Vec::new(), true, true),
    };

    let mut client_secret = match secret_bytes.as_deref() {
        Some(bytes) => {
            let identity = age_key
                .parse::<age::x25519::Identity>()
                .map_err(|_| AppError::Internal(anyhow::anyhow!("invalid age key")))?;
            Some(decrypt_json::<String>(bytes, &identity).map_err(AppError::Internal)?)
        }
        None => None,
    };

    if let Ok(val) = std::env::var("ODOMETRIX_GOOGLE_ENABLED") {
        let trimmed = val.trim().to_ascii_lowercase();
        if matches!(trimmed.as_str(), "true" | "1" | "yes") {
            enabled = true;
        } else if matches!(trimmed.as_str(), "false" | "0" | "no") {
            enabled = false;
        }
    }
    if let Ok(val) = std::env::var("ODOMETRIX_GOOGLE_CLIENT_ID") {
        let trimmed = val.trim();
        if !trimmed.is_empty() {
            client_id = Some(trimmed.to_owned());
        }
    }
    if let Ok(val) = std::env::var("ODOMETRIX_GOOGLE_NATIVE_CLIENT_IDS") {
        let parsed: Vec<String> = val
            .split(',')
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .collect();
        if !parsed.is_empty() {
            native_client_ids = parsed;
        }
    }
    if let Ok(val) = std::env::var("ODOMETRIX_GOOGLE_CLIENT_SECRET") {
        let trimmed = val.trim();
        if !trimmed.is_empty() {
            client_secret = Some(trimmed.to_owned());
        }
    }

    let client_secret_configured = client_secret.is_some();

    Ok(GoogleProviderSettings {
        enabled,
        client_id,
        native_client_ids,
        client_secret,
        client_secret_configured,
        auto_signup,
        auto_link_verified_email,
    })
}

pub async fn save_google_settings(
    pool: &PgPool,
    age_key: &str,
    actor_id: Uuid,
    update: GoogleProviderUpdate,
) -> Result<GoogleProviderSettings, AppError> {
    let existing = sqlx::query(
        "SELECT enabled, client_id, client_secret_encrypted, native_client_ids,
                auto_signup, auto_link_verified_email
         FROM odometrix.auth_providers
         WHERE provider_key = 'google'",
    )
    .fetch_optional(pool)
    .await?;

    let (
        cur_enabled,
        cur_client_id,
        cur_secret_encrypted,
        cur_native_ids,
        cur_auto_signup,
        cur_auto_link,
    ) = match existing {
        Some(row) => (
            row.try_get::<bool, _>("enabled")?,
            row.try_get::<Option<String>, _>("client_id")?,
            row.try_get::<Option<Vec<u8>>, _>("client_secret_encrypted")?,
            row.try_get::<Vec<String>, _>("native_client_ids")?,
            row.try_get::<bool, _>("auto_signup")?,
            row.try_get::<bool, _>("auto_link_verified_email")?,
        ),
        None => (false, None, None, Vec::new(), true, true),
    };

    let next_enabled = update.enabled.unwrap_or(cur_enabled);
    let next_client_id = match update.client_id {
        Some(Some(val)) => {
            let trimmed = val.trim().to_owned();
            (!trimmed.is_empty()).then_some(trimmed)
        }
        Some(None) => None,
        None => cur_client_id,
    };
    let next_native_ids = match update.native_client_ids {
        Some(ids) => ids
            .into_iter()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .collect(),
        None => cur_native_ids,
    };
    let next_secret_encrypted = match update.client_secret {
        Some(Some(secret)) => {
            let trimmed = secret.trim().to_owned();
            if trimmed.is_empty() {
                None
            } else {
                let identity = age_key
                    .parse::<age::x25519::Identity>()
                    .map_err(|_| AppError::Internal(anyhow::anyhow!("invalid age key")))?;
                Some(encrypt_json(&trimmed, &identity).map_err(AppError::Internal)?)
            }
        }
        Some(None) => None,
        None => cur_secret_encrypted,
    };
    let next_auto_signup = update.auto_signup.unwrap_or(cur_auto_signup);
    let next_auto_link = update.auto_link_verified_email.unwrap_or(cur_auto_link);

    sqlx::query(
        "INSERT INTO odometrix.auth_providers (
             provider_key, enabled, client_id, client_secret_encrypted,
             native_client_ids, auto_signup, auto_link_verified_email, updated_by, updated_at
         )
         VALUES ('google', $1, $2, $3, $4, $5, $6, $7, now())
         ON CONFLICT (provider_key) DO UPDATE SET
             enabled = EXCLUDED.enabled,
             client_id = EXCLUDED.client_id,
             client_secret_encrypted = EXCLUDED.client_secret_encrypted,
             native_client_ids = EXCLUDED.native_client_ids,
             auto_signup = EXCLUDED.auto_signup,
             auto_link_verified_email = EXCLUDED.auto_link_verified_email,
             updated_by = EXCLUDED.updated_by,
             updated_at = now()",
    )
    .bind(next_enabled)
    .bind(&next_client_id)
    .bind(&next_secret_encrypted)
    .bind(&next_native_ids)
    .bind(next_auto_signup)
    .bind(next_auto_link)
    .bind(actor_id)
    .execute(pool)
    .await?;

    load_google_settings(pool, age_key).await
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct GoogleJwk {
    pub kid: String,
    pub kty: String,
    pub alg: Option<String>,
    pub n: String,
    pub e: String,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct GoogleJwkSet {
    pub keys: Vec<GoogleJwk>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct GoogleIdTokenClaims {
    pub iss: String,
    pub sub: String,
    pub aud: String,
    pub email: Option<String>,
    #[serde(default)]
    pub email_verified: bool,
    pub name: Option<String>,
    pub exp: usize,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct VerifiedGoogleIdentity {
    pub sub: String,
    pub email: String,
    pub name: Option<String>,
}

struct CachedJwks {
    jwks: GoogleJwkSet,
    fetched_at: Instant,
}

static GOOGLE_JWKS_CACHE: OnceLock<Arc<RwLock<Option<CachedJwks>>>> = OnceLock::new();

fn jwks_cache() -> &'static Arc<RwLock<Option<CachedJwks>>> {
    GOOGLE_JWKS_CACHE.get_or_init(|| Arc::new(RwLock::new(None)))
}

async fn fetch_google_jwks() -> Result<GoogleJwkSet, AppError> {
    let client = reqwest::Client::builder()
        .timeout(Duration::from_secs(10))
        .build()
        .map_err(|e| AppError::Internal(anyhow::anyhow!(e)))?;
    let resp = client
        .get(GOOGLE_JWKS_URL)
        .send()
        .await
        .map_err(|e| AppError::Internal(anyhow::anyhow!("failed to fetch Google JWKS: {e}")))?;
    if !resp.status().is_success() {
        return Err(AppError::Internal(anyhow::anyhow!(
            "Google JWKS endpoint returned {}",
            resp.status()
        )));
    }
    resp.json::<GoogleJwkSet>()
        .await
        .map_err(|e| AppError::Internal(anyhow::anyhow!("invalid Google JWKS JSON: {e}")))
}

async fn get_google_jwks(force_refresh: bool) -> Result<GoogleJwkSet, AppError> {
    if !force_refresh {
        let guard = jwks_cache().read().await;
        if let Some(cached) = guard.as_ref() {
            if cached.fetched_at.elapsed() < JWKS_CACHE_TTL {
                return Ok(cached.jwks.clone());
            }
        }
    }
    let jwks = fetch_google_jwks().await?;
    let mut guard = jwks_cache().write().await;
    *guard = Some(CachedJwks {
        jwks: jwks.clone(),
        fetched_at: Instant::now(),
    });
    Ok(jwks)
}

pub async fn verify_google_id_token(
    id_token: &str,
    allowed_audiences: &[String],
) -> Result<VerifiedGoogleIdentity, AppError> {
    if allowed_audiences.is_empty() {
        return Err(AppError::Validation(
            "Google OAuth client_id is not configured".into(),
        ));
    }
    let jwks = get_google_jwks(false).await?;
    match verify_google_id_token_with_jwks(id_token, allowed_audiences, &jwks) {
        Ok(identity) => Ok(identity),
        Err(AppError::Unauthorized) => {
            // Key rotation retry once on unknown/rotated kid.
            let fresh_jwks = get_google_jwks(true).await?;
            verify_google_id_token_with_jwks(id_token, allowed_audiences, &fresh_jwks)
        }
        Err(other) => Err(other),
    }
}

pub fn verify_google_id_token_with_jwks(
    id_token: &str,
    allowed_audiences: &[String],
    jwks: &GoogleJwkSet,
) -> Result<VerifiedGoogleIdentity, AppError> {
    if allowed_audiences.is_empty() {
        return Err(AppError::Validation(
            "Google OAuth client_id is not configured".into(),
        ));
    }
    let header = decode_header(id_token).map_err(|_| AppError::Unauthorized)?;
    if header.alg != Algorithm::RS256 {
        return Err(AppError::Unauthorized);
    }
    let kid = header.kid.ok_or(AppError::Unauthorized)?;
    let jwk = jwks
        .keys
        .iter()
        .find(|k| k.kid == kid && k.kty == "RSA")
        .ok_or(AppError::Unauthorized)?;
    let decoding_key =
        DecodingKey::from_rsa_components(&jwk.n, &jwk.e).map_err(|_| AppError::Unauthorized)?;

    let mut validation = Validation::new(Algorithm::RS256);
    validation.set_audience(allowed_audiences);
    validation.set_issuer(&["https://accounts.google.com", "accounts.google.com"]);

    let data = decode::<GoogleIdTokenClaims>(id_token, &decoding_key, &validation)
        .map_err(|_| AppError::Unauthorized)?;

    if !data.claims.email_verified {
        return Err(AppError::Forbidden);
    }
    let email = data
        .claims
        .email
        .map(|e| e.trim().to_ascii_lowercase())
        .filter(|e| !e.is_empty() && e.contains('@'))
        .ok_or(AppError::Unauthorized)?;
    if data.claims.sub.trim().is_empty() {
        return Err(AppError::Unauthorized);
    }

    Ok(VerifiedGoogleIdentity {
        sub: data.claims.sub,
        email,
        name: data.claims.name,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use aws_lc_rs::encoding::{AsDer, Pkcs8V1Der};
    use aws_lc_rs::rsa::{KeyPair, KeySize};
    use aws_lc_rs::signature::KeyPair as _;
    use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine};
    use jsonwebtoken::{encode, EncodingKey, Header};

    fn test_rsa_keypair() -> (String, String, EncodingKey) {
        let kp = KeyPair::generate(KeySize::Rsa2048).expect("rsa keygen");
        let pkcs8: Pkcs8V1Der<'_> = kp.as_der().expect("pkcs8");
        let pem_str = pem::encode(&pem::Pem::new("PRIVATE KEY", pkcs8.as_ref()));
        let pub_key = kp.public_key();
        let n = URL_SAFE_NO_PAD.encode(pub_key.modulus().big_endian_without_leading_zero());
        let e = URL_SAFE_NO_PAD.encode(pub_key.exponent().big_endian_without_leading_zero());
        let enc_key = EncodingKey::from_rsa_pem(pem_str.as_bytes()).expect("rsa pem");
        (n, e, enc_key)
    }

    fn sign_claims(claims: &GoogleIdTokenClaims, kid: &str, key: &EncodingKey) -> String {
        let mut header = Header::new(Algorithm::RS256);
        header.kid = Some(kid.to_owned());
        encode(&header, claims, key).expect("sign jwt")
    }

    #[test]
    fn verifies_valid_google_id_token() {
        let (n, e, key) = test_rsa_keypair();
        let jwks = GoogleJwkSet {
            keys: vec![GoogleJwk {
                kid: "kid-1".into(),
                kty: "RSA".into(),
                alg: Some("RS256".into()),
                n,
                e,
            }],
        };
        let exp = (chrono::Utc::now() + chrono::Duration::minutes(10)).timestamp() as usize;
        let claims = GoogleIdTokenClaims {
            iss: "https://accounts.google.com".into(),
            sub: "google-sub-123".into(),
            aud: "client-id-1".into(),
            email: Some("Driver@Example.com".into()),
            email_verified: true,
            name: Some("Driver".into()),
            exp,
        };
        let jwt = sign_claims(&claims, "kid-1", &key);
        let verified = verify_google_id_token_with_jwks(&jwt, &["client-id-1".into()], &jwks)
            .expect("valid google token");
        assert_eq!(verified.sub, "google-sub-123");
        assert_eq!(verified.email, "driver@example.com");
    }

    #[test]
    fn rejects_unverified_email_and_wrong_audience() {
        let (n, e, key) = test_rsa_keypair();
        let jwks = GoogleJwkSet {
            keys: vec![GoogleJwk {
                kid: "kid-1".into(),
                kty: "RSA".into(),
                alg: Some("RS256".into()),
                n,
                e,
            }],
        };
        let exp = (chrono::Utc::now() + chrono::Duration::minutes(10)).timestamp() as usize;

        let unverified = sign_claims(
            &GoogleIdTokenClaims {
                iss: "https://accounts.google.com".into(),
                sub: "sub-1".into(),
                aud: "client-id-1".into(),
                email: Some("a@b.com".into()),
                email_verified: false,
                name: None,
                exp,
            },
            "kid-1",
            &key,
        );
        assert!(matches!(
            verify_google_id_token_with_jwks(&unverified, &["client-id-1".into()], &jwks),
            Err(AppError::Forbidden)
        ));

        let wrong_aud = sign_claims(
            &GoogleIdTokenClaims {
                iss: "https://accounts.google.com".into(),
                sub: "sub-1".into(),
                aud: "other-client".into(),
                email: Some("a@b.com".into()),
                email_verified: true,
                name: None,
                exp,
            },
            "kid-1",
            &key,
        );
        assert!(matches!(
            verify_google_id_token_with_jwks(&wrong_aud, &["client-id-1".into()], &jwks),
            Err(AppError::Unauthorized)
        ));
    }
}
