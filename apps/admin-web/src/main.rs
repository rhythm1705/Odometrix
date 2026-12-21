mod api;
mod components;
mod pages;

use leptos::prelude::*;
use wasm_bindgen::{closure::Closure, JsCast};
use wasm_bindgen_futures::spawn_local;

use crate::components::{AppCtx, ToastItem, ToastStack};

#[derive(Clone, Copy, PartialEq, Eq)]
enum AdminTab {
    Overview,
    Fleet,
    Users,
    Backups,
    Security,
    Auth,
    System,
    Import,
    DemoFleet,
}

impl AdminTab {
    fn from_hash(hash: &str) -> Self {
        match hash.trim_start_matches('#') {
            "fleet" => Self::Fleet,
            "users" => Self::Users,
            "backups" => Self::Backups,
            "security" => Self::Security,
            "auth" => Self::Auth,
            "system" => Self::System,
            "import" => Self::Import,
            "demo-fleet" => Self::DemoFleet,
            _ => Self::Overview,
        }
    }

    fn as_hash(self) -> &'static str {
        match self {
            Self::Overview => "#overview",
            Self::Fleet => "#fleet",
            Self::Users => "#users",
            Self::Backups => "#backups",
            Self::Security => "#security",
            Self::Auth => "#auth",
            Self::System => "#system",
            Self::Import => "#import",
            Self::DemoFleet => "#demo-fleet",
        }
    }
}

fn current_hash() -> String {
    web_sys::window()
        .and_then(|w| w.location().hash().ok())
        .unwrap_or_default()
}

fn set_hash(hash: &str) {
    if let Some(win) = web_sys::window() {
        let _ = win.location().set_hash(hash);
    }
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
    let tab = RwSignal::new(AdminTab::from_hash(&current_hash()));

    let toasts = RwSignal::new(Vec::<ToastItem>::new());
    let next_toast_id = RwSignal::new(0_u64);

    let on_session_expired = Callback::new(move |_| {
        api::save_token(None);
        set_token.set(None);
        set_me.set(None);
        set_auth_error.set(Some("Your session expired. Please sign in again.".into()));
    });

    provide_context(AppCtx {
        toasts,
        next_toast_id,
        on_session_expired,
    });

    // Listen to browser hashchange events so Back/Forward updates the active tab.
    if let Some(win) = web_sys::window() {
        let cb = Closure::<dyn Fn()>::new(move || {
            tab.set(AdminTab::from_hash(&current_hash()));
        });
        let _ = win.add_event_listener_with_callback("hashchange", cb.as_ref().unchecked_ref());
        cb.forget();
    }

    let select_tab = move |next: AdminTab| {
        tab.set(next);
        set_hash(next.as_hash());
    };

    Effect::new(move |_| {
        if let Some(tok) = token.get() {
            let base = api_base.get_untracked();
            spawn_local(async move {
                match api::fetch_me(&base, &tok).await {
                    Ok(user) if is_admin_role(&user.role) => {
                        if let Err(err) = api::init_docs_session(&base, &tok).await {
                            leptos::logging::warn!("docs session init failed: {err}");
                        }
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
                        set_auth_error.set(Some(err.message));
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
        <ToastStack toasts=toasts />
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
                        <header class="mobile-topbar">
                            <div class="row-inline" style="gap: 8px;">
                                <strong style="color: var(--accent);">"Odometrix Admin"</strong>
                                {move || {
                                    let current_base = api_base.get();
                                    let (label, cls) = api::environment_badge(&current_base);
                                    view! { <span class=cls>{label}</span> }
                                }}
                            </div>
                            <button
                                type="button"
                                class="btn btn-secondary btn-sm"
                                on:click=logout
                            >"Sign out"</button>
                        </header>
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
                                type="button"
                                class=move || if tab.get() == AdminTab::Overview { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| select_tab(AdminTab::Overview)
                            >"Overview"</button>
                            <button
                                type="button"
                                class=move || if tab.get() == AdminTab::Fleet { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| select_tab(AdminTab::Fleet)
                            >"Fleet & Ingestion"</button>
                            <button
                                type="button"
                                class=move || if tab.get() == AdminTab::Users { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| select_tab(AdminTab::Users)
                            >"Users"</button>
                            <button
                                type="button"
                                class=move || if tab.get() == AdminTab::Backups { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| select_tab(AdminTab::Backups)
                            >"Backups"</button>
                            <button
                                type="button"
                                class=move || if tab.get() == AdminTab::Security { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| select_tab(AdminTab::Security)
                            >"Security & Keys"</button>
                            <button
                                type="button"
                                class=move || if tab.get() == AdminTab::Auth { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| select_tab(AdminTab::Auth)
                            >"Auth & Signup"</button>
                            <button
                                type="button"
                                class=move || if tab.get() == AdminTab::System { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| select_tab(AdminTab::System)
                            >"System & Ops"</button>
                            <button
                                type="button"
                                class=move || if tab.get() == AdminTab::Import { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| select_tab(AdminTab::Import)
                            >"Riviamigo Import"</button>
                            <button
                                type="button"
                                class=move || if tab.get() == AdminTab::DemoFleet { "nav-btn active" } else { "nav-btn" }
                                on:click=move |_| select_tab(AdminTab::DemoFleet)
                            >"Demo Fleet"</button>
                            <a
                                class="nav-btn"
                                href=docs_url
                                target="_blank"
                                rel="noopener"
                                style="display: block; text-decoration: none;"
                            >"Docs ↗"</a>
                            <div class="logout-desktop" style="margin-top: auto;">
                                <div class="stat-label">{user.email.clone()}</div>
                                <button type="button" class="btn btn-secondary" style="width: 100%;" on:click=logout>"Sign out"</button>
                            </div>
                        </aside>
                        <main class="main">
                            {move || match tab.get() {
                                AdminTab::Overview => view! { <pages::overview::OverviewView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Fleet => view! { <pages::fleet::FleetView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Users => view! { <pages::users::UsersView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Backups => view! { <pages::backups::BackupsView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Security => view! { <pages::security::SecurityView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Auth => view! { <pages::auth::AuthSettingsView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::System => view! { <pages::system::SystemView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::Import => view! { <pages::import::ImportView base=base.clone() token=tok.clone() /> }.into_any(),
                                AdminTab::DemoFleet => view! { <pages::demo_fleet::DemoFleetView base=base.clone() token=tok.clone() /> }.into_any(),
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
                Err(err) => set_auth_error.set(Some(err.message)),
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
