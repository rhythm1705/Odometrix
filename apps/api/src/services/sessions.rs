//! Session authorization shared by HTTP and live connections.
use std::{
    collections::HashMap,
    sync::{OnceLock, RwLock},
    time::{Duration, Instant},
};

use sqlx::PgPool;
use uuid::Uuid;

use crate::{errors::AppError, middleware::auth::Claims};

const SESSION_CACHE_TTL: Duration = Duration::from_secs(15);
const SESSION_CACHE_MAX_ENTRIES: usize = 10_000;

type SessionCacheMap = HashMap<(Uuid, Option<Uuid>), Instant>;
static SESSION_CACHE: OnceLock<RwLock<SessionCacheMap>> = OnceLock::new();

fn session_cache() -> &'static RwLock<SessionCacheMap> {
    SESSION_CACHE.get_or_init(|| RwLock::new(HashMap::new()))
}

fn cache_has_valid(user_id: Uuid, sid: Option<Uuid>, now: Instant) -> bool {
    let Ok(guard) = session_cache().read() else {
        return false;
    };
    guard
        .get(&(user_id, sid))
        .is_some_and(|expires_at| *expires_at > now)
}

fn cache_insert(user_id: Uuid, sid: Option<Uuid>, now: Instant) {
    let Ok(mut guard) = session_cache().write() else {
        return;
    };
    if guard.len() >= SESSION_CACHE_MAX_ENTRIES {
        guard.retain(|_, expires_at| *expires_at > now);
        if guard.len() >= SESSION_CACHE_MAX_ENTRIES {
            guard.clear();
        }
    }
    guard.insert((user_id, sid), now + SESSION_CACHE_TTL);
}

pub fn invalidate_user_cache(user_id: Uuid) {
    if let Ok(mut guard) = session_cache().write() {
        guard.retain(|(uid, _), _| *uid != user_id);
    }
}

pub fn invalidate_family_cache(family_id: Uuid) {
    if let Ok(mut guard) = session_cache().write() {
        guard.retain(|(_, sid), _| *sid != Some(family_id));
    }
}

pub async fn require_enabled_session(pool: &PgPool, claims: &Claims) -> Result<(), AppError> {
    if claims.exp <= chrono::Utc::now().timestamp() {
        tracing::debug!(reason = "token_expired", "session rejected");
        return Err(AppError::Unauthorized);
    }
    let now = Instant::now();
    if cache_has_valid(claims.sub, claims.sid, now) {
        return Ok(());
    }
    let enabled =
        sqlx::query_scalar::<_, bool>("SELECT NOT is_disabled FROM odometrix.users WHERE id = $1")
            .bind(claims.sub)
            .fetch_optional(pool)
            .await?
            .ok_or_else(|| {
                tracing::debug!(reason = "user_missing", "session rejected");
                AppError::Unauthorized
            })?;
    if !enabled {
        tracing::debug!(reason = "account_disabled", "session rejected");
        return Err(AppError::Forbidden);
    }
    // Old JWTs have no sid and expire within the existing 15-minute lifetime.
    if let Some(sid) = claims.sid {
        let active: bool = sqlx::query_scalar(
            "SELECT EXISTS(SELECT 1 FROM odometrix.session_families f
             WHERE f.id=$1 AND f.user_id=$2 AND f.revoked_at IS NULL
               AND EXISTS(SELECT 1 FROM odometrix.refresh_tokens t
                 WHERE t.family_id=f.id AND t.revoked_at IS NULL AND t.expires_at > now()))",
        )
        .bind(sid)
        .bind(claims.sub)
        .fetch_one(pool)
        .await?;
        if !active {
            tracing::debug!(reason = "session_inactive", "session rejected");
            return Err(AppError::Unauthorized);
        }
    }
    cache_insert(claims.sub, claims.sid, now);
    Ok(())
}

pub async fn revoke_family(
    tx: &mut sqlx::Transaction<'_, sqlx::Postgres>,
    family_id: Uuid,
) -> Result<(), AppError> {
    sqlx::query(
        "UPDATE odometrix.session_families SET revoked_at=COALESCE(revoked_at, now()) WHERE id=$1",
    )
    .bind(family_id)
    .execute(&mut **tx)
    .await?;
    sqlx::query("UPDATE odometrix.refresh_tokens SET revoked_at=COALESCE(revoked_at, now()) WHERE family_id=$1")
        .bind(family_id).execute(&mut **tx).await?;
    invalidate_family_cache(family_id);
    Ok(())
}

pub async fn revoke_user_sessions(
    tx: &mut sqlx::Transaction<'_, sqlx::Postgres>,
    user_id: Uuid,
) -> Result<(), AppError> {
    // Match refresh's family-before-token lock order. A rotation which wins the
    // lock finishes first, then its new descendant is revoked in this snapshot.
    let families: Vec<Uuid> = sqlx::query_scalar(
        "SELECT id FROM odometrix.session_families WHERE user_id=$1 ORDER BY id FOR UPDATE",
    )
    .bind(user_id)
    .fetch_all(&mut **tx)
    .await?;
    for family in families {
        revoke_family(tx, family).await?;
    }
    invalidate_user_cache(user_id);
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn session_cache_hits_and_invalidates_by_user_and_family() {
        let user_id = Uuid::new_v4();
        let fam1 = Uuid::new_v4();
        let fam2 = Uuid::new_v4();
        let now = Instant::now();

        cache_insert(user_id, Some(fam1), now);
        cache_insert(user_id, Some(fam2), now);
        assert!(cache_has_valid(user_id, Some(fam1), now));
        assert!(cache_has_valid(user_id, Some(fam2), now));

        invalidate_family_cache(fam1);
        assert!(!cache_has_valid(user_id, Some(fam1), now));
        assert!(cache_has_valid(user_id, Some(fam2), now));

        invalidate_user_cache(user_id);
        assert!(!cache_has_valid(user_id, Some(fam2), now));
    }
}
