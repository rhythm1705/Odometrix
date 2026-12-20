use std::fmt;

use gloo_net::http::Request;
use serde::{de::DeserializeOwned, Deserialize, Serialize};

pub mod backups;
pub mod demo_fleet;
pub mod fleet;
pub mod security;
pub mod system;
pub mod users;

const DEFAULT_STAGING_URL: &str = "https://odometrix-staging.up.railway.app";
const STORAGE_API_BASE: &str = "odometrix_admin_api_base";
const STORAGE_TOKEN: &str = "odometrix_admin_access_token";

#[derive(Debug, Clone)]
pub struct ApiError {
    pub status: u16,
    pub message: String,
}

impl ApiError {
    pub fn is_unauthorized(&self) -> bool {
        self.status == 401
    }
}

impl fmt::Display for ApiError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{}", self.message)
    }
}

pub fn default_api_base() -> String {
    if let Some(window) = web_sys::window() {
        let is_local = window
            .location()
            .hostname()
            .map(|h| h == "127.0.0.1" || h == "localhost")
            .unwrap_or(false);
        if is_local {
            if let Ok(Some(storage)) = window.local_storage() {
                if let Ok(Some(saved)) = storage.get_item(STORAGE_API_BASE) {
                    let trimmed = saved.trim().trim_end_matches('/').to_owned();
                    if !trimmed.is_empty() && trimmed != DEFAULT_STAGING_URL {
                        return trimmed;
                    }
                }
            }
        }
        if let Ok(origin) = window.location().origin() {
            return origin.trim_end_matches('/').to_owned();
        }
    }
    DEFAULT_STAGING_URL.to_owned()
}

pub fn environment_badge(base: &str) -> (&'static str, &'static str) {
    let lower = base.to_ascii_lowercase();
    if lower.contains("odometrix-staging") || lower.contains("staging") {
        ("STAGING", "badge warn")
    } else if lower.contains("odometrix-production") {
        ("PRODUCTION", "badge ok")
    } else {
        ("CUSTOM / LOCAL", "badge")
    }
}

pub fn save_api_base(base: &str) {
    if let Some(window) = web_sys::window() {
        if let Ok(Some(storage)) = window.local_storage() {
            let _ = storage.set_item(STORAGE_API_BASE, base.trim().trim_end_matches('/'));
        }
    }
}

pub fn load_saved_token() -> Option<String> {
    let window = web_sys::window()?;
    let storage = window.local_storage().ok()??;
    storage
        .get_item(STORAGE_TOKEN)
        .ok()
        .flatten()
        .filter(|s| !s.is_empty())
}

pub fn save_token(token: Option<&str>) {
    if let Some(window) = web_sys::window() {
        if let Ok(Some(storage)) = window.local_storage() {
            match token {
                Some(t) => {
                    let _ = storage.set_item(STORAGE_TOKEN, t);
                }
                None => {
                    let _ = storage.remove_item(STORAGE_TOKEN);
                }
            }
        }
    }
}

async fn parse_error(resp: gloo_net::http::Response, context: &str) -> ApiError {
    let status = resp.status();
    let text = resp.text().await.unwrap_or_default();
    if let Ok(val) = serde_json::from_str::<serde_json::Value>(&text) {
        if let Some(msg) = val
            .get("error")
            .and_then(|e| e.get("message"))
            .and_then(|m| m.as_str())
            .or_else(|| val.get("message").and_then(|m| m.as_str()))
            .or_else(|| val.get("error").and_then(|e| e.as_str()))
        {
            return ApiError {
                status,
                message: format!("{msg} (HTTP {status})"),
            };
        }
    }
    let fallback = if text.trim().is_empty() {
        format!("{context} (HTTP {status})")
    } else {
        format!("{context}: {} (HTTP {status})", text.trim())
    };
    ApiError {
        status,
        message: fallback,
    }
}

pub async fn get_json<T: DeserializeOwned>(
    base: &str,
    token: &str,
    path: &str,
    context: &str,
) -> Result<T, ApiError> {
    let url = format!("{base}{path}");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?;
    if !resp.ok() {
        return Err(parse_error(resp, context).await);
    }
    resp.json().await.map_err(|e| ApiError {
        status: 0,
        message: e.to_string(),
    })
}

pub async fn post_json<B: Serialize, T: DeserializeOwned>(
    base: &str,
    token: &str,
    path: &str,
    body: &B,
    context: &str,
) -> Result<T, ApiError> {
    let url = format!("{base}{path}");
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(body)
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?
        .send()
        .await
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?;
    if !resp.ok() {
        return Err(parse_error(resp, context).await);
    }
    resp.json().await.map_err(|e| ApiError {
        status: 0,
        message: e.to_string(),
    })
}

pub async fn post_empty(
    base: &str,
    token: &str,
    path: &str,
    context: &str,
) -> Result<String, ApiError> {
    let url = format!("{base}{path}");
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?;
    if !resp.ok() {
        return Err(parse_error(resp, context).await);
    }
    Ok(resp.text().await.unwrap_or_else(|_| "OK".into()))
}

pub async fn put_json<B: Serialize, T: DeserializeOwned>(
    base: &str,
    token: &str,
    path: &str,
    body: &B,
    context: &str,
) -> Result<T, ApiError> {
    let url = format!("{base}{path}");
    let resp = Request::put(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(body)
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?
        .send()
        .await
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?;
    if !resp.ok() {
        return Err(parse_error(resp, context).await);
    }
    resp.json().await.map_err(|e| ApiError {
        status: 0,
        message: e.to_string(),
    })
}

pub async fn patch_json<B: Serialize>(
    base: &str,
    token: &str,
    path: &str,
    body: &B,
    context: &str,
) -> Result<(), ApiError> {
    let url = format!("{base}{path}");
    let resp = Request::patch(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(body)
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?
        .send()
        .await
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?;
    if !resp.ok() {
        return Err(parse_error(resp, context).await);
    }
    Ok(())
}

pub async fn delete_req(
    base: &str,
    token: &str,
    path: &str,
    context: &str,
) -> Result<(), ApiError> {
    let url = format!("{base}{path}");
    let resp = Request::delete(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?;
    if !resp.ok() {
        return Err(parse_error(resp, context).await);
    }
    Ok(())
}

#[derive(Debug, Clone, Deserialize)]
pub struct LoginResponse {
    pub access_token: String,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct MeResponse {
    #[serde(alias = "user_id")]
    pub id: String,
    pub email: String,
    pub role: String,
}

pub async fn login(base: &str, email: &str, password: &str) -> Result<String, ApiError> {
    let url = format!("{base}/v1/auth/login");
    let body = serde_json::json!({ "email": email, "password": password });
    let resp = Request::post(&url)
        .header("x-odometrix-auth-mode", "native-token")
        .json(&body)
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?
        .send()
        .await
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?;
    if !resp.ok() {
        return Err(parse_error(resp, "Login failed").await);
    }
    let data: LoginResponse = resp.json().await.map_err(|e| ApiError {
        status: 0,
        message: e.to_string(),
    })?;
    Ok(data.access_token)
}

pub async fn fetch_me(base: &str, token: &str) -> Result<MeResponse, ApiError> {
    get_json(base, token, "/v1/auth/me", "Session check failed").await
}

pub async fn init_docs_session(base: &str, token: &str) -> Result<(), ApiError> {
    let url = format!("{base}/v1/admin/docs-session");
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .credentials(web_sys::RequestCredentials::Include)
        .send()
        .await
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?;
    if !resp.ok() {
        return Err(parse_error(resp, "Docs auth failed").await);
    }
    Ok(())
}
