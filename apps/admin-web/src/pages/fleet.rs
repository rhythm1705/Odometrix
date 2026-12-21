use leptos::prelude::*;
use wasm_bindgen_futures::spawn_local;

use crate::{
    api::fleet::{
        fetch_admin_vehicles, fetch_stewardship, fetch_vehicle_jobs, run_vehicle_job,
        set_vehicle_collection_paused, trigger_vehicle_backfill, AdminVehicleItem,
        MaintenanceJobItem,
    },
    components::AppCtx,
};

#[component]
pub fn FleetView(base: String, token: String) -> impl IntoView {
    let ctx = expect_context::<AppCtx>();
    let vehicles = RwSignal::new(Vec::<AdminVehicleItem>::new());
    let stewardship = RwSignal::new(Option::<serde_json::Value>::None);
    let selected_id = RwSignal::new(Option::<String>::None);
    let vehicle_jobs = RwSignal::new(Vec::<MaintenanceJobItem>::new());
    let search = RwSignal::new(String::new());
    let loading = RwSignal::new(false);

    let reload = {
        let base = base.clone();
        let token = token.clone();
        move || {
            let b = base.clone();
            let t = token.clone();
            loading.set(true);
            spawn_local(async move {
                match fetch_admin_vehicles(&b, &t).await {
                    Ok(list) => vehicles.set(list),
                    Err(e) => ctx.toast_err(&e),
                }
                if let Ok(st) = fetch_stewardship(&b, &t).await {
                    stewardship.set(Some(st));
                }
                loading.set(false);
            });
        }
    };

    reload();

    let load_jobs = {
        let base = base.clone();
        let token = token.clone();
        move |vid: String| {
            let b = base.clone();
            let t = token.clone();
            selected_id.set(Some(vid.clone()));
            spawn_local(async move {
                match fetch_vehicle_jobs(&b, &t, &vid).await {
                    Ok(j) => vehicle_jobs.set(j),
                    Err(e) => ctx.toast_err(&e),
                }
            });
        }
    };

    view! {
        <div>
            <div class="row-inline" style="justify-content: space-between; margin-bottom: 16px;">
                <h2 style="margin: 0;">"Fleet & Ingestion"</h2>
                <button
                    type="button"
                    class="btn btn-secondary"
                    style="margin-top: 0;"
                    disabled=move || loading.get()
                    on:click={
                        let reload = reload.clone();
                        move |_| reload()
                    }
                >{move || if loading.get() { "Refreshing..." } else { "Refresh Fleet" }}</button>
            </div>

            {move || stewardship.get().map(|st| view! {
                <div class="grid-cards">
                    <div class="card">
                        <div class="stat-label">"Active Collectors"</div>
                        <div class="stat-value">{st["active_collectors"].as_i64().unwrap_or(0)}</div>
                    </div>
                    <div class="card">
                        <div class="stat-label">"WS Messages (24h)"</div>
                        <div class="stat-value">{st["totals"]["ws_messages_received"].as_i64().unwrap_or(0)}</div>
                    </div>
                    <div class="card">
                        <div class="stat-label">"Writes Persisted"</div>
                        <div class="stat-value">{st["totals"]["telemetry_writes_persisted"].as_i64().unwrap_or(0)}</div>
                    </div>
                    <div class="card">
                        <div class="stat-label">"Writes Suppressed"</div>
                        <div class="stat-value">{st["totals"]["telemetry_writes_suppressed"].as_i64().unwrap_or(0)}</div>
                    </div>
                </div>
            })}

            <div class="card">
                <div class="filter-bar" style="margin-bottom: 12px;">
                    <input
                        type="text"
                        placeholder="Filter by vehicle, owner, or provider..."
                        style="max-width: 340px;"
                        prop:value=move || search.get()
                        on:input=move |ev| search.set(event_target_value(&ev))
                    />
                </div>
                <div class="table-wrap">
                    <table>
                        <thead>
                            <tr>
                                <th>"Vehicle"</th>
                                <th>"Provider"</th>
                                <th>"Owner"</th>
                                <th>"Collection"</th>
                                <th>"Health"</th>
                                <th>"Last Seen"</th>
                                <th>"Actions"</th>
                            </tr>
                        </thead>
                        <tbody>
                            {{
                                let base_tbl = base.clone();
                                let token_tbl = token.clone();
                                move || {
                                let q = search.get().to_lowercase();
                                let base_row = base_tbl.clone();
                                let token_row = token_tbl.clone();
                                let reload_row = reload.clone();
                                let load_jobs_row = load_jobs.clone();
                                vehicles.get().into_iter().filter(|v| {
                                    if q.is_empty() {
                                        return true;
                                    }
                                    v.display_name.to_lowercase().contains(&q)
                                        || v.model.to_lowercase().contains(&q)
                                        || v.provider.as_deref().unwrap_or("").to_lowercase().contains(&q)
                                        || v.owner_email.as_deref().unwrap_or("").to_lowercase().contains(&q)
                                }).map(|v| {
                                    let vid = v.id.clone();
                                    let paused = v.collection_paused.unwrap_or(false);
                                    let health = v.worker_health.clone().unwrap_or_else(|| "unknown".into());
                                    let health_cls = match health.as_str() {
                                        "connected" | "ok" => "badge ok",
                                        "paused" | "idle" => "badge",
                                        _ => "badge warn",
                                    };
                                    let b1 = base_row.clone();
                                    let t1 = token_row.clone();
                                    let r1 = reload_row.clone();
                                    let vid1 = vid.clone();
                                    let b2 = base_row.clone();
                                    let t2 = token_row.clone();
                                    let vid2 = vid.clone();
                                    let lj = load_jobs_row.clone();
                                    let vid3 = vid.clone();
                                    view! {
                                        <tr>
                                            <td>
                                                <strong>{v.display_name}</strong>
                                                <div class="stat-label">{v.model}</div>
                                            </td>
                                            <td><span class="badge">{v.provider.unwrap_or_else(|| "-".into()).to_uppercase()}</span></td>
                                            <td>{v.owner_email.unwrap_or_else(|| "-".into())}</td>
                                            <td>
                                                {if paused {
                                                    view! { <span class="badge warn">"Paused"</span> }.into_any()
                                                } else {
                                                    view! { <span class="badge ok">"Active"</span> }.into_any()
                                                }}
                                            </td>
                                            <td><span class=health_cls>{health}</span></td>
                                            <td>{v.last_seen_at.unwrap_or_else(|| "-".into())}</td>
                                            <td>
                                                <div class="row-inline">
                                                    <button
                                                        type="button"
                                                        class="btn btn-secondary btn-sm"
                                                        on:click=move |_| {
                                                            let b = b1.clone();
                                                            let t = t1.clone();
                                                            let id = vid1.clone();
                                                            let r = r1.clone();
                                                            spawn_local(async move {
                                                                match set_vehicle_collection_paused(&b, &t, &id, !paused).await {
                                                                    Ok(_) => {
                                                                        ctx.toast_ok(if paused { "Collection resumed." } else { "Collection paused." });
                                                                        r();
                                                                    }
                                                                    Err(e) => ctx.toast_err(&e),
                                                                }
                                                            });
                                                        }
                                                    >{if paused { "Resume" } else { "Pause" }}</button>
                                                    <button
                                                        type="button"
                                                        class="btn btn-secondary btn-sm"
                                                        on:click=move |_| {
                                                            let b = b2.clone();
                                                            let t = t2.clone();
                                                            let id = vid2.clone();
                                                            spawn_local(async move {
                                                                match trigger_vehicle_backfill(&b, &t, &id).await {
                                                                    Ok(_) => ctx.toast_ok("Vehicle backfill triggered."),
                                                                    Err(e) => ctx.toast_err(&e),
                                                                }
                                                            });
                                                        }
                                                    >"Backfill"</button>
                                                    <button
                                                        type="button"
                                                        class="btn btn-secondary btn-sm"
                                                        on:click=move |_| lj(vid3.clone())
                                                    >"Jobs"</button>
                                                </div>
                                            </td>
                                        </tr>
                                    }
                                }).collect_view()
                            }}}
                        </tbody>
                    </table>
                </div>
            </div>

            {move || selected_id.get().map(|vid| {
                let b_j = base.clone();
                let t_j = token.clone();
                let vid_j = vid.clone();
                view! {
                    <div class="card">
                        <div class="row-inline" style="justify-content: space-between; margin-bottom: 10px;">
                            <h3 style="margin: 0;">{format!("Vehicle Maintenance Jobs ({vid})")}</h3>
                            <button
                                type="button"
                                class="btn btn-secondary btn-sm"
                                on:click=move |_| selected_id.set(None)
                            >"Close"</button>
                        </div>
                        <div class="table-wrap">
                            <table>
                                <thead>
                                    <tr><th>"Job"</th><th>"Status"</th><th>"Detail"</th><th>"Action"</th></tr>
                                </thead>
                                <tbody>
                                    {move || vehicle_jobs.get().into_iter().map(|j| {
                                        let kind = j.kind.clone();
                                        let b = b_j.clone();
                                        let t = t_j.clone();
                                        let id = vid_j.clone();
                                        view! {
                                            <tr>
                                                <td>{j.title}</td>
                                                <td><span class="badge">{j.status}</span></td>
                                                <td>{j.detail.unwrap_or_else(|| "-".into())}</td>
                                                <td>
                                                    <button
                                                        type="button"
                                                        class="btn btn-secondary btn-sm"
                                                        on:click=move |_| {
                                                            let b2 = b.clone();
                                                            let t2 = t.clone();
                                                            let id2 = id.clone();
                                                            let k2 = kind.clone();
                                                            spawn_local(async move {
                                                                match run_vehicle_job(&b2, &t2, &id2, &k2).await {
                                                                    Ok(_) => {
                                                                        ctx.toast_ok(format!("Started vehicle job {k2}."));
                                                                        if let Ok(list) = fetch_vehicle_jobs(&b2, &t2, &id2).await {
                                                                            vehicle_jobs.set(list);
                                                                        }
                                                                    }
                                                                    Err(e) => ctx.toast_err(&e),
                                                                }
                                                            });
                                                        }
                                                    >"Run"</button>
                                                </td>
                                            </tr>
                                        }
                                    }).collect_view()}
                                </tbody>
                            </table>
                        </div>
                    </div>
                }
            })}

            {move || stewardship.get().and_then(|st| st["vehicles"].as_array().cloned()).map(|rows| view! {
                <div class="card">
                    <h3 style="margin-top: 0;">"Per-Vehicle Rivian Stewardship Counters (24h)"</h3>
                    <div class="table-wrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>"Vehicle"</th>
                                    <th>"Health"</th>
                                    <th>"WS Msgs"</th>
                                    <th>"Reconnects"</th>
                                    <th>"Persisted"</th>
                                    <th>"Suppressed"</th>
                                    <th>"Lock Skips"</th>
                                </tr>
                            </thead>
                            <tbody>
                                {rows.into_iter().map(|r| view! {
                                    <tr>
                                        <td>{r["display_name"].as_str().unwrap_or("-").to_owned()}</td>
                                        <td><span class="badge">{r["worker_health"].as_str().unwrap_or("unknown").to_owned()}</span></td>
                                        <td>{r["ws_messages_received"].as_i64().unwrap_or(0)}</td>
                                        <td>{r["ws_reconnects"].as_i64().unwrap_or(0)}</td>
                                        <td>{r["telemetry_writes_persisted"].as_i64().unwrap_or(0)}</td>
                                        <td>{r["telemetry_writes_suppressed"].as_i64().unwrap_or(0)}</td>
                                        <td>{r["collector_lock_skips"].as_i64().unwrap_or(0)}</td>
                                    </tr>
                                }).collect_view()}
                            </tbody>
                        </table>
                    </div>
                </div>
            })}
        </div>
    }
}
