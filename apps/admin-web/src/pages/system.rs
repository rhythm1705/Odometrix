use leptos::prelude::*;
use wasm_bindgen_futures::spawn_local;

use crate::{
    api::{
        fleet::MaintenanceJobItem,
        system::{
            external_connection_action, fetch_external_connections, fetch_maintenance_jobs,
            fetch_timezone, fetch_update_check, run_maintenance_job, save_timezone,
            save_update_check, update_external_connection, ExternalConnectionItem,
            UpdateCheckSettings, UpdateExternalConnectionRequest,
        },
    },
    components::AppCtx,
};

#[component]
pub fn SystemView(base: String, token: String) -> impl IntoView {
    let ctx = expect_context::<AppCtx>();
    let timezone = RwSignal::new(String::new());
    let uc_enabled = RwSignal::new(false);
    let uc_freq = RwSignal::new("daily".to_owned());
    let conns = RwSignal::new(Vec::<ExternalConnectionItem>::new());
    let jobs = RwSignal::new(Vec::<MaintenanceJobItem>::new());

    // Connection editor state
    let editing_conn = RwSignal::new(Option::<ExternalConnectionItem>::None);
    let conn_enabled = RwSignal::new(false);
    let conn_mode = RwSignal::new("default".to_owned());
    let conn_base_url = RwSignal::new(String::new());
    let conn_forecast_url = RwSignal::new(String::new());
    let conn_archive_url = RwSignal::new(String::new());
    let conn_weather_prec = RwSignal::new(String::new());
    let conn_allowlist = RwSignal::new(String::new());

    {
        let b = base.clone();
        let t = token.clone();
        spawn_local(async move {
            if let Ok(tz) = fetch_timezone(&b, &t).await {
                timezone.set(tz);
            }
            if let Ok(uc) = fetch_update_check(&b, &t).await {
                uc_enabled.set(uc.enabled);
                uc_freq.set(uc.frequency);
            }
            if let Ok(c) = fetch_external_connections(&b, &t).await {
                conns.set(c);
            }
            if let Ok(j) = fetch_maintenance_jobs(&b, &t).await {
                jobs.set(j);
            }
        });
    }

    let open_conn_editor = move |c: ExternalConnectionItem| {
        conn_enabled.set(c.enabled);
        conn_mode.set(c.mode.clone());
        conn_base_url.set(
            c.base_url
                .clone()
                .or_else(|| c.endpoint.clone())
                .unwrap_or_default(),
        );
        conn_forecast_url.set(c.forecast_url.clone().unwrap_or_default());
        conn_archive_url.set(c.archive_url.clone().unwrap_or_default());
        conn_weather_prec.set(c.weather_precision.clone().unwrap_or_default());
        conn_allowlist.set(c.private_network_allowlist.join(", "));
        editing_conn.set(Some(c));
    };

    let b_tz = base.clone();
    let t_tz = token.clone();
    let b_uc = base.clone();
    let t_uc = token.clone();
    let b_dis = base.clone();
    let t_dis = token.clone();
    let b_conns = base.clone();
    let t_conns = token.clone();
    let b_save_conn = base.clone();
    let t_save_conn = token.clone();

    view! {
        <div>
            <h2>"System & Operations"</h2>

            <div class="card">
                <h3 style="margin-top: 0;">"Installation Timezone & Update Checks"</h3>
                <div class="row-inline" style="margin-bottom: 12px;">
                    <input
                        type="text"
                        placeholder="America/Los_Angeles"
                        style="max-width: 260px;"
                        prop:value=move || timezone.get()
                        on:input=move |ev| timezone.set(event_target_value(&ev))
                    />
                    <button
                        type="button"
                        class="btn"
                        style="margin-top: 0;"
                        on:click=move |_| {
                            let b = b_tz.clone();
                            let t = t_tz.clone();
                            let tz = timezone.get_untracked();
                            spawn_local(async move {
                                match save_timezone(&b, &t, &tz).await {
                                    Ok(saved) => ctx.toast_ok(format!("Timezone saved: {saved}")),
                                    Err(e) => ctx.toast_err(&e),
                                }
                            });
                        }
                    >"Save Timezone"</button>
                </div>
                <div class="row-inline">
                    <div class="checkbox-row" style="margin: 0;">
                        <input type="checkbox" prop:checked=move || uc_enabled.get() on:change=move |ev| uc_enabled.set(event_target_checked(&ev)) />
                        <span>"Enable update checks"</span>
                    </div>
                    <select
                        style="max-width: 160px; margin-bottom: 0;"
                        prop:value=move || uc_freq.get()
                        on:change=move |ev| uc_freq.set(event_target_value(&ev))
                    >
                        <option value="hourly">"hourly"</option>
                        <option value="daily">"daily"</option>
                        <option value="weekly">"weekly"</option>
                        <option value="monthly">"monthly"</option>
                    </select>
                    <button
                        type="button"
                        class="btn btn-secondary"
                        style="margin-top: 0;"
                        on:click=move |_| {
                            let b = b_uc.clone();
                            let t = t_uc.clone();
                            let req = UpdateCheckSettings {
                                enabled: uc_enabled.get_untracked(),
                                frequency: uc_freq.get_untracked(),
                            };
                            spawn_local(async move {
                                match save_update_check(&b, &t, &req).await {
                                    Ok(_) => ctx.toast_ok("Update check settings saved."),
                                    Err(e) => ctx.toast_err(&e),
                                }
                            });
                        }
                    >"Save Update Check"</button>
                </div>
            </div>

            <div class="card">
                <div class="row-inline" style="justify-content: space-between; margin-bottom: 10px;">
                    <h3 style="margin: 0;">"External Connections"</h3>
                    <button
                        type="button"
                        class="btn btn-secondary"
                        style="margin-top: 0;"
                        on:click=move |_| {
                            let b = b_dis.clone();
                            let t = t_dis.clone();
                            spawn_local(async move {
                                match external_connection_action(&b, &t, "/disable-optional").await {
                                    Ok(_) => {
                                        ctx.toast_ok("Optional external connections disabled.");
                                        if let Ok(c) = fetch_external_connections(&b, &t).await {
                                            conns.set(c);
                                        }
                                    }
                                    Err(e) => ctx.toast_err(&e),
                                }
                            });
                        }
                    >"Disable Optional"</button>
                </div>
                <div class="table-wrap">
                    <table>
                        <thead><tr><th>"Name"</th><th>"Mode"</th><th>"Enabled"</th><th>"Today"</th><th>"Actions"</th></tr></thead>
                        <tbody>
                            {move || conns.get().into_iter().map(|c| {
                                let cid = c.id.clone();
                                let c_edit = c.clone();
                                let editable = c.editable;
                                let b = b_conns.clone();
                                let t = t_conns.clone();
                                let b2 = b_conns.clone();
                                let t2 = t_conns.clone();
                                let cid2 = cid.clone();
                                view! {
                                    <tr>
                                        <td>
                                            <strong>{c.name}</strong>
                                            {c.last_error.map(|e| view! { <div class="stat-label" style="color: var(--red);">{e}</div> })}
                                        </td>
                                        <td><span class="badge">{c.mode}</span></td>
                                        <td>
                                            {if c.enabled {
                                                view! { <span class="badge ok">"Enabled"</span> }.into_any()
                                            } else {
                                                view! { <span class="badge">"Disabled"</span> }.into_any()
                                            }}
                                        </td>
                                        <td>{c.request_count_today}</td>
                                        <td>
                                            <div class="row-inline">
                                                {editable.then(|| view! {
                                                    <button
                                                        type="button"
                                                        class="btn btn-secondary btn-sm"
                                                        on:click=move |_| open_conn_editor(c_edit.clone())
                                                    >"Configure"</button>
                                                })}
                                                <button
                                                    type="button"
                                                    class="btn btn-secondary btn-sm"
                                                    on:click=move |_| {
                                                        let b3 = b.clone();
                                                        let t3 = t.clone();
                                                        let path = format!("/{cid}/test");
                                                        spawn_local(async move {
                                                            match external_connection_action(&b3, &t3, &path).await {
                                                                Ok(res) => ctx.toast_ok(format!("Connection test: {res}")),
                                                                Err(e) => ctx.toast_err(&e),
                                                            }
                                                        });
                                                    }
                                                >"Test"</button>
                                                <button
                                                    type="button"
                                                    class="btn btn-secondary btn-sm"
                                                    on:click=move |_| {
                                                        let b3 = b2.clone();
                                                        let t3 = t2.clone();
                                                        let path = format!("/{cid2}/cache/purge");
                                                        spawn_local(async move {
                                                            match external_connection_action(&b3, &t3, &path).await {
                                                                Ok(_) => ctx.toast_ok("Connection cache purged."),
                                                                Err(e) => ctx.toast_err(&e),
                                                            }
                                                        });
                                                    }
                                                >"Purge Cache"</button>
                                            </div>
                                        </td>
                                    </tr>
                                }
                            }).collect_view()}
                        </tbody>
                    </table>
                </div>
            </div>

            {move || editing_conn.get().map(|c| {
                let cid = c.id.clone();
                let b = b_save_conn.clone();
                let t = t_save_conn.clone();
                view! {
                    <div class="card drawer">
                        <div class="row-inline" style="justify-content: space-between; margin-bottom: 10px;">
                            <h3 style="margin: 0;">{format!("Configure: {}", c.name)}</h3>
                            <button
                                type="button"
                                class="btn btn-secondary btn-sm"
                                on:click=move |_| editing_conn.set(None)
                            >"Close"</button>
                        </div>
                        <p class="stat-label">{c.purpose}</p>
                        <div class="checkbox-row">
                            <input type="checkbox" prop:checked=move || conn_enabled.get() on:change=move |ev| conn_enabled.set(event_target_checked(&ev)) />
                            <span>"Enabled"</span>
                        </div>
                        <div class="grid-cards">
                            <div>
                                <label>"Mode"</label>
                                <select prop:value=move || conn_mode.get() on:change=move |ev| conn_mode.set(event_target_value(&ev))>
                                    <option value="default">"default"</option>
                                    <option value="custom">"custom"</option>
                                    <option value="disabled">"disabled"</option>
                                </select>
                            </div>
                            <div>
                                <label>"Base URL / Endpoint"</label>
                                <input type="text" prop:value=move || conn_base_url.get() on:input=move |ev| conn_base_url.set(event_target_value(&ev)) />
                            </div>
                            <div>
                                <label>"Forecast URL (Weather)"</label>
                                <input type="text" prop:value=move || conn_forecast_url.get() on:input=move |ev| conn_forecast_url.set(event_target_value(&ev)) />
                            </div>
                            <div>
                                <label>"Archive URL (Weather)"</label>
                                <input type="text" prop:value=move || conn_archive_url.get() on:input=move |ev| conn_archive_url.set(event_target_value(&ev)) />
                            </div>
                            <div>
                                <label>"Weather Precision"</label>
                                <input type="text" placeholder="coarse / exact" prop:value=move || conn_weather_prec.get() on:input=move |ev| conn_weather_prec.set(event_target_value(&ev)) />
                            </div>
                            <div>
                                <label>"Private Network Allowlist (comma-separated CIDRs)"</label>
                                <input type="text" prop:value=move || conn_allowlist.get() on:input=move |ev| conn_allowlist.set(event_target_value(&ev)) />
                            </div>
                        </div>
                        <button
                            type="button"
                            class="btn"
                            on:click=move |_| {
                                let opt = |v: String| {
                                    let tr = v.trim().to_owned();
                                    (!tr.is_empty()).then_some(tr)
                                };
                                let allowlist: Vec<String> = conn_allowlist
                                    .get_untracked()
                                    .split(',')
                                    .map(|s| s.trim().to_owned())
                                    .filter(|s| !s.is_empty())
                                    .collect();
                                let req = UpdateExternalConnectionRequest {
                                    enabled: conn_enabled.get_untracked(),
                                    mode: conn_mode.get_untracked(),
                                    weather_precision: opt(conn_weather_prec.get_untracked()),
                                    forecast_url: opt(conn_forecast_url.get_untracked()),
                                    archive_url: opt(conn_archive_url.get_untracked()),
                                    base_url: opt(conn_base_url.get_untracked()),
                                    private_network_allowlist: (!allowlist.is_empty()).then_some(allowlist),
                                };
                                let b2 = b.clone();
                                let t2 = t.clone();
                                let id2 = cid.clone();
                                spawn_local(async move {
                                    match update_external_connection(&b2, &t2, &id2, &req).await {
                                        Ok(list) => {
                                            conns.set(list);
                                            editing_conn.set(None);
                                            ctx.toast_ok("External connection updated.");
                                        }
                                        Err(e) => ctx.toast_err(&e),
                                    }
                                });
                            }
                        >"Save Connection"</button>
                    </div>
                }
            })}

            <div class="card">
                <h3 style="margin-top: 0;">"Site Maintenance Jobs"</h3>
                <div class="table-wrap">
                    <table>
                        <thead><tr><th>"Job"</th><th>"Status"</th><th>"Detail"</th><th>"Action"</th></tr></thead>
                        <tbody>
                            {move || jobs.get().into_iter().map(|j| {
                                let kind = j.kind.clone();
                                let b = base.clone();
                                let t = token.clone();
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
                                                    let k2 = kind.clone();
                                                    spawn_local(async move {
                                                        match run_maintenance_job(&b2, &t2, &k2).await {
                                                            Ok(()) => {
                                                                ctx.toast_ok(format!("Started job {k2}."));
                                                                if let Ok(list) = fetch_maintenance_jobs(&b2, &t2).await {
                                                                    jobs.set(list);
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
        </div>
    }
}
