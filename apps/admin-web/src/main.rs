mod api;
mod demo_fleet;

use leptos::prelude::*;
use wasm_bindgen_futures::spawn_local;

#[derive(Clone, Copy, PartialEq, Eq)]
enum AdminTab {
    Overview,
    Users,
    Auth,
    System,
    Import,
    DemoFleet,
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
    let (token, set_token) = signal::<Option<String>>(None);
    let (me, set_me) = signal::<Option<api::MeResponse>>(None);
    let (auth_error, set_auth_error) = signal::<Option<String>>(None);
    let (tab, set_tab) = signal(AdminTab::Overview);
    let (demo_enabled, set_demo_enabled) = signal(false);

    // Attempt to restore an existing HttpOnly refresh-cookie session into memory.
    {
        let base = api_base.get_untracked();
        spawn_local(async move {
            if let Ok(Some(tok)) = api::bootstrap_session(&base).await {
                set_token.set(Some(tok));
            }
        });
    }

    Effect::new(move |_| {
        if let Some(tok) = token.get() {
            let base = api_base.get_untracked();
            spawn_local(async move {
                match api::fetch_me(&base, &tok).await {
                    Ok(user) if is_admin_role(&user.role) => {
                        // Prime the admin docs cookie so the sidebar Docs link
                        // opens straight into the docs in a new tab.
                        if let Err(err) = api::init_docs_session(&base, &tok).await {
                            leptos::logging::warn!("docs session init failed: {err}");
                        }
                        if let Ok(st) = api::fetch_demo_fleet_status(&base, &tok).await {
                            set_demo_enabled.set(st.enabled);
                        }
                        set_me.set(Some(user));
                        set_auth_error.set(None);
                    }
                    Ok(user) => {
                        api::logout(&base, Some(&tok)).await;
                        set_token.set(None);
                        set_me.set(None);
                        set_auth_error.set(Some(format!(
                            "Access denied: role '{}' is not an admin.",
                            user.role
                        )));
                    }
                    Err(err) => {
                        set_token.set(None);
                        set_me.set(None);
                        set_auth_error.set(Some(err));
                    }
                }
            });
        }
    });

    // Silently refresh the in-memory access token every 12 minutes using the
    // HttpOnly refresh cookie so admin sessions don't break at 15 minutes.
    Effect::new(move |_| {
        if me.get().is_some() {
            let base = api_base.get_untracked();
            let handle = leptos::prelude::set_interval_with_handle(
                move || {
                    let b = base.clone();
                    spawn_local(async move {
                        match api::refresh_session(&b).await {
                            Ok(new_tok) => set_token.set(Some(new_tok)),
                            Err(err) => {
                                set_token.set(None);
                                set_me.set(None);
                                set_auth_error.set(Some(format!("Session expired: {err}")));
                            }
                        }
                    });
                },
                std::time::Duration::from_secs(12 * 60),
            );
            on_cleanup(move || {
                if let Ok(h) = handle {
                    h.clear();
                }
            });
        }
    });

