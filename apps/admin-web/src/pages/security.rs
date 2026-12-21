use leptos::prelude::*;
use wasm_bindgen_futures::spawn_local;

use crate::{
    api::{
        fleet::{fetch_admin_vehicles, AdminVehicleItem},
        security::{
            create_api_key, fetch_admin_api_catalog, fetch_api_keys, fetch_audit_events,
            fetch_security_status, revoke_api_key, rotate_api_key, ApiKeyRecord,
            AuditEventsResponse, CreateApiKeyRequest, SecurityStatusResponse,
        },
    },
    components::{AppCtx, ConfirmModal, CopyButton},
    pages::backups::trigger_browser_download,
};

#[component]
pub fn SecurityView(base: String, token: String) -> impl IntoView {
    let ctx = expect_context::<AppCtx>();
    let sec_status = RwSignal::new(Option::<SecurityStatusResponse>::None);

    // Audit log state
    let event_filter = RwSignal::new(String::new());
    let target_filter = RwSignal::new(String::new());
    let offset = RwSignal::new(0_i64);
    let limit: i64 = 25;
    let audit_data = RwSignal::new(Option::<AuditEventsResponse>::None);

    // API keys state
    let api_keys = RwSignal::new(Vec::<ApiKeyRecord>::new());
    let vehicles = RwSignal::new(Vec::<AdminVehicleItem>::new());
    let new_key_vehicle = RwSignal::new(String::new());
    let new_key_name = RwSignal::new(String::new());
    let new_key_days = RwSignal::new("90".to_owned());
    let created_secret = RwSignal::new(Option::<String>::None);

    // Confirm revoke key
    let revoke_open = RwSignal::new(false);
    let revoke_id = RwSignal::new(String::new());
    let revoke_msg = RwSignal::new(String::new());

    // API catalog
    let catalog = RwSignal::new(Option::<serde_json::Value>::None);
    let catalog_filter = RwSignal::new(String::new());

    let load_audit = {
        let base = base.clone();
        let token = token.clone();
        move || {
            let b = base.clone();
            let t = token.clone();
            let ev = event_filter.get_untracked();
            let tg = target_filter.get_untracked();
            let off = offset.get_untracked();
            spawn_local(async move {
                match fetch_audit_events(&b, &t, &ev, &tg, limit, off).await {
                    Ok(res) => audit_data.set(Some(res)),
                    Err(e) => ctx.toast_err(&e),
                }
            });
        }
    };

    let load_keys = {
        let base = base.clone();
        let token = token.clone();
        move || {
            let b = base.clone();
            let t = token.clone();
            spawn_local(async move {
                match fetch_api_keys(&b, &t).await {
                    Ok(list) => api_keys.set(list),
                    Err(e) => ctx.toast_err(&e),
                }
            });
        }
    };

    {
        let b = base.clone();
        let t = token.clone();
        let la = load_audit.clone();
        let lk = load_keys.clone();
        spawn_local(async move {
            if let Ok(s) = fetch_security_status(&b, &t).await {
                sec_status.set(Some(s));
            }
            if let Ok(v) = fetch_admin_vehicles(&b, &t).await {
                if let Some(first) = v.first() {
                    new_key_vehicle.set(first.id.clone());
                }
                vehicles.set(v);
            }
            if let Ok(cat) = fetch_admin_api_catalog(&b, &t).await {
                catalog.set(Some(cat));
            }
            la();
            lk();
        });
    }

    let on_confirm_revoke = {
        let base = base.clone();
        let token = token.clone();
        let lk = load_keys.clone();
        Callback::new(move |_| {
            let b = base.clone();
            let t = token.clone();
            let id = revoke_id.get_untracked();
            let lk = lk.clone();
            spawn_local(async move {
                match revoke_api_key(&b, &t, &id).await {
                    Ok(()) => {
                        ctx.toast_ok("API key revoked.");
                        lk();
                    }
                    Err(e) => ctx.toast_err(&e),
                }
            });
        })
    };

    let b_create = base.clone();
    let t_create = token.clone();
    let lk_create = load_keys.clone();

    let b_rot = base.clone();
    let t_rot = token.clone();
    let lk_rot = load_keys.clone();

    view! {
        <div>
            <h2>"Security, Audit Log & API Keys"</h2>

            <ConfirmModal
                open=revoke_open
                title=Signal::derive(|| "Revoke API Key".to_owned())
                message=revoke_msg
                confirm_label="Revoke Key"
                on_confirm=on_confirm_revoke
            />

            {move || sec_status.get().map(|s| view! {
                <div class="card">
                    <h3 style="margin-top: 0;">"Cryptographic & Audit Posture"</h3>
                    <div class="row-inline">
                        <span class="badge">{format!("Key Source: {}", s.cryptographic_key_source)}</span>
                        <span class=if s.database_key_shared_fate { "badge warn" } else { "badge ok" }>
                            {if s.database_key_shared_fate {
                                "Shared-Fate DB Key (consider env/KMS key)"
                            } else {
                                "External Key Isolation"
                            }}
                        </span>
                        <span class="badge">{format!("Audit Retention: {} days", s.security_event_retention_days)}</span>
                        <span class="badge">{if s.setup_proof_available { "Setup Proof: Available" } else { "Setup Proof: Not Set" }}</span>
                    </div>
                </div>
            })}

            <div class="card">
                <div class="row-inline" style="justify-content: space-between; margin-bottom: 10px;">
                    <h3 style="margin: 0;">"Security Audit Log Explorer"</h3>
                    <div class="row-inline">
                        <button
                            type="button"
                            class="btn btn-secondary btn-sm"
                            on:click=move |_| {
                                if let Some(d) = audit_data.get_untracked() {
                                    let mut csv = String::from("event,target,outcome,created_at\n");
                                    for ev in &d.events {
                                        let tgt = ev.target.as_deref().unwrap_or("").replace('"', "\"\"");
                                        csv.push_str(&format!("\"{}\",\"{}\",\"{}\",\"{}\"\n", ev.event, tgt, ev.outcome, ev.created_at));
                                    }
                                    trigger_browser_download("odometrix-audit-events.csv", csv.as_bytes());
                                }
                            }
                        >"Export CSV"</button>
                    </div>
                </div>
                <div class="filter-bar" style="margin-bottom: 12px;">
                    <input
                        type="text"
                        placeholder="Filter event type..."
                        style="max-width: 220px;"
                        prop:value=move || event_filter.get()
                        on:input=move |ev| event_filter.set(event_target_value(&ev))
                    />
                    <input
                        type="text"
                        placeholder="Filter target/detail..."
                        style="max-width: 240px;"
                        prop:value=move || target_filter.get()
                        on:input=move |ev| target_filter.set(event_target_value(&ev))
                    />
                    <button
                        type="button"
                        class="btn"
                        style="margin-top: 0;"
                        on:click={
                            let la = load_audit.clone();
                            move |_| {
                                offset.set(0);
                                la();
                            }
                        }
                    >"Apply Filters"</button>
                </div>

                {move || audit_data.get().map(|d| {
                    let la_prev = load_audit.clone();
                    let la_next = load_audit.clone();
                    let total = d.total;
                    let cur_off = d.offset;
                    let count = d.events.len() as i64;
                    view! {
                        <div>
                            <div class="table-wrap">
                                <table>
                                    <thead>
                                        <tr><th>"Event"</th><th>"Target / Detail"</th><th>"Outcome"</th><th>"Time"</th></tr>
                                    </thead>
                                    <tbody>
                                        {d.events.into_iter().map(|ev| view! {
                                            <tr>
                                                <td><code>{ev.event}</code></td>
                                                <td>{ev.target.unwrap_or_else(|| "-".into())}</td>
                                                <td><span class="badge ok">{ev.outcome}</span></td>
                                                <td>{ev.created_at}</td>
                                            </tr>
                                        }).collect_view()}
                                    </tbody>
                                </table>
                            </div>
                            <div class="row-inline" style="justify-content: space-between; margin-top: 10px;">
                                <span class="stat-label">{format!("Showing {} - {} of {}", cur_off + 1.min(count), cur_off + count, total)}</span>
                                <div class="row-inline">
                                    <button
                                        type="button"
                                        class="btn btn-secondary btn-sm"
                                        disabled=move || cur_off <= 0
                                        on:click=move |_| {
                                            offset.set((cur_off - limit).max(0));
                                            la_prev();
                                        }
                                    >"Previous"</button>
                                    <button
                                        type="button"
                                        class="btn btn-secondary btn-sm"
                                        disabled=move || cur_off + count >= total
                                        on:click=move |_| {
                                            offset.set(cur_off + limit);
                                            la_next();
                                        }
                                    >"Next"</button>
                                </div>
                            </div>
                        </div>
                    }
                })}
            </div>

            <div class="card">
                <h3 style="margin-top: 0;">"Vehicle API Keys"</h3>
                <div class="grid-cards" style="margin-bottom: 12px;">
                    <div>
                        <label>"Vehicle"</label>
                        <select
                            prop:value=move || new_key_vehicle.get()
                            on:change=move |ev| new_key_vehicle.set(event_target_value(&ev))
                        >
                            {move || vehicles.get().into_iter().map(|v| view! {
                                <option value=v.id.clone()>{format!("{} ({})", v.display_name, v.model)}</option>
                            }).collect_view()}
                        </select>
                    </div>
                    <div>
                        <label>"Key Name"</label>
                        <input
                            type="text"
                            placeholder="Home Assistant"
                            prop:value=move || new_key_name.get()
                            on:input=move |ev| new_key_name.set(event_target_value(&ev))
                        />
                    </div>
                    <div>
                        <label>"Expires In (Days)"</label>
                        <input
                            type="number"
                            prop:value=move || new_key_days.get()
                            on:input=move |ev| new_key_days.set(event_target_value(&ev))
                        />
                    </div>
                </div>
                <button
                    type="button"
                    class="btn"
                    style="margin-top: 0; margin-bottom: 12px;"
                    on:click=move |_| {
                        let b = b_create.clone();
                        let t = t_create.clone();
                        let lk = lk_create.clone();
                        let req = CreateApiKeyRequest {
                            vehicle_id: new_key_vehicle.get_untracked(),
                            name: new_key_name.get_untracked(),
                            expires_in_days: new_key_days.get_untracked().parse().ok(),
                        };
                        spawn_local(async move {
                            match create_api_key(&b, &t, &req).await {
                                Ok(res) => {
                                    created_secret.set(Some(res.key));
                                    new_key_name.set(String::new());
                                    ctx.toast_ok("API key created.");
                                    lk();
                                }
                                Err(e) => ctx.toast_err(&e),
                            }
                        });
                    }
                >"Create Read-Only Key"</button>

                {move || created_secret.get().map(|sec| view! {
                    <div class="alert ok row-inline" style="justify-content: space-between;">
                        <span><strong>"New Key (copy now): "</strong><code>{sec.clone()}</code></span>
                        <CopyButton text=Signal::derive(move || sec.clone()) label="Copy Key" />
                    </div>
                })}

                <div class="table-wrap">
                    <table>
                        <thead><tr><th>"Name"</th><th>"Access"</th><th>"State"</th><th>"Last Used"</th><th>"Actions"</th></tr></thead>
                        <tbody>
                            {move || api_keys.get().into_iter().map(|k| {
                                let kid_rot = k.id.clone();
                                let kid_rev = k.id.clone();
                                let kname = k.name.clone();
                                let b = b_rot.clone();
                                let t = t_rot.clone();
                                let lk = lk_rot.clone();
                                view! {
                                    <tr>
                                        <td>{k.name}</td>
                                        <td><span class="badge">{k.access_level}</span></td>
                                        <td><span class="badge">{k.expiry_state}</span></td>
                                        <td>{k.last_used_at.unwrap_or_else(|| "Never".into())}</td>
                                        <td>
                                            <div class="row-inline">
                                                <button
                                                    type="button"
                                                    class="btn btn-secondary btn-sm"
                                                    on:click=move |_| {
                                                        let b2 = b.clone();
                                                        let t2 = t.clone();
                                                        let id2 = kid_rot.clone();
                                                        let lk2 = lk.clone();
                                                        spawn_local(async move {
                                                            match rotate_api_key(&b2, &t2, &id2).await {
                                                                Ok(res) => {
                                                                    created_secret.set(Some(res.key));
                                                                    ctx.toast_ok("API key rotated.");
                                                                    lk2();
                                                                }
                                                                Err(e) => ctx.toast_err(&e),
                                                            }
                                                        });
                                                    }
                                                >"Rotate"</button>
                                                <button
                                                    type="button"
                                                    class="btn btn-danger btn-sm"
                                                    on:click=move |_| {
                                                        revoke_id.set(kid_rev.clone());
                                                        revoke_msg.set(format!("Revoke API key '{kname}'?"));
                                                        revoke_open.set(true);
                                                    }
                                                >"Revoke"</button>
                                            </div>
                                        </td>
                                    </tr>
                                }
                            }).collect_view()}
                        </tbody>
                    </table>
                </div>
            </div>

            {move || catalog.get().and_then(|c| c["endpoints"].as_array().cloned()).map(|eps| view! {
                <div class="card">
                    <div class="row-inline" style="justify-content: space-between; margin-bottom: 10px;">
                        <h3 style="margin: 0;">"Admin API Catalog"</h3>
                        <input
                            type="text"
                            placeholder="Filter endpoints..."
                            style="max-width: 240px;"
                            prop:value=move || catalog_filter.get()
                            on:input=move |ev| catalog_filter.set(event_target_value(&ev))
                        />
                    </div>
                    <div class="table-wrap">
                        <table>
                            <thead><tr><th>"Method"</th><th>"Path"</th><th>"Summary"</th></tr></thead>
                            <tbody>
                                {move || {
                                    let q = catalog_filter.get().to_lowercase();
                                    eps.iter().filter(|ep| {
                                        if q.is_empty() { return true; }
                                        ep["path"].as_str().unwrap_or("").to_lowercase().contains(&q)
                                            || ep["summary"].as_str().unwrap_or("").to_lowercase().contains(&q)
                                    }).map(|ep| view! {
                                        <tr>
                                            <td><span class="badge">{ep["method"].as_str().unwrap_or("GET").to_owned()}</span></td>
                                            <td><code>{ep["path"].as_str().unwrap_or("-").to_owned()}</code></td>
                                            <td>{ep["summary"].as_str().unwrap_or("-").to_owned()}</td>
                                        </tr>
                                    }).collect_view()
                                }}
                            </tbody>
                        </table>
                    </div>
                </div>
            })}
        </div>
    }
}
