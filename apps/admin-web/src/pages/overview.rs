use leptos::prelude::*;
use wasm_bindgen_futures::spawn_local;

use crate::{
    api::{
        fleet::fetch_stewardship,
        security::{fetch_security_status, SecurityStatusResponse},
        system::{fetch_app_version, fetch_health, AppVersionResponse},
        users::{fetch_overview, AdminOverviewResponse},
    },
    components::{gloo_timers_sleep_ms, AppCtx},
};

#[component]
pub fn OverviewView(base: String, token: String) -> impl IntoView {
    let ctx = expect_context::<AppCtx>();
    let data = RwSignal::new(Option::<AdminOverviewResponse>::None);
    let sec = RwSignal::new(Option::<SecurityStatusResponse>::None);
    let steward = RwSignal::new(Option::<serde_json::Value>::None);
    let health = RwSignal::new(Option::<String>::None);
    let version = RwSignal::new(Option::<AppVersionResponse>::None);
    let auto_refresh_secs = RwSignal::new(0_u32);
    let loading = RwSignal::new(false);

    let reload = {
        let base = base.clone();
        let token = token.clone();
        move || {
            let b = base.clone();
            let t = token.clone();
            loading.set(true);
            spawn_local(async move {
                match fetch_overview(&b, &t).await {
                    Ok(ov) => data.set(Some(ov)),
                    Err(e) => ctx.toast_err(&e),
                }
                if let Ok(s) = fetch_security_status(&b, &t).await {
                    sec.set(Some(s));
                }
                if let Ok(st) = fetch_stewardship(&b, &t).await {
                    steward.set(Some(st));
                }
                match fetch_health(&b).await {
                    Ok(h) => health.set(Some(h)),
                    Err(_) => health.set(Some("degraded".into())),
                }
                if let Ok(v) = fetch_app_version(&b, &t).await {
                    version.set(Some(v));
                }
                loading.set(false);
            });
        }
    };

    reload();

    Effect::new({
        let reload = reload.clone();
        move |_| {
            let secs = auto_refresh_secs.get();
            if secs == 0 {
                return;
            }
            let reload = reload.clone();
            spawn_local(async move {
                loop {
                    gloo_timers_sleep_ms((secs * 1000) as i32).await;
                    if auto_refresh_secs.get_untracked() != secs {
                        break;
                    }
                    reload();
                }
            });
        }
    });

    view! {
        <div>
            <div class="row-inline" style="justify-content: space-between; margin-bottom: 16px;">
                <h2 style="margin: 0;">"System Overview"</h2>
                <div class="row-inline">
                    <select
                        style="width: auto; padding: 6px 10px;"
                        prop:value=move || auto_refresh_secs.get().to_string()
                        on:change=move |ev| {
                            let val = event_target_value(&ev).parse::<u32>().unwrap_or(0);
                            auto_refresh_secs.set(val);
                        }
                    >
                        <option value="0">"Auto-refresh: Off"</option>
                        <option value="15">"Auto-refresh: 15s"</option>
                        <option value="30">"Auto-refresh: 30s"</option>
                    </select>
                    <button
                        type="button"
                        class="btn btn-secondary"
                        style="margin-top: 0; padding: 6px 12px;"
                        disabled=move || loading.get()
                        on:click=move |_| reload()
                    >
                        {move || if loading.get() { "Refreshing..." } else { "Refresh" }}
                    </button>
                </div>
            </div>

            <div class="card">
                <h3 style="margin-top: 0;">"Service Health & Version"</h3>
                <div class="row-inline">
                    <span class=move || {
                        if health.get().as_deref() == Some("ok") { "badge ok" } else { "badge warn" }
                    }>
                        {move || format!("API Health: {}", health.get().unwrap_or_else(|| "checking...".into()))}
                    </span>
                    {move || version.get().map(|v| {
                        let ver = v.version.or(v.build_version).unwrap_or_else(|| "unknown".into());
                        let commit = v.commit.map(|c| format!(" ({c})")).unwrap_or_default();
                        view! { <span class="badge">{format!("Version: {ver}{commit}")}</span> }
                    })}
                </div>
            </div>

            {move || data.get().map(|ov| view! {
                <div>
                    <div class="grid-cards">
                        <div class="card">
                            <div class="stat-label">"Total Users"</div>
                            <div class="stat-value">{ov.total_users}</div>
                        </div>
                        <div class="card">
                            <div class="stat-label">"Active Users"</div>
                            <div class="stat-value">{ov.active_users}</div>
                        </div>
                        <div class="card">
                            <div class="stat-label">"Disabled Users"</div>
                            <div class="stat-value">{ov.disabled_users}</div>
                        </div>
                        <div class="card">
                            <div class="stat-label">"Total Vehicles"</div>
                            <div class="stat-value">{ov.total_vehicles}</div>
                        </div>
                        <div class="card">
                            <div class="stat-label">"Mobile Email Sign-Up"</div>
                            <div class="stat-value" style="font-size: 1.1rem; margin-top: 10px;">
                                {if ov.saas_open_signup { "Open" } else { "Invite Only" }}
                            </div>
                        </div>
                    </div>

                    <div class="card">
                        <h3 style="margin-top: 0;">"Vehicles by Provider"</h3>
                        <div class="row-inline">
                            {if ov.vehicles_by_provider.is_empty() {
                                view! { <span class="stat-label">"No vehicles enrolled yet."</span> }.into_any()
                            } else {
                                ov.vehicles_by_provider.into_iter().map(|p| view! {
                                    <span class="badge">{format!("{}: {}", p.provider.to_uppercase(), p.count)}</span>
                                }).collect_view().into_any()
                            }}
                        </div>
                    </div>

                    <div class="card">
                        <div class="row-inline" style="justify-content: space-between; margin-bottom: 10px;">
                            <h3 style="margin: 0;">"Recent Security Audit Events"</h3>
                            <a href="#security" class="btn btn-secondary btn-sm" style="text-decoration: none;">"Full Audit Log →"</a>
                        </div>
                        <div class="table-wrap">
                            <table>
                                <thead>
                                    <tr><th>"Event"</th><th>"Target"</th><th>"Outcome"</th><th>"Time"</th></tr>
                                </thead>
                                <tbody>
                                    {ov.recent_audit_events.into_iter().map(|ev| view! {
                                        <tr>
                                            <td>{ev.event}</td>
                                            <td>{ev.target.unwrap_or_else(|| "-".into())}</td>
                                            <td><span class="badge ok">{ev.outcome}</span></td>
                                            <td>{ev.created_at}</td>
                                        </tr>
                                    }).collect_view()}
                                </tbody>
                            </table>
                        </div>
                    </div>
                </div>
            })}

            {move || sec.get().map(|s| view! {
                <div class="card">
                    <h3 style="margin-top: 0;">"Security Status"</h3>
                    <div class="row-inline">
                        <span class="badge">{format!("Key Source: {}", s.cryptographic_key_source)}</span>
                        <span class=if s.database_key_shared_fate { "badge warn" } else { "badge ok" }>
                            {if s.database_key_shared_fate { "Shared-Fate DB Key" } else { "External Key Isolation" }}
                        </span>
                        <span class="badge">{format!("Audit Retention: {} days", s.security_event_retention_days)}</span>
                        <span class="badge">{if s.setup_proof_available { "Setup Proof: Available" } else { "Setup Proof: Not Set" }}</span>
                    </div>
                </div>
            })}

            {move || steward.get().map(|st| view! {
                <div class="card">
                    <div class="row-inline" style="justify-content: space-between; margin-bottom: 10px;">
                        <h3 style="margin: 0;">"Rivian Stewardship (Last 24h)"</h3>
                        <a href="#fleet" class="btn btn-secondary btn-sm" style="text-decoration: none;">"Open Fleet & Ingestion →"</a>
                    </div>
                    <div class="row-inline">
                        <span class="badge">{format!("Active Collectors: {}", st["active_collectors"].as_i64().unwrap_or(0))}</span>
                        <span class="badge">{format!("WS Messages: {}", st["totals"]["ws_messages_received"].as_i64().unwrap_or(0))}</span>
                        <span class="badge">{format!("Writes Persisted: {}", st["totals"]["telemetry_writes_persisted"].as_i64().unwrap_or(0))}</span>
                        <span class="badge">{format!("Writes Suppressed: {}", st["totals"]["telemetry_writes_suppressed"].as_i64().unwrap_or(0))}</span>
                        <span class="badge">{format!("Lock Skips: {}", st["totals"]["collector_lock_skips"].as_i64().unwrap_or(0))}</span>
                    </div>
                </div>
            })}
        </div>
    }
}