    let logout = move |_| {
        let base = api_base.get_untracked();
        let tok = token.get_untracked();
        set_token.set(None);
        set_me.set(None);
        set_demo_enabled.set(false);
        spawn_local(async move {
            api::logout(&base, tok.as_deref()).await;
        });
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
                let docs_url = format!("{base}/docs/");
                view! {
                    <div class="shell">
                        <aside class="sidebar">
                            <div class="brand">
                                <div>"Odometrix Admin"</div>
                                {move || {
                                    let current_base = api_base.get();
                                    let (label, cls) = api::environment_badge(&current_base);
                                    view! {
                                        <span class=cls style="margin-top: 6px;">{label}</span>
                                    }
                                }}
                            </div>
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
                            >"Auth & Signup"</button>
                            <button
                                class=move || if tab.get() == AdminTab::System { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| set_tab.set(AdminTab::System)
                            >"System & Ops"</button>
                            <button
                                class=move || if tab.get() == AdminTab::Import { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| set_tab.set(AdminTab::Import)
                            >"Riviamigo Import"</button>
                            {move || demo_enabled.get().then(|| view! {
                                <button
                                    class=move || if tab.get() == AdminTab::DemoFleet { "nav-btn active" } else { "nav-btn" }
                                    on:click=move |_| set_tab.set(AdminTab::DemoFleet)
                                >"Demo Fleet"</button>
                            })}
                            <a
                                class="nav-btn"
                                href=docs_url
                                target="_blank"
                                rel="noopener"
                                style="display: block; text-decoration: none;"
                            >"Docs ↗"</a>
                            <div class="logout-desktop" style="margin-top: auto;">
                                <div class="stat-label">{user.email.clone()}</div>
                                <button class="btn btn-secondary" style="width: 100%;" on:click=logout>"Sign out"</button>
                            </div>
                        </aside>
                        <main class="main">
                            {move || match tab.get() {
                                AdminTab::Overview => view! { <OverviewView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Users => view! { <UsersView base=base.clone() token=tok.clone() current_role=user.role.clone() /> }.into_any(),
                                AdminTab::Auth => view! { <AuthSettingsView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::System => view! { <SystemView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Import => view! { <ImportView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::DemoFleet => view! { <demo_fleet::DemoFleetView base=base.clone() token=tok.clone() /> }.into_any(),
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
                <div class="row-inline" style="margin-bottom: 12px;">
                    {move || {
                        let current_base = api_base.get();
                        let (label, cls) = api::environment_badge(&current_base);
                        view! { <span class=cls>{label}</span> }
                    }}
                    <span class="stat-label" style="margin: 0;">"Administrator sign-in only (Leptos + WebAssembly)"</span>
                </div>
                {move || auth_error.get().map(|e| view! { <div class="alert err">{e}</div> })}
                {api::is_local_origin().then(|| view! {
                    <label>"Backend API URL"</label>
                    <input
                        type="text"
                        prop:value=move || api_base.get()
                        on:input=move |ev| set_api_base.set(event_target_value(&ev))
                    />
                })}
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
    let (sec, set_sec) = signal::<Option<api::SecurityStatusResponse>>(None);
    let (steward, set_steward) = signal::<Option<serde_json::Value>>(None);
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
                if let Ok(s) = api::fetch_security_status(&b, &t).await {
                    set_sec.set(Some(s));
                }
                if let Ok(st) = api::fetch_stewardship(&b, &t).await {
                    set_steward.set(Some(st));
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
                            <div class="stat-label">"Mobile Email Sign-Up"</div>
                            <div class="stat-value" style="font-size: 1.1rem; margin-top: 10px;">
                                {if ov.saas_open_signup { "Open" } else { "Invite Only" }}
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
                                    {ov.recent_audit_events.into_iter().map(|ev| {
                                        let badge_cls = if ev.outcome.eq_ignore_ascii_case("failure") {
                                            "badge err"
                                        } else {
                                            "badge ok"
                                        };
                                        view! {
                                            <tr>
                                                <td>{ev.event}</td>
                                                <td>{ev.target.unwrap_or_else(|| "-".into())}</td>
                                                <td><span class=badge_cls>{ev.outcome}</span></td>
                                                <td>{ev.created_at}</td>
                                            </tr>
                                        }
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
                        <span class="badge">{format!("Audit Retention: {} days", s.security_event_retention_days)}</span>
                        <span class="badge">{if s.setup_proof_available { "Setup Proof: Available" } else { "Setup Proof: Not Set" }}</span>
                    </div>
                </div>
            })}
            {move || steward.get().map(|st| view! {
                <div class="card">
                    <h3 style="margin-top: 0;">"Rivian Stewardship"</h3>
                    <div class="row-inline">
                        <span class="badge">{format!("Active Collectors: {}", st["active_collectors"].as_i64().unwrap_or(0))}</span>
                        <span class="badge">{format!("WS Messages: {}", st["totals_24h"]["ws_messages_received"].as_i64().unwrap_or(0))}</span>
                        <span class="badge">{format!("Writes Persisted: {}", st["totals_24h"]["telemetry_writes_persisted"].as_i64().unwrap_or(0))}</span>
                        <span class="badge">{format!("Writes Suppressed: {}", st["totals_24h"]["telemetry_writes_suppressed"].as_i64().unwrap_or(0))}</span>
                    </div>
                </div>
            })}
        </div>
    }
}

#[component]
fn UsersView(base: String, token: String, current_role: String) -> impl IntoView {
    let is_super_user = current_role == "super_user";
    let (search, set_search) = signal(String::new());
    let (users, set_users) = signal::<Vec<api::AdminUserItem>>(Vec::new());
    let (invites, set_invites) = signal::<Vec<api::AccountInvitationItem>>(Vec::new());
    let (invite_email, set_invite_email) = signal(String::new());
    let (msg, set_msg) = signal::<Option<(bool, String)>>(None);
    let (delete_target, set_delete_target) = signal::<Option<(String, String)>>(None);
    let (delete_confirm_email, set_delete_confirm_email) = signal(String::new());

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
                    Err(e) => set_msg.set(Some((true, e))),
                }
                match api::fetch_invitations(&b, &t).await {
                    Ok(inv) => set_invites.set(inv),
                    Err(e) => set_msg.set(Some((true, e))),
                }
            });
        }
    };
    load();

    let base_search = base.clone();
    let token_search = token.clone();
    let base_inv = base.clone();
    let token_inv = token.clone();
    let base_users = base.clone();
    let token_users = token.clone();
    let base_del_modal = base.clone();
    let token_del_modal = token.clone();

    view! {
       <div>
           <h2>"Users & Quotas"</h2>
           {move || msg.get().map(|(is_err, m)| view! {
               <div class=if is_err { "alert err" } else { "alert ok" }>{m}</div>
           })}
           {move || delete_target.get().map(|(uid, email)| {
               let b_del = base_del_modal.clone();
               let t_del = token_del_modal.clone();
               let email_expected = email.clone();
               let email_check = email.clone();
               view! {
                   <div class="card" style="border: 1px solid #ef4444; margin-bottom: 16px;">
                       <h3 style="margin-top: 0;">"Confirm Permanent Account Deletion"</h3>
                       <p>{format!("Type '{email}' to permanently delete this user and all associated data.")}</p>
                       <div class="row-inline">
                           <input
                               type="email"
                               placeholder=email.clone()
                               style="max-width: 320px;"
                               prop:value=move || delete_confirm_email.get()
                               on:input=move |ev| set_delete_confirm_email.set(event_target_value(&ev))
                           />
                           <button
                               class="btn"
                               style="margin-top: 0;"
                               disabled=move || !delete_confirm_email.get().trim().eq_ignore_ascii_case(&email_check)
                               on:click=move |_| {
                                   let b2 = b_del.clone();
                                   let t2 = t_del.clone();
                                   let uid2 = uid.clone();
                                   let expected = email_expected.clone();
                                   if !delete_confirm_email.get_untracked().trim().eq_ignore_ascii_case(&expected) {
                                       return;
                                   }
                                   spawn_local(async move {
                                       match api::delete_user(&b2, &t2, &uid2).await {
                                           Ok(()) => {
                                               set_msg.set(Some((false, "User deleted.".into())));
                                               set_delete_target.set(None);
                                               set_delete_confirm_email.set(String::new());
                                               if let Ok(list) = api::fetch_users(&b2, &t2, "").await {
                                                   set_users.set(list);
                                               }
                                           }
                                           Err(e) => set_msg.set(Some((true, e))),
                                       }
                                   });
                               }
                           >"Confirm Delete"</button>
                           <button
                               class="btn btn-secondary"
                               style="margin-top: 0;"
                               on:click=move |_| {
                                   set_delete_target.set(None);
                                   set_delete_confirm_email.set(String::new());
                               }
                           >"Cancel"</button>
                       </div>
                   </div>
               }
           })}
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
                           let u_email = u.email.clone();
                           let b = base_users.clone();
                           let t = token_users.clone();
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
                                        <div class="row-inline">
                                            <button
                                                class="btn btn-secondary"
                                                style="margin-top: 0; padding: 6px 10px;"
                                                on:click={
                                                    let b2 = b.clone();
                                                    let t2 = t.clone();
                                                    let uid2 = uid.clone();
                                                    move |_| {
                                                        let b3 = b2.clone();
                                                        let t3 = t2.clone();
                                                        let uid3 = uid2.clone();
                                                        spawn_local(async move {
                                                            let req = api::UpdateUserRequest {
                                                                role: None,
                                                                is_disabled: Some(next_disabled),
                                                                plan_tier: None,
                                                                max_vehicles: None,
                                                            };
                                                            match api::update_user(&b3, &t3, &uid3, &req).await {
                                                                Ok(()) => {
                                                                    set_msg.set(Some((false, "User updated.".into())));
                                                                    if let Ok(list) = api::fetch_users(&b3, &t3, "").await {
                                                                        set_users.set(list);
                                                                    }
                                                                }
                                                                Err(e) => set_msg.set(Some((true, e))),
                                                            }
                                                        });
                                                    }
                                                }
                                            >
                                                {if u.is_disabled { "Enable" } else { "Disable" }}
                                            </button>
                                            <button
                                                class="btn btn-secondary"
                                                style="margin-top: 0; padding: 6px 10px;"
                                                on:click={
                                                    let b2 = b.clone();
                                                    let t2 = t.clone();
                                                    let uid2 = uid.clone();
                                                    move |_| {
                                                        let b3 = b2.clone();
                                                        let t3 = t2.clone();
                                                        let uid3 = uid2.clone();
                                                        spawn_local(async move {
                                                            let req = api::UpdateUserRequest {
                                                                role: None,
                                                                is_disabled: None,
                                                                plan_tier: Some("pro".into()),
                                                                max_vehicles: Some(25),
                                                            };
                                                            match api::update_user(&b3, &t3, &uid3, &req).await {
                                                                Ok(()) => {
                                                                    set_msg.set(Some((false, "Upgraded quota to Pro (25 vehicles).".into())));
                                                                    if let Ok(list) = api::fetch_users(&b3, &t3, "").await {
                                                                        set_users.set(list);
                                                                    }
                                                                }
                                                                Err(e) => set_msg.set(Some((true, e))),
                                                            }
                                                        });
                                                    }
                                                }
                                            >
                                                "Set Pro"
                                            </button>
                                            {is_super_user.then(|| {
                                                let uid_del = uid.clone();
                                                let em_del = u_email.clone();
                                                view! {
                                                    <button
                                                        class="btn btn-secondary"
                                                        style="margin-top: 0; padding: 6px 10px;"
                                                        on:click=move |_| {
                                                            set_delete_confirm_email.set(String::new());
                                                            set_delete_target.set(Some((uid_del.clone(), em_del.clone())));
                                                        }
                                                    >
                                                        "Delete"
                                                    </button>
                                                }
                                            })}
                                        </div>
                                    </td>
                                </tr>
                            }
                        }).collect_view()}
                    </tbody>
                </table>
            </div>
            <div class="card">
                <h3 style="margin-top: 0;">"Account Invitations"</h3>
                <div class="row-inline" style="margin-bottom: 12px;">
                    <input
                        type="email"
                        placeholder="invitee@example.com"
                        style="max-width: 300px;"
                        prop:value=move || invite_email.get()
                        on:input=move |ev| set_invite_email.set(event_target_value(&ev))
                    />
                    <button
                        class="btn"
                        style="margin-top: 0;"
                        on:click=move |_| {
                            let b = base_inv.clone();
                            let t = token_inv.clone();
                            let em = invite_email.get_untracked();
                            spawn_local(async move {
                                match api::create_invitation(&b, &t, &em).await {
                                    Ok(res) => {
                                        set_msg.set(Some((false, format!("Invitation created: {}", res))));
                                        set_invite_email.set(String::new());
                                        if let Ok(inv) = api::fetch_invitations(&b, &t).await {
                                            set_invites.set(inv);
                                        }
                                    }
                                    Err(e) => set_msg.set(Some((true, e))),
                                }
                            });
                        }
                    >"Create Invite"</button>
                </div>
                <div class="table-wrap">
                    <table>
                        <thead>
                            <tr><th>"Email"</th><th>"Status"</th><th>"Expires"</th><th>"Action"</th></tr>
                        </thead>
                        <tbody>
                            {move || invites.get().into_iter().map(|inv| {
                                let iid = inv.id.clone();
                                let b = base.clone();
                                let t = token.clone();
                                let status_label = if inv.accepted_at.is_some() {
                                    "Accepted"
                                } else if inv.revoked_at.is_some() {
                                    "Revoked"
                                } else {
                                    "Pending"
                                };
                                view! {
                                    <tr>
                                        <td>{inv.invitee_email}</td>
                                        <td><span class="badge">{status_label}</span></td>
                                        <td>{inv.expires_at}</td>
                                        <td>
                                            <button
                                                class="btn btn-secondary"
                                                style="margin-top: 0; padding: 6px 10px;"
                                                on:click=move |_| {
                                                    let b2 = b.clone();
                                                    let t2 = t.clone();
                                                    let iid2 = iid.clone();
                                                    spawn_local(async move {
                                                        match api::revoke_invitation(&b2, &t2, &iid2).await {
                                                            Ok(()) => {
                                                                set_msg.set(Some((false, "Invitation revoked.".into())));
                                                                if let Ok(list) = api::fetch_invitations(&b2, &t2).await {
                                                                    set_invites.set(list);
                                                                }
                                                            }
                                                            Err(e) => set_msg.set(Some((true, e))),
                                                        }
                                                    });
                                                }
                                            >"Revoke"</button>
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

#[component]
fn AuthSettingsView(base: String, token: String) -> impl IntoView {
    let (open_signup, set_open_signup) = signal(false);
    let (verify_required, set_verify_required) = signal(false);
    let (smtp_ok, set_smtp_ok) = signal(false);
    let (status, set_status) = signal::<Option<String>>(None);

    let (oidc_enabled, set_oidc_enabled) = signal(false);
    let (password_login_enabled, set_password_login_enabled) = signal(true);
    let (issuer_url, set_issuer_url) = signal(String::new());
    let (public_base_url, set_public_base_url) = signal(String::new());
    let (oidc_client_id, set_oidc_client_id) = signal(String::new());
    let (oidc_client_secret, set_oidc_client_secret) = signal(String::new());
    let (oidc_secret_set, set_oidc_secret_set) = signal(false);
    let (button_label, set_button_label) = signal("Sign in with SSO".to_owned());
    let (oidc_auto_signup, set_oidc_auto_signup) = signal(true);
    let (oidc_auto_link, set_oidc_auto_link) = signal(false);
    let (callback_url, set_callback_url) = signal::<Option<String>>(None);

    {
        let b = base.clone();
        let t = token.clone();
        spawn_local(async move {
            match api::fetch_saas_auth(&b, &t).await {
                Ok(s) => {
                    set_open_signup.set(s.saas_open_signup);
                    set_verify_required.set(s.email_verification_required);
                    set_smtp_ok.set(s.smtp_configured);
                }
                Err(e) => set_status.set(Some(e)),
            }
            if let Ok(o) = api::fetch_oidc_settings(&b, &t).await {
                set_oidc_enabled.set(o.oidc_enabled.value);
                set_password_login_enabled.set(o.password_login_enabled.value);
                set_issuer_url.set(o.issuer_url.value.unwrap_or_default());
                set_public_base_url.set(o.public_base_url.value.unwrap_or_default());
                set_oidc_client_id.set(o.client_id.value.unwrap_or_default());
                set_oidc_secret_set.set(o.client_secret.configured);
                set_button_label.set(o.button_label.value);
                set_oidc_auto_signup.set(o.auto_signup.value);
                set_oidc_auto_link.set(o.auto_link_verified_email.value);
                set_callback_url.set(o.callback_url);
            }
        });
    }

    let b_saas = base.clone();
    let t_saas = token.clone();
    let on_save = move |ev: leptos::ev::SubmitEvent| {
        ev.prevent_default();
        let b = b_saas.clone();
        let t = t_saas.clone();
        let req = api::UpdateSaasAuthRequest {
            saas_open_signup: open_signup.get_untracked(),
            email_verification_required: verify_required.get_untracked(),
        };
        spawn_local(async move {
            match api::save_saas_auth(&b, &t, &req).await {
                Ok(_) => set_status.set(Some("SaaS auth settings saved.".into())),
                Err(e) => set_status.set(Some(e)),
            }
        });
    };

    let b_oidc = base.clone();
    let t_oidc = token.clone();
    let on_save_oidc = move |ev: leptos::ev::SubmitEvent| {
        ev.prevent_default();
        let b = b_oidc.clone();
        let t = t_oidc.clone();
        let opt = |v: String| {
            let trimmed = v.trim().to_owned();
            (!trimmed.is_empty()).then_some(trimmed)
        };
        let req = api::UpdateOidcSettingsRequest {
            oidc_enabled: oidc_enabled.get_untracked(),
            password_login_enabled: password_login_enabled.get_untracked(),
            issuer_url: opt(issuer_url.get_untracked()),
            public_base_url: opt(public_base_url.get_untracked()),
            client_id: opt(oidc_client_id.get_untracked()),
            client_secret: opt(oidc_client_secret.get_untracked()),
            button_label: button_label.get_untracked(),
            auto_signup: oidc_auto_signup.get_untracked(),
            auto_link_verified_email: oidc_auto_link.get_untracked(),
        };
        spawn_local(async move {
            match api::save_oidc_settings(&b, &t, &req).await {
                Ok(o) => {
                    set_oidc_secret_set.set(o.client_secret.configured);
                    set_callback_url.set(o.callback_url);
                    set_oidc_client_secret.set(String::new());
                    set_status.set(Some("OIDC settings saved.".into()));
                }
                Err(e) => set_status.set(Some(e)),
            }
        });
    };

    let b_test = base.clone();
    let t_test = token.clone();

    view! {
        <div>
            <form class="card" on:submit=on_save>
                <h2 style="margin-top: 0;">"SaaS Auth & Email Signup"</h2>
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
                <button class="btn" type="submit">"Save Settings"</button>
            </form>

            <form class="card" on:submit=on_save_oidc>
                <h3 style="margin-top: 0;">"OIDC / Single Sign-On"</h3>
                {move || callback_url.get().map(|u| view! { <p class="stat-label">{format!("Callback URL: {u}")}</p> })}
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || oidc_enabled.get() on:change=move |ev| set_oidc_enabled.set(event_target_checked(&ev)) />
                    <span>"Enable OIDC SSO"</span>
                </div>
                <div class="checkbox-row">
                    <input
                        type="checkbox"
                        disabled=true
                        prop:checked=move || password_login_enabled.get()
                    />
                    <span>"Allow password login (required for Admin Console access)"</span>
                </div>
                <label>"Issuer URL"</label>
                <input type="text" prop:value=move || issuer_url.get() on:input=move |ev| set_issuer_url.set(event_target_value(&ev)) />
                <label>"Public Base URL"</label>
                <input type="text" prop:value=move || public_base_url.get() on:input=move |ev| set_public_base_url.set(event_target_value(&ev)) />
                <label>"Client ID"</label>
                <input type="text" prop:value=move || oidc_client_id.get() on:input=move |ev| set_oidc_client_id.set(event_target_value(&ev)) />
                <label>{move || if oidc_secret_set.get() { "Client Secret (configured — leave blank to keep)" } else { "Client Secret" }}</label>
                <input type="password" prop:value=move || oidc_client_secret.get() on:input=move |ev| set_oidc_client_secret.set(event_target_value(&ev)) />
                <label>"SSO Button Label"</label>
                <input type="text" prop:value=move || button_label.get() on:input=move |ev| set_button_label.set(event_target_value(&ev)) />
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || oidc_auto_signup.get() on:change=move |ev| set_oidc_auto_signup.set(event_target_checked(&ev)) />
                    <span>"Auto-signup new OIDC users"</span>
                </div>
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || oidc_auto_link.get() on:change=move |ev| set_oidc_auto_link.set(event_target_checked(&ev)) />
                    <span>"Auto-link verified email to existing user"</span>
                </div>
                <div class="row-inline">
                    <button class="btn" type="submit">"Save OIDC"</button>
                    <button
                        class="btn btn-secondary"
                        type="button"
                        on:click=move |_| {
                            let b = b_test.clone();
                            let t = t_test.clone();
                            spawn_local(async move {
                                match api::test_oidc_settings(&b, &t).await {
                                    Ok(v) => set_status.set(Some(format!("OIDC test succeeded: {}", v))),
                                    Err(e) => set_status.set(Some(e)),
                                }
                            });
                        }
                    >"Test OIDC Discovery"</button>
                </div>
            </form>
        </div>
    }
}

#[component]
fn SystemView(base: String, token: String) -> impl IntoView {
    let (timezone, set_timezone) = signal(String::new());
    let (uc_enabled, set_uc_enabled) = signal(false);
    let (uc_freq, set_uc_freq) = signal("daily".to_owned());
    let (conns, set_conns) = signal::<Vec<api::ExternalConnectionItem>>(Vec::new());
    let (jobs, set_jobs) = signal::<Vec<api::MaintenanceJobItem>>(Vec::new());
    let (backups, set_backups) = signal::<Option<serde_json::Value>>(None);
    let (status, set_status) = signal::<Option<String>>(None);

    {
        let b = base.clone();
        let t = token.clone();
        spawn_local(async move {
            if let Ok(tz) = api::fetch_timezone(&b, &t).await {
                set_timezone.set(tz);
            }
            if let Ok(uc) = api::fetch_update_check(&b, &t).await {
                set_uc_enabled.set(uc.enabled);
                set_uc_freq.set(uc.frequency);
            }
            if let Ok(c) = api::fetch_external_connections(&b, &t).await {
                set_conns.set(c);
            }
            if let Ok(j) = api::fetch_maintenance_jobs(&b, &t).await {
                set_jobs.set(j);
            }
            if let Ok(bk) = api::fetch_backups_overview(&b, &t).await {
                set_backups.set(Some(bk));
            }
        });
    }

    let b_tz = base.clone();
    let t_tz = token.clone();
    let b_uc = base.clone();
    let t_uc = token.clone();
    let b_bk = base.clone();
    let t_bk = token.clone();
    let b_dis = base.clone();
    let t_dis = token.clone();
    let b_conns = base.clone();
    let t_conns = token.clone();

    view! {
        <div>
            <h2>"System & Operations"</h2>
            {move || status.get().map(|m| view! { <div class="alert ok">{m}</div> })}

            <div class="card">
                <h3 style="margin-top: 0;">"Installation Timezone & Update Checks"</h3>
                <div class="row-inline" style="margin-bottom: 12px;">
                    <input
                        type="text"
                        placeholder="America/Los_Angeles"
                        style="max-width: 260px;"
                        prop:value=move || timezone.get()
                        on:input=move |ev| set_timezone.set(event_target_value(&ev))
                    />
                    <button
                        class="btn"
                        style="margin-top: 0;"
                        on:click=move |_| {
                            let b = b_tz.clone();
                            let t = t_tz.clone();
                            let tz = timezone.get_untracked();
                            spawn_local(async move {
                                match api::save_timezone(&b, &t, &tz).await {
                                    Ok(saved) => set_status.set(Some(format!("Timezone saved: {saved}"))),
                                    Err(e) => set_status.set(Some(e)),
                                }
                            });
                        }
                    >"Save Timezone"</button>
                </div>
                <div class="row-inline">
                    <div class="checkbox-row" style="margin: 0;">
                        <input type="checkbox" prop:checked=move || uc_enabled.get() on:change=move |ev| set_uc_enabled.set(event_target_checked(&ev)) />
                        <span>"Enable update checks"</span>
                    </div>
                    <select
                        style="max-width: 160px; margin-bottom: 0;"
                        prop:value=move || uc_freq.get()
                        on:change=move |ev| set_uc_freq.set(event_target_value(&ev))
                    >
                        <option value="hourly">"hourly"</option>
                        <option value="daily">"daily"</option>
                        <option value="weekly">"weekly"</option>
                        <option value="monthly">"monthly"</option>
                    </select>
                    <button
                        class="btn btn-secondary"
                        style="margin-top: 0;"
                        on:click=move |_| {
                            let b = b_uc.clone();
                            let t = t_uc.clone();
                            let req = api::UpdateCheckSettings {
                                enabled: uc_enabled.get_untracked(),
                                frequency: uc_freq.get_untracked(),
                            };
                            spawn_local(async move {
                                match api::save_update_check(&b, &t, &req).await {
                                    Ok(_) => set_status.set(Some("Update check settings saved.".into())),
                                    Err(e) => set_status.set(Some(e)),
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
                        class="btn btn-secondary"
                        style="margin-top: 0;"
                        on:click=move |_| {
                            let b = b_dis.clone();
                            let t = t_dis.clone();
                            spawn_local(async move {
                                match api::external_connection_action(&b, &t, "/disable-optional").await {
                                    Ok(_) => {
                                        set_status.set(Some("Optional external connections disabled.".into()));
                                        if let Ok(c) = api::fetch_external_connections(&b, &t).await {
                                            set_conns.set(c);
                                        }
                                    }
                                    Err(e) => set_status.set(Some(e)),
                                }
                            });
                        }
                    >"Disable Optional"</button>
                </div>
                <div class="table-wrap">
                    <table>
                        <thead><tr><th>"Name"</th><th>"Mode"</th><th>"Enabled"</th><th>"Actions"</th></tr></thead>
                        <tbody>
                            {move || conns.get().into_iter().map(|c| {
                                let cid = c.id.clone();
                                let b = b_conns.clone();
                                let t = t_conns.clone();
                                view! {
                                    <tr>
                                        <td>{c.name}</td>
                                        <td><span class="badge">{c.mode}</span></td>
                                        <td>{if c.enabled { "Yes" } else { "No" }}</td>
                                        <td>
                                            <div class="row-inline">
                                                <button
                                                    class="btn btn-secondary"
                                                    style="margin-top: 0; padding: 6px 10px;"
                                                    on:click={
                                                        let b2 = b.clone();
                                                        let t2 = t.clone();
                                                        let cid2 = cid.clone();
                                                        move |_| {
                                                            let b3 = b2.clone();
                                                            let t3 = t2.clone();
                                                            let path = format!("/{cid2}/test");
                                                            spawn_local(async move {
                                                                match api::external_connection_action(&b3, &t3, &path).await {
                                                                    Ok(res) => set_status.set(Some(format!("Connection test: {res}"))),
                                                                    Err(e) => set_status.set(Some(e)),
                                                                }
                                                            });
                                                        }
                                                    }
                                                >"Test"</button>
                                                <button
                                                    class="btn btn-secondary"
                                                    style="margin-top: 0; padding: 6px 10px;"
                                                    on:click=move |_| {
                                                        let b2 = b.clone();
                                                        let t2 = t.clone();
                                                        let path = format!("/{cid}/cache/purge");
                                                        spawn_local(async move {
                                                            match api::external_connection_action(&b2, &t2, &path).await {
                                                                Ok(_) => set_status.set(Some("Connection cache purged.".into())),
                                                                Err(e) => set_status.set(Some(e)),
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
                                                class="btn btn-secondary"
                                                style="margin-top: 0; padding: 6px 10px;"
                                                on:click=move |_| {
                                                    let b2 = b.clone();
                                                    let t2 = t.clone();
                                                    let k2 = kind.clone();
                                                    spawn_local(async move {
                                                        match api::run_maintenance_job(&b2, &t2, &k2).await {
                                                            Ok(()) => {
                                                                set_status.set(Some(format!("Started job {k2}.")));
                                                                if let Ok(list) = api::fetch_maintenance_jobs(&b2, &t2).await {
                                                                    set_jobs.set(list);
                                                                }
                                                            }
                                                            Err(e) => set_status.set(Some(e)),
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

            <div class="card">
                <div class="row-inline" style="justify-content: space-between; margin-bottom: 10px;">
                    <h3 style="margin: 0;">"Backups"</h3>
                    <button
                        class="btn"
                        style="margin-top: 0;"
                        on:click=move |_| {
                            let b = b_bk.clone();
                            let t = t_bk.clone();
                            spawn_local(async move {
                                match api::run_backup_now(&b, &t).await {
                                    Ok(()) => {
                                        set_status.set(Some("Manual backup started.".into()));
                                        if let Ok(bk) = api::fetch_backups_overview(&b, &t).await {
                                            set_backups.set(Some(bk));
                                        }
                                    }
                                    Err(e) => set_status.set(Some(e)),
                                }
                            });
                        }
                    >"Run Backup Now"</button>
                </div>
                <pre style="white-space: pre-wrap; font-size: 0.85rem; margin: 0;">
                    {move || backups.get().map(|v| serde_json::to_string_pretty(&v).unwrap_or_default()).unwrap_or_else(|| "Loading...".into())}
                </pre>
            </div>
        </div>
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
