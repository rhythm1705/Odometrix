use leptos::prelude::*;
use wasm_bindgen::JsCast;
use wasm_bindgen_futures::spawn_local;

use crate::{
    api::backups::{
        delete_uploaded_artifact, download_artifact_bytes, fetch_backups_overview,
        preflight_restore, run_backup_now, save_backup_settings, start_restore, test_s3_connection,
        BackupOverviewResponse, UpdateBackupSettingsRequest,
    },
    components::{AppCtx, ConfirmModal},
};

#[component]
pub fn BackupsView(base: String, token: String) -> impl IntoView {
    let ctx = expect_context::<AppCtx>();
    let overview = RwSignal::new(Option::<BackupOverviewResponse>::None);

    // Settings form state
    let enabled = RwSignal::new(false);
    let frequency = RwSignal::new("daily".to_owned());
    let run_at = RwSignal::new("02:00".to_owned());
    let timezone = RwSignal::new("UTC".to_owned());
    let retention_count = RwSignal::new("7".to_owned());
    let local_enabled = RwSignal::new(true);
    let s3_enabled = RwSignal::new(false);
    let endpoint = RwSignal::new(String::new());
    let region = RwSignal::new(String::new());
    let bucket = RwSignal::new(String::new());
    let prefix = RwSignal::new(String::new());
    let access_key = RwSignal::new(String::new());
    let secret_key = RwSignal::new(String::new());
    let has_secret_key = RwSignal::new(false);

    // Restore preflight modal state
    let preflight_artifact_id = RwSignal::new(Option::<String>::None);
    let preflight_data = RwSignal::new(Option::<serde_json::Value>::None);
    let confirm_phrase = RwSignal::new(String::new());

    // Delete artifact confirm
    let del_confirm_open = RwSignal::new(false);
    let del_artifact_id = RwSignal::new(String::new());
    let del_title = RwSignal::new("Delete Uploaded Artifact".to_owned());
    let del_msg = RwSignal::new(String::new());

    let reload = {
        let base = base.clone();
        let token = token.clone();
        move || {
            let b = base.clone();
            let t = token.clone();
            spawn_local(async move {
                match fetch_backups_overview(&b, &t).await {
                    Ok(ov) => {
                        enabled.set(ov.settings.enabled);
                        frequency.set(ov.settings.frequency.clone());
                        run_at.set(ov.settings.run_at.clone());
                        timezone.set(ov.settings.timezone.clone());
                        retention_count.set(ov.settings.retention_count.to_string());
                        local_enabled.set(ov.settings.local_enabled);
                        s3_enabled.set(ov.settings.s3_enabled);
                        endpoint.set(ov.settings.endpoint.clone());
                        region.set(ov.settings.region.clone().unwrap_or_default());
                        bucket.set(ov.settings.bucket.clone());
                        prefix.set(ov.settings.prefix.clone());
                        access_key.set(ov.settings.access_key.clone().unwrap_or_default());
                        has_secret_key.set(ov.settings.has_secret_key);
                        overview.set(Some(ov));
                    }
                    Err(e) => ctx.toast_err(&e),
                }
            });
        }
    };
    reload();

    let on_save_settings = {
        let base = base.clone();
        let token = token.clone();
        let reload = reload.clone();
        move |ev: leptos::ev::SubmitEvent| {
            ev.prevent_default();
            let b = base.clone();
            let t = token.clone();
            let r = reload.clone();
            let opt = |s: String| {
                let tr = s.trim().to_owned();
                (!tr.is_empty()).then_some(tr)
            };
            let req = UpdateBackupSettingsRequest {
                enabled: enabled.get_untracked(),
                frequency: frequency.get_untracked(),
                run_at: run_at.get_untracked(),
                timezone: timezone.get_untracked(),
                day_of_week: None,
                day_of_month: None,
                retention_count: retention_count.get_untracked().parse().unwrap_or(7),
                local_enabled: local_enabled.get_untracked(),
                s3_enabled: s3_enabled.get_untracked(),
                target_type: "s3".to_owned(),
                endpoint: endpoint.get_untracked(),
                region: opt(region.get_untracked()),
                bucket: bucket.get_untracked(),
                prefix: prefix.get_untracked(),
                access_key: opt(access_key.get_untracked()),
                secret_key: opt(secret_key.get_untracked()),
                clear_secret_key: None,
            };
            spawn_local(async move {
                match save_backup_settings(&b, &t, &req).await {
                    Ok(_) => {
                        secret_key.set(String::new());
                        ctx.toast_ok("Backup settings saved.");
                        r();
                    }
                    Err(e) => ctx.toast_err(&e),
                }
            });
        }
    };

    let on_confirm_delete = {
        let base = base.clone();
        let token = token.clone();
        let reload = reload.clone();
        Callback::new(move |_| {
            let b = base.clone();
            let t = token.clone();
            let r = reload.clone();
            let aid = del_artifact_id.get_untracked();
            spawn_local(async move {
                match delete_uploaded_artifact(&b, &t, &aid).await {
                    Ok(()) => {
                        ctx.toast_ok("Uploaded artifact deleted.");
                        r();
                    }
                    Err(e) => ctx.toast_err(&e),
                }
            });
        })
    };

    let b_run = base.clone();
    let t_run = token.clone();
    let r_run = reload.clone();
    let b_s3 = base.clone();
    let t_s3 = token.clone();
    let b_art = base.clone();
    let t_art = token.clone();
    let b_res = base.clone();
    let t_res = token.clone();
    let r_res = reload.clone();

    view! {
        <div>
            <div class="row-inline" style="justify-content: space-between; margin-bottom: 16px;">
                <h2 style="margin: 0;">"Backups & Disaster Recovery"</h2>
                <div class="row-inline">
                    <button
                        type="button"
                        class="btn btn-secondary"
                        style="margin-top: 0;"
                        on:click={
                            let reload = reload.clone();
                            move |_| reload()
                        }
                    >"Refresh"</button>
                    <button
                        type="button"
                        class="btn"
                        style="margin-top: 0;"
                        on:click=move |_| {
                            let b = b_run.clone();
                            let t = t_run.clone();
                            let r = r_run.clone();
                            spawn_local(async move {
                                match run_backup_now(&b, &t).await {
                                    Ok(()) => {
                                        ctx.toast_ok("Manual backup started.");
                                        r();
                                    }
                                    Err(e) => ctx.toast_err(&e),
                                }
                            });
                        }
                    >"Run Backup Now"</button>
                </div>
            </div>

            <ConfirmModal
                open=del_confirm_open
                title=del_title
                message=del_msg
                confirm_label="Delete Artifact"
                on_confirm=on_confirm_delete
            />

            {move || overview.get().map(|ov| view! {
                <div>
                    <div class="card">
                        <h3 style="margin-top: 0;">"Runtime Readiness"</h3>
                        <div class="row-inline">
                            <span class=if ov.runtime_readiness.pg_dump_available { "badge ok" } else { "badge err" }>
                                {if ov.runtime_readiness.pg_dump_available { "pg_dump: Available" } else { "pg_dump: Missing" }}
                            </span>
                            <span class=if ov.runtime_readiness.restore_automation_available { "badge ok" } else { "badge warn" }>
                                {if ov.runtime_readiness.restore_automation_available { "Restore Agent: Ready" } else { "Restore Agent: Unavailable" }}
                            </span>
                            {ov.next_run_at.map(|n| view! { <span class="badge">{format!("Next Scheduled: {n}")}</span> })}
                        </div>
                        {ov.s3_catalog_error.map(|e| view! { <div class="alert err" style="margin-top: 10px; margin-bottom: 0;">{format!("S3 Catalog Error: {e}")}</div> })}
                    </div>

                    <div class="card">
                        <h3 style="margin-top: 0;">"Backup Artifacts"</h3>
                        <div class="table-wrap">
                            <table>
                                <thead>
                                    <tr><th>"File"</th><th>"Storage"</th><th>"Size"</th><th>"Created"</th><th>"Actions"</th></tr>
                                </thead>
                                <tbody>
                                    {ov.artifacts.into_iter().map(|a| {
                                        let aid_dl = a.id.clone();
                                        let fname_dl = a.file_name.clone();
                                        let aid_pf = a.id.clone();
                                        let aid_del = a.id.clone();
                                        let fname_del = a.file_name.clone();
                                        let is_upload = a.storage_type == "upload";
                                        let b1 = b_art.clone();
                                        let t1 = t_art.clone();
                                        let b2 = b_art.clone();
                                        let t2 = t_art.clone();
                                        view! {
                                            <tr>
                                                <td><code>{a.file_name}</code></td>
                                                <td><span class="badge">{a.storage_type}</span></td>
                                                <td>{format!("{:.2} MB", (a.size_bytes as f64) / (1024.0 * 1024.0))}</td>
                                                <td>{a.created_at}</td>
                                                <td>
                                                    <div class="row-inline">
                                                        <button
                                                            type="button"
                                                            class="btn btn-secondary btn-sm"
                                                            on:click=move |_| {
                                                                let b = b1.clone();
                                                                let t = t1.clone();
                                                                let id = aid_dl.clone();
                                                                let name = fname_dl.clone();
                                                                spawn_local(async move {
                                                                    match download_artifact_bytes(&b, &t, &id).await {
                                                                        Ok(bytes) => trigger_browser_download(&name, &bytes),
                                                                        Err(e) => ctx.toast_err(&e),
                                                                    }
                                                                });
                                                            }
                                                        >"Download"</button>
                                                        <button
                                                            type="button"
                                                            class="btn btn-secondary btn-sm"
                                                            on:click=move |_| {
                                                                let b = b2.clone();
                                                                let t = t2.clone();
                                                                let id = aid_pf.clone();
                                                                spawn_local(async move {
                                                                    match preflight_restore(&b, &t, &id).await {
                                                                        Ok(res) => {
                                                                            preflight_artifact_id.set(Some(id));
                                                                            preflight_data.set(Some(res));
                                                                            confirm_phrase.set(String::new());
                                                                        }
                                                                        Err(e) => ctx.toast_err(&e),
                                                                    }
                                                                });
                                                            }
                                                        >"Preflight Restore"</button>
                                                        {is_upload.then(|| view! {
                                                            <button
                                                                type="button"
                                                                class="btn btn-danger btn-sm"
                                                                on:click=move |_| {
                                                                    del_artifact_id.set(aid_del.clone());
                                                                    del_msg.set(format!("Delete uploaded artifact '{fname_del}'?"));
                                                                    del_confirm_open.set(true);
                                                                }
                                                            >"Delete"</button>
                                                        })}
                                                    </div>
                                                </td>
                                            </tr>
                                        }
                                    }).collect_view()}
                                </tbody>
                            </table>
                        </div>
                    </div>

                    <div class="card">
                        <h3 style="margin-top: 0;">"Recent Backup Runs"</h3>
                        <div class="table-wrap">
                            <table>
                                <thead><tr><th>"Trigger"</th><th>"Status"</th><th>"Phase"</th><th>"Progress"</th><th>"Started"</th></tr></thead>
                                <tbody>
                                    {ov.recent_runs.into_iter().map(|run| view! {
                                        <tr>
                                            <td>{run.trigger}</td>
                                            <td><span class="badge">{run.status}</span></td>
                                            <td>{run.phase}</td>
                                            <td>{format!("{}%", run.progress_percent)}</td>
                                            <td>{run.started_at.unwrap_or(run.created_at)}</td>
                                        </tr>
                                    }).collect_view()}
                                </tbody>
                            </table>
                        </div>
                    </div>
                </div>
            })}

            {move || preflight_data.get().map(|pf| {
                let plan_id = pf["plan"]["plan_id"].as_str().unwrap_or("").to_owned();
                let checksum = pf["plan"]["package_checksum_sha256"].as_str().unwrap_or("").to_owned();
                let aid = preflight_artifact_id.get_untracked().unwrap_or_default();
                let b = b_res.clone();
                let t = t_res.clone();
                let r = r_res.clone();
                view! {
                    <div class="card drawer">
                        <div class="row-inline" style="justify-content: space-between;">
                            <h3 style="margin: 0;">"Restore Preflight Plan"</h3>
                            <button
                                type="button"
                                class="btn btn-secondary btn-sm"
                                on:click=move |_| {
                                    preflight_data.set(None);
                                    preflight_artifact_id.set(None);
                                }
                            >"Cancel"</button>
                        </div>
                        <pre class="doc-pre">{serde_json::to_string_pretty(&pf).unwrap_or_default()}</pre>
                        <label>"Confirmation Phrase (type RESTORE to execute)"</label>
                        <input
                            type="text"
                            placeholder="RESTORE"
                            prop:value=move || confirm_phrase.get()
                            on:input=move |ev| confirm_phrase.set(event_target_value(&ev))
                        />
                        <button
                            type="button"
                            class="btn btn-danger"
                            on:click=move |_| {
                                let phrase = confirm_phrase.get_untracked();
                                if phrase.trim().is_empty() {
                                    ctx.toast_err_msg("Enter the confirmation phrase first.");
                                    return;
                                }
                                let b2 = b.clone();
                                let t2 = t.clone();
                                let aid2 = aid.clone();
                                let pid2 = plan_id.clone();
                                let chk2 = checksum.clone();
                                let r2 = r.clone();
                                spawn_local(async move {
                                    match start_restore(&b2, &t2, &aid2, &phrase, &pid2, &chk2).await {
                                        Ok(_) => {
                                            ctx.toast_ok("Restore job started.");
                                            preflight_data.set(None);
                                            preflight_artifact_id.set(None);
                                            r2();
                                        }
                                        Err(e) => ctx.toast_err(&e),
                                    }
                                });
                            }
                        >"Execute Restore"</button>
                    </div>
                }
            })}

            <form class="card" on:submit=on_save_settings>
                <h3 style="margin-top: 0;">"Schedule & S3 Target Configuration"</h3>
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || enabled.get() on:change=move |ev| enabled.set(event_target_checked(&ev)) />
                    <span>"Enable scheduled backups"</span>
                </div>
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || local_enabled.get() on:change=move |ev| local_enabled.set(event_target_checked(&ev)) />
                    <span>"Retain local backup artifacts"</span>
                </div>
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || s3_enabled.get() on:change=move |ev| s3_enabled.set(event_target_checked(&ev)) />
                    <span>"Upload backups to S3-compatible storage"</span>
                </div>
                <div class="grid-cards" style="margin-top: 10px;">
                    <div>
                        <label>"Frequency"</label>
                        <select prop:value=move || frequency.get() on:change=move |ev| frequency.set(event_target_value(&ev))>
                            <option value="daily">"daily"</option>
                            <option value="weekly">"weekly"</option>
                            <option value="monthly">"monthly"</option>
                        </select>
                    </div>
                    <div>
                        <label>"Run At (HH:MM)"</label>
                        <input type="text" prop:value=move || run_at.get() on:input=move |ev| run_at.set(event_target_value(&ev)) />
                    </div>
                    <div>
                        <label>"Timezone"</label>
                        <input type="text" prop:value=move || timezone.get() on:input=move |ev| timezone.set(event_target_value(&ev)) />
                    </div>
                    <div>
                        <label>"Retention Count"</label>
                        <input type="number" prop:value=move || retention_count.get() on:input=move |ev| retention_count.set(event_target_value(&ev)) />
                    </div>
                </div>
                <div class="grid-cards">
                    <div>
                        <label>"S3 Endpoint"</label>
                        <input type="text" prop:value=move || endpoint.get() on:input=move |ev| endpoint.set(event_target_value(&ev)) />
                    </div>
                    <div>
                        <label>"S3 Region"</label>
                        <input type="text" prop:value=move || region.get() on:input=move |ev| region.set(event_target_value(&ev)) />
                    </div>
                    <div>
                        <label>"Bucket"</label>
                        <input type="text" prop:value=move || bucket.get() on:input=move |ev| bucket.set(event_target_value(&ev)) />
                    </div>
                    <div>
                        <label>"Prefix"</label>
                        <input type="text" prop:value=move || prefix.get() on:input=move |ev| prefix.set(event_target_value(&ev)) />
                    </div>
                    <div>
                        <label>"Access Key"</label>
                        <input type="text" prop:value=move || access_key.get() on:input=move |ev| access_key.set(event_target_value(&ev)) />
                    </div>
                    <div>
                        <label>{move || if has_secret_key.get() { "Secret Key (configured — leave blank to keep)" } else { "Secret Key" }}</label>
                        <input type="password" prop:value=move || secret_key.get() on:input=move |ev| secret_key.set(event_target_value(&ev)) />
                    </div>
                </div>
                <div class="row-inline">
                    <button class="btn" type="submit">"Save Backup Settings"</button>
                    <button
                        type="button"
                        class="btn btn-secondary"
                        on:click=move |_| {
                            let b = b_s3.clone();
                            let t = t_s3.clone();
                            spawn_local(async move {
                                match test_s3_connection(&b, &t).await {
                                    Ok(_) => ctx.toast_ok("S3 connection test succeeded."),
                                    Err(e) => ctx.toast_err(&e),
                                }
                            });
                        }
                    >"Test S3 Connection"</button>
                </div>
            </form>
        </div>
    }
}

pub fn trigger_browser_download(filename: &str, bytes: &[u8]) {
    let uint8 = js_sys::Uint8Array::from(bytes);
    let array = js_sys::Array::new();
    array.push(&uint8.buffer());
    if let Ok(blob) = web_sys::Blob::new_with_u8_array_sequence(&array) {
        if let Ok(url) = web_sys::Url::create_object_url_with_blob(&blob) {
            if let Some(doc) = web_sys::window().and_then(|w| w.document()) {
                if let Ok(el) = doc.create_element("a") {
                    if let Ok(anchor) = el.dyn_into::<web_sys::HtmlAnchorElement>() {
                        anchor.set_href(&url);
                        anchor.set_download(filename);
                        anchor.click();
                    }
                }
            }
            let _ = web_sys::Url::revoke_object_url(&url);
        }
    }
}
