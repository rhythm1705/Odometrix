use leptos::prelude::*;
use wasm_bindgen::JsCast;
use wasm_bindgen_futures::{spawn_local, JsFuture};

use crate::{
    api::users::{
        fetch_import_jobs, fetch_users, run_riviamigo_import, AdminUserItem, ImportJobItem,
    },
    components::AppCtx,
};

#[component]
pub fn ImportView(base: String, token: String) -> impl IntoView {
    let ctx = expect_context::<AppCtx>();
    let users = RwSignal::new(Vec::<AdminUserItem>::new());
    let selected_user = RwSignal::new(String::new());
    let bundle_json = RwSignal::new(String::new());
    let file_name = RwSignal::new(Option::<String>::None);
    let jobs = RwSignal::new(Vec::<ImportJobItem>::new());
    let busy = RwSignal::new(false);

    {
        let b = base.clone();
        let t = token.clone();
        spawn_local(async move {
            if let Ok(list) = fetch_users(&b, &t, "").await {
                if let Some(first) = list.first() {
                    selected_user.set(first.id.clone());
                }
                users.set(list);
            }
            if let Ok(j) = fetch_import_jobs(&b, &t).await {
                jobs.set(j);
            }
        });
    }

    let on_file_change = move |ev: leptos::ev::Event| {
        let Some(target) = ev.target() else { return };
        let Ok(input) = target.dyn_into::<web_sys::HtmlInputElement>() else {
            return;
        };
        let Some(files) = input.files() else { return };
        let Some(file) = files.get(0) else { return };
        file_name.set(Some(file.name()));
        let promise = file.text();
        spawn_local(async move {
            match JsFuture::from(promise).await {
                Ok(js_val) => {
                    if let Some(text) = js_val.as_string() {
                        bundle_json.set(text);
                        ctx.toast_ok("Bundle JSON loaded from file.");
                    }
                }
                Err(_) => ctx.toast_err_msg("Failed to read selected file."),
            }
        });
    };

    let on_import = move |ev: leptos::ev::SubmitEvent| {
        ev.prevent_default();
        let b = base.clone();
        let t = token.clone();
        let uid = selected_user.get_untracked();
        let body = bundle_json.get_untracked();
        busy.set(true);
        spawn_local(async move {
            match run_riviamigo_import(&b, &t, &uid, &body).await {
                Ok(res) => {
                    ctx.toast_ok(format!("Import completed: {res}"));
                    if let Ok(j) = fetch_import_jobs(&b, &t).await {
                        jobs.set(j);
                    }
                }
                Err(e) => ctx.toast_err(&e),
            }
            busy.set(false);
        });
    };

    view! {
        <div>
            <h2>"Riviamigo Import"</h2>
            <form class="card" on:submit=on_import>
                <h3 style="margin-top: 0;">"Scoped Riviamigo User Importer"</h3>
                <p class="stat-label">"Generate a bundle on your Pi with scripts/export-riviamigo-user-bundle.sh and upload or paste it below."</p>
                <label>"Target User"</label>
                <select on:change=move |ev| selected_user.set(event_target_value(&ev))>
                    {move || users.get().into_iter().map(|u| view! {
                        <option value=u.id.clone() selected=move || selected_user.get() == u.id>{u.email}</option>
                    }).collect_view()}
                </select>
                <label>"Upload Bundle JSON File"</label>
                <input
                    type="file"
                    accept=".json,application/json"
                    on:change=on_file_change
                />
                {move || file_name.get().map(|f| view! { <div class="stat-label" style="margin-top: 4px;">{format!("Loaded file: {f}")}</div> })}
                <label>"Riviamigo User Bundle JSON"</label>
                <textarea
                    placeholder="{\"vehicles\": [...], \"trips\": [...], ...}"
                    prop:value=move || bundle_json.get()
                    on:input=move |ev| bundle_json.set(event_target_value(&ev))
                ></textarea>
                <button class="btn" type="submit" disabled=move || busy.get()>
                    {move || if busy.get() { "Importing..." } else { "Import Into Selected User" }}
                </button>
            </form>

            <div class="card table-wrap">
                <h3 style="margin-top: 0;">"Recent Import Jobs"</h3>
                <table>
                    <thead>
                        <tr><th>"User"</th><th>"Status"</th><th>"Summary"</th><th>"Created"</th></tr>
                    </thead>
                    <tbody>
                        {move || jobs.get().into_iter().map(|j| view! {
                            <tr>
                                <td>{j.target_email}</td>
                                <td><span class="badge ok">{j.status}</span></td>
                                <td>{j.summary.to_string()}</td>
                                <td>{j.created_at}</td>
                            </tr>
                        }).collect_view()}
                    </tbody>
                </table>
            </div>
        </div>
    }
}
