mod api;

use leptos::prelude::*;
use wasm_bindgen_futures::spawn_local;

#[derive(Clone, Copy, PartialEq, Eq)]
enum AdminTab {
    Overview,
    Users,
    Auth,
    Import,
    Docs,
}

fn is_admin_role(role: &str) -> bool {
    matches!(role, "super_user" | "admin")
}

fn main() {
    console_error_panic_hook::set_once();
    leptos::mount::mount_to_body(App);
}

#[component]
fn App() -> impl IntoView {
    let (api_base, set_api_base) = signal(api::default_api_base());
    let (token, set_token) = signal(api::load_saved_token());
    let (me, set_me) = signal::<Option<api::MeResponse>>(None);
    let (auth_error, set_auth_error) = signal::<Option<String>>(None);
    let (tab, set_tab) = signal(AdminTab::Overview);

    Effect::new(move |_| {
        if let Some(tok) = token.get() {
            let base = api_base.get_untracked();
            spawn_local(async move {
                match api::fetch_me(&base, &tok).await {
                    Ok(user) if is_admin_role(&user.role) => {
                        set_me.set(Some(user));
                        set_auth_error.set(None);
                    }
                    Ok(user) => {
                        api::save_token(None);
                        set_token.set(None);
                        set_me.set(None);
                        set_auth_error.set(Some(format!(
                            "Access denied: role '{}' is not an admin.",
                            user.role
                        )));
                    }
                    Err(err) => {
                        api::save_token(None);
                        set_token.set(None);
                        set_me.set(None);
                        set_auth_error.set(Some(err));
                    }
                }
            });
        }
    });

    let logout = move |_| {
        api::save_token(None);
        set_token.set(None);
        set_me.set(None);
    };

    view! {
        {move || match me.get() {
            None => view! {
                <LoginView
                    api_base=api_base
                    set_api_base=set_api_base
                    set_token=set_token
                    auth_error=auth_error
                    set_auth_error=set_auth_error
                />
            }.into_any(),
            Some(user) => {
                let tok = token.get().unwrap_or_default();
                let base = api_base.get();
                view! {
                    <div class="shell">
                        <aside class="sidebar">
                            <div class="brand">"Odometrix Admin"</div>
                            <button
                                class=move || if tab.get() == AdminTab::Overview { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| set_tab.set(AdminTab::Overview)
                            >"Overview"</button>
                            <button
                                class=move || if tab.get() == AdminTab::Users { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| set_tab.set(AdminTab::Users)
                            >"Users"</button>
                            <button
                                class=move || if tab.get() == AdminTab::Auth { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| set_tab.set(AdminTab::Auth)
                            >"Auth & Google"</button>
                            <button
                                class=move || if tab.get() == AdminTab::Import { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| set_tab.set(AdminTab::Import)
                            >"Riviamigo Import"</button>
                            <button
                                class=move || if tab.get() == AdminTab::Docs { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| set_tab.set(AdminTab::Docs)
                            >"Docs"</button>
                            <div class="logout-desktop" style="margin-top: auto;">
                                <div class="stat-label">{user.email.clone()}</div>
                                <button class="btn btn-secondary" style="width: 100%;" on:click=logout>"Sign out"</button>
                            </div>
                        </aside>
                        <main class="main">
                            {move || match tab.get() {
                                AdminTab::Overview => view! { <OverviewView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Users => view! { <UsersView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Auth => view! { <AuthSettingsView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Import => view! { <ImportView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Docs => view! { <DocsView base=base.clone() token=tok.clone() /> }.into_any(),
                            }}
                        </main>
                    </div>
                }.into_any()
            }
        }}
    }
}

#[component]
fn LoginView(
    api_base: ReadSignal<String>,
    set_api_base: WriteSignal<String>,
    set_token: WriteSignal<Option<String>>,
    auth_error: ReadSignal<Option<String>>,
    set_auth_error: WriteSignal<Option<String>>,
) -> impl IntoView {
    let (email, set_email) = signal(String::new());
    let (password, set_password) = signal(String::new());
    let (busy, set_busy) = signal(false);

    let on_submit = move |ev: leptos::ev::SubmitEvent| {
        ev.prevent_default();
        let base = api_base.get_untracked();
        api::save_api_base(&base);
        let em = email.get_untracked();
        let pw = password.get_untracked();
        set_busy.set(true);
        set_auth_error.set(None);
        spawn_local(async move {
            match api::login(&base, &em, &pw).await {
                Ok(tok) => {
                    api::save_token(Some(&tok));
                    set_token.set(Some(tok));
                }
                Err(err) => set_auth_error.set(Some(err)),
            }
            set_busy.set(false);
        });
    };

    view! {
        <div class="login-wrap">
            <form class="login-card" on:submit=on_submit>
                <h2 style="margin-top: 0;">"Odometrix Admin Console"</h2>
                <p class="stat-label">"Administrator sign-in only (Leptos + WebAssembly)"</p>
                {move || auth_error.get().map(|e| view! { <div class="alert err">{e}</div> })}
                <label>"Backend API URL"</label>
                <input
                    type="text"
                    prop:value=move || api_base.get()
                    on:input=move |ev| set_api_base.set(event_target_value(&ev))
                />
                <label>"Admin Email"</label>
                <input
                    type="email"
                    required=true
                    prop:value=move || email.get()
                    on:input=move |ev| set_email.set(event_target_value(&ev))
                />
                <label>"Password"</label>
                <input
                    type="password"
                    required=true
                    prop:value=move || password.get()
                    on:input=move |ev| set_password.set(event_target_value(&ev))
                />
                <button class="btn" style="width: 100%;" type="submit" disabled=move || busy.get()>
                    {move || if busy.get() { "Signing in..." } else { "Sign in" }}
                </button>
            </form>
        </div>
    }
}

#[component]
fn OverviewView(base: String, token: String) -> impl IntoView {
    let (data, set_data) = signal::<Option<api::AdminOverviewResponse>>(None);
    let (err, set_err) = signal::<Option<String>>(None);

    let reload = {
        let base = base.clone();
        let token = token.clone();
        move || {
            let b = base.clone();
            let t = token.clone();
            spawn_local(async move {
                match api::fetch_overview(&b, &t).await {
                    Ok(ov) => {
                        set_data.set(Some(ov));
                        set_err.set(None);
                    }
                    Err(e) => set_err.set(Some(e)),
                }
            });
        }
    };

    reload();

    view! {
        <div>
            <h2>"System Overview"</h2>
            {move || err.get().map(|e| view! { <div class="alert err">{e}</div> })}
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
                            <div class="stat-label">"Total Vehicles"</div>
                            <div class="stat-value">{ov.total_vehicles}</div>
                        </div>
                        <div class="card">
                            <div class="stat-label">"Open Signup / Google"</div>
                            <div class="stat-value" style="font-size: 1.1rem; margin-top: 10px;">
                                {format!("{} / {}", if ov.saas_open_signup { "Open" } else { "Invite" }, if ov.google_enabled { "Google On" } else { "Google Off" })}
                            </div>
                        </div>
                    </div>

                    <div class="card">
                        <h3 style="margin-top: 0;">"Vehicles by Provider"</h3>
                        <div class="row-inline">
                            {ov.vehicles_by_provider.into_iter().map(|p| view! {
                                <span class="badge">{format!("{}: {}", p.provider, p.count)}</span>
                            }).collect_view()}
                        </div>
                    </div>

                    <div class="card">
                        <h3 style="margin-top: 0;">"Recent Security Audit Events"</h3>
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
        </div>
    }
}

#[component]
fn UsersView(base: String, token: String) -> impl IntoView {
    let (search, set_search) = signal(String::new());
    let (users, set_users) = signal::<Vec<api::AdminUserItem>>(Vec::new());
    let (msg, set_msg) = signal::<Option<String>>(None);

    let load = {
        let base = base.clone();
        let token = token.clone();
        move || {
            let b = base.clone();
            let t = token.clone();
            let q = search.get_untracked();
            spawn_local(async move {
                match api::fetch_users(&b, &t, &q).await {
                    Ok(list) => set_users.set(list),
                    Err(e) => set_msg.set(Some(e)),
                }
            });
        }
    };
    load();

    let base_search = base.clone();
    let token_search = token.clone();

    view! {
        <div>
            <h2>"Users & Quotas"</h2>
            {move || msg.get().map(|m| view! { <div class="alert ok">{m}</div> })}
            <div class="card row-inline">
                <input
                    type="text"
                    placeholder="Search email..."
                    style="max-width: 300px;"
                    prop:value=move || search.get()
                    on:input=move |ev| set_search.set(event_target_value(&ev))
                />
                <button
                    class="btn"
                    style="margin-top: 0;"
                    on:click=move |_| {
                        let b = base_search.clone();
                        let t = token_search.clone();
                        let q = search.get_untracked();
                        spawn_local(async move {
                            if let Ok(list) = api::fetch_users(&b, &t, &q).await {
                                set_users.set(list);
                            }
                        });
                    }
                >"Search"</button>
            </div>
            <div class="card table-wrap">
                <table>
                    <thead>
                        <tr>
                            <th>"Email"</th>
                            <th>"Role"</th>
                            <th>"Plan"</th>
                            <th>"Vehicles"</th>
                            <th>"Status"</th>
                            <th>"Actions"</th>
                        </tr>
                    </thead>
                    <tbody>
                        {move || users.get().into_iter().map(|u| {
                            let uid = u.id.clone();
                            let b = base.clone();
                            let t = token.clone();
                            let next_disabled = !u.is_disabled;
                            view! {
                                <tr>
                                    <td>{u.email}</td>
                                    <td><span class="badge">{u.role}</span></td>
                                    <td>{u.plan_tier.unwrap_or_else(|| "free".into())}</td>
                                    <td>{format!("{} / {}", u.vehicle_count, u.max_vehicles.unwrap_or(5))}</td>
                                    <td>
                                        {if u.is_disabled {
                                            view! { <span class="badge err">"Disabled"</span> }.into_any()
                                        } else {
                                            view! { <span class="badge ok">"Active"</span> }.into_any()
                                        }}
                                    </td>
                                    <td>
                                        <button
                                            class="btn btn-secondary"
                                            style="margin-top: 0; padding: 6px 10px;"
                                            on:click=move |_| {
                                                let b2 = b.clone();
                                                let t2 = t.clone();
                                                let uid2 = uid.clone();
                                                spawn_local(async move {
                                                    let req = api::UpdateUserRequest {
                                                        is_disabled: Some(next_disabled),
                                                        plan_tier: None,
                                                        max_vehicles: None,
                                                    };
                                                    match api::update_user(&b2, &t2, &uid2, &req).await {
                                                        Ok(()) => {
                                                            set_msg.set(Some("User updated.".into()));
                                                            if let Ok(list) = api::fetch_users(&b2, &t2, "").await {
                                                                set_users.set(list);
                                                            }
                                                        }
                                                        Err(e) => set_msg.set(Some(e)),
                                                    }
                                                });
                                            }
                                        >
                                            {if u.is_disabled { "Enable" } else { "Disable" }}
                                        </button>
                                    </td>
                                </tr>
                            }
                        }).collect_view()}
                    </tbody>
                </table>
            </div>
        </div>
    }
}

#[component]
fn AuthSettingsView(base: String, token: String) -> impl IntoView {
    let (open_signup, set_open_signup) = signal(false);
    let (verify_required, set_verify_required) = signal(false);
    let (google_enabled, set_google_enabled) = signal(false);
    let (google_client_id, set_google_client_id) = signal(String::new());
    let (google_native_ids, set_google_native_ids) = signal(String::new());
    let (google_auto_signup, set_google_auto_signup) = signal(true);
    let (google_auto_link, set_google_auto_link) = signal(true);
    let (smtp_ok, set_smtp_ok) = signal(false);
    let (status, set_status) = signal::<Option<String>>(None);

    {
        let b = base.clone();
        let t = token.clone();
        spawn_local(async move {
            match api::fetch_saas_auth(&b, &t).await {
                Ok(s) => {
                    set_open_signup.set(s.saas_open_signup);
                    set_verify_required.set(s.email_verification_required);
                    set_google_enabled.set(s.google_enabled);
                    set_google_client_id.set(s.google_client_id.unwrap_or_default());
                    set_google_native_ids.set(s.google_native_client_ids.join(", "));
                    set_google_auto_signup.set(s.google_auto_signup);
                    set_google_auto_link.set(s.google_auto_link_verified_email);
                    set_smtp_ok.set(s.smtp_configured);
                }
                Err(e) => set_status.set(Some(e)),
            }
        });
    }

    let on_save = move |ev: leptos::ev::SubmitEvent| {
        ev.prevent_default();
        let b = base.clone();
        let t = token.clone();
        let cid = google_client_id.get_untracked().trim().to_owned();
        let native_ids: Vec<String> = google_native_ids
            .get_untracked()
            .split(',')
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .collect();
        let req = api::UpdateSaasAuthRequest {
            saas_open_signup: open_signup.get_untracked(),
            email_verification_required: verify_required.get_untracked(),
            google_enabled: google_enabled.get_untracked(),
            google_client_id: (!cid.is_empty()).then_some(cid),
            google_native_client_ids: native_ids,
            google_auto_signup: google_auto_signup.get_untracked(),
            google_auto_link_verified_email: google_auto_link.get_untracked(),
        };
        spawn_local(async move {
            match api::save_saas_auth(&b, &t, &req).await {
                Ok(_) => set_status.set(Some("SaaS auth settings saved.".into())),
                Err(e) => set_status.set(Some(e)),
            }
        });
    };

    view! {
        <form class="card" on:submit=on_save>
            <h2 style="margin-top: 0;">"SaaS Auth & Google OAuth"</h2>
            {move || status.get().map(|m| view! { <div class="alert ok">{m}</div> })}
            <div style="margin-bottom: 12px;">
                <span class="badge">
                    {move || if smtp_ok.get() { "SMTP: Configured" } else { "SMTP: Logging Fallback (set SMTP_HOST)" }}
                </span>
            </div>
            <div class="checkbox-row">
                <input type="checkbox" prop:checked=move || open_signup.get() on:change=move |ev| set_open_signup.set(event_target_checked(&ev)) />
                <span>"Enable open user email sign-up (mobile app)"</span>
            </div>
            <div class="checkbox-row">
                <input type="checkbox" prop:checked=move || verify_required.get() on:change=move |ev| set_verify_required.set(event_target_checked(&ev)) />
                <span>"Require email verification"</span>
            </div>
            <div class="checkbox-row">
                <input type="checkbox" prop:checked=move || google_enabled.get() on:change=move |ev| set_google_enabled.set(event_target_checked(&ev)) />
                <span>"Enable Google Sign-In"</span>
            </div>
            <label>"Google Web / Server Client ID"</label>
            <input type="text" prop:value=move || google_client_id.get() on:input=move |ev| set_google_client_id.set(event_target_value(&ev)) />
            <label>"Google Native Mobile Client IDs (comma-separated)"</label>
            <input type="text" prop:value=move || google_native_ids.get() on:input=move |ev| set_google_native_ids.set(event_target_value(&ev)) />
            <div class="checkbox-row">
                <input type="checkbox" prop:checked=move || google_auto_signup.get() on:change=move |ev| set_google_auto_signup.set(event_target_checked(&ev)) />
                <span>"Auto-provision new users on Google Sign-In"</span>
            </div>
            <div class="checkbox-row">
                <input type="checkbox" prop:checked=move || google_auto_link.get() on:change=move |ev| set_google_auto_link.set(event_target_checked(&ev)) />
                <span>"Auto-link verified email to existing account"</span>
            </div>
            <button class="btn" type="submit">"Save Settings"</button>
        </form>
    }
}

#[component]
fn ImportView(base: String, token: String) -> impl IntoView {
    let (users, set_users) = signal::<Vec<api::AdminUserItem>>(Vec::new());
    let (selected_user, set_selected_user) = signal(String::new());
    let (bundle_json, set_bundle_json) = signal(String::new());
    let (jobs, set_jobs) = signal::<Vec<api::ImportJobItem>>(Vec::new());
    let (status, set_status) = signal::<Option<String>>(None);

    {
        let b = base.clone();
        let t = token.clone();
        spawn_local(async move {
            if let Ok(list) = api::fetch_users(&b, &t, "").await {
                if let Some(first) = list.first() {
                    set_selected_user.set(first.id.clone());
                }
                set_users.set(list);
            }
            if let Ok(j) = api::fetch_import_jobs(&b, &t).await {
                set_jobs.set(j);
            }
        });
    }

    let on_import = move |ev: leptos::ev::SubmitEvent| {
        ev.prevent_default();
        let b = base.clone();
        let t = token.clone();
        let uid = selected_user.get_untracked();
        let body = bundle_json.get_untracked();
        spawn_local(async move {
            match api::run_riviamigo_import(&b, &t, &uid, &body).await {
                Ok(res) => {
                    set_status.set(Some(format!("Import completed: {}", res)));
                    if let Ok(j) = api::fetch_import_jobs(&b, &t).await {
                        set_jobs.set(j);
                    }
                }
                Err(e) => set_status.set(Some(e)),
            }
        });
    };

    view! {
        <div>
            <form class="card" on:submit=on_import>
                <h2 style="margin-top: 0;">"Scoped Riviamigo User Importer"</h2>
                <p class="stat-label">"Generate a bundle on your Pi with scripts/export-riviamigo-user-bundle.sh and paste it below."</p>
                {move || status.get().map(|m| view! { <div class="alert ok">{m}</div> })}
                <label>"Target SaaS User"</label>
                <select on:change=move |ev| set_selected_user.set(event_target_value(&ev))>
                    {move || users.get().into_iter().map(|u| view! {
                        <option value=u.id.clone() selected=move || selected_user.get() == u.id>{u.email}</option>
                    }).collect_view()}
                </select>
                <label>"Riviamigo User Bundle JSON"</label>
                <textarea
                    placeholder="{\"vehicles\": [...], \"trips\": [...], ...}"
                    prop:value=move || bundle_json.get()
                    on:input=move |ev| set_bundle_json.set(event_target_value(&ev))
                ></textarea>
                <button class="btn" type="submit">"Import Into Selected User"</button>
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

#[component]
fn DocsView(base: String, token: String) -> impl IntoView {
    let (ready, set_ready) = signal(false);
    let (err, set_err) = signal::<Option<String>>(None);
    let docs_url = format!("{base}/docs/");

    {
        let b = base.clone();
        let t = token.clone();
        spawn_local(async move {
            match api::init_docs_session(&b, &t).await {
                Ok(()) => set_ready.set(true),
                Err(e) => set_err.set(Some(e)),
            }
        });
    }

    view! {
        <div>
            <div class="row-inline" style="justify-content: space-between; margin-bottom: 12px;">
                <h2 style="margin: 0;">"Documentation (Admin-Only)"</h2>
                <a class="btn" style="margin-top: 0; text-decoration: none;" href=docs_url.clone() target="_blank" rel="noopener">
                    "Open Full Docs in New Tab"
                </a>
            </div>
            {move || err.get().map(|e| view! { <div class="alert err">{e}</div> })}
            {move || if ready.get() {
                view! {
                    <iframe class="docs-frame" src=docs_url.clone() title="Odometrix Documentation"></iframe>
                }.into_any()
            } else {
                view! {
                    <div class="card"><div class="stat-label">"Authenticating admin docs session..."</div></div>
                }.into_any()
            }}
        </div>
    }
}
