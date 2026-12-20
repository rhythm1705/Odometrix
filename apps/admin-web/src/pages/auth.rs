use leptos::prelude::*;
use wasm_bindgen_futures::spawn_local;

use crate::{
    api::system::{
        fetch_oidc_settings, fetch_saas_auth, save_oidc_settings, save_saas_auth,
        test_oidc_settings, UpdateOidcSettingsRequest, UpdateSaasAuthRequest,
    },
    components::{AppCtx, CopyButton},
};

#[component]
pub fn AuthSettingsView(base: String, token: String) -> impl IntoView {
    let ctx = expect_context::<AppCtx>();
    let open_signup = RwSignal::new(false);
    let verify_required = RwSignal::new(false);
    let smtp_ok = RwSignal::new(false);

    let oidc_enabled = RwSignal::new(false);
    let password_login_enabled = RwSignal::new(true);
    let issuer_url = RwSignal::new(String::new());
    let public_base_url = RwSignal::new(String::new());
    let oidc_client_id = RwSignal::new(String::new());
    let oidc_client_secret = RwSignal::new(String::new());
    let oidc_secret_set = RwSignal::new(false);
    let button_label = RwSignal::new("Sign in with SSO".to_owned());
    let oidc_auto_signup = RwSignal::new(true);
    let oidc_auto_link = RwSignal::new(false);
    let callback_url = RwSignal::new(Option::<String>::None);

    {
        let b = base.clone();
        let t = token.clone();
        spawn_local(async move {
            match fetch_saas_auth(&b, &t).await {
                Ok(s) => {
                    open_signup.set(s.saas_open_signup);
                    verify_required.set(s.email_verification_required);
                    smtp_ok.set(s.smtp_configured);
                }
                Err(e) => ctx.toast_err(&e),
            }
            if let Ok(o) = fetch_oidc_settings(&b, &t).await {
                oidc_enabled.set(o.oidc_enabled.value);
                password_login_enabled.set(o.password_login_enabled.value);
                issuer_url.set(o.issuer_url.value.unwrap_or_default());
                public_base_url.set(o.public_base_url.value.unwrap_or_default());
                oidc_client_id.set(o.client_id.value.unwrap_or_default());
                oidc_secret_set.set(o.client_secret.configured);
                button_label.set(o.button_label.value);
                oidc_auto_signup.set(o.auto_signup.value);
                oidc_auto_link.set(o.auto_link_verified_email.value);
                callback_url.set(o.callback_url);
            }
        });
    }

    let b_saas = base.clone();
    let t_saas = token.clone();
    let on_save = move |ev: leptos::ev::SubmitEvent| {
        ev.prevent_default();
        let b = b_saas.clone();
        let t = t_saas.clone();
        let req = UpdateSaasAuthRequest {
            saas_open_signup: open_signup.get_untracked(),
            email_verification_required: verify_required.get_untracked(),
        };
        spawn_local(async move {
            match save_saas_auth(&b, &t, &req).await {
                Ok(_) => ctx.toast_ok("SaaS auth settings saved."),
                Err(e) => ctx.toast_err(&e),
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
        let req = UpdateOidcSettingsRequest {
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
            match save_oidc_settings(&b, &t, &req).await {
                Ok(o) => {
                    oidc_secret_set.set(o.client_secret.configured);
                    callback_url.set(o.callback_url);
                    oidc_client_secret.set(String::new());
                    ctx.toast_ok("OIDC settings saved.");
                }
                Err(e) => ctx.toast_err(&e),
            }
        });
    };

    let b_test = base.clone();
    let t_test = token.clone();

    view! {
        <div>
            <h2>"Auth & Signup"</h2>
            <form class="card" on:submit=on_save>
                <h3 style="margin-top: 0;">"SaaS Auth & Email Signup"</h3>
                <div style="margin-bottom: 12px;">
                    <span class=move || if smtp_ok.get() { "badge ok" } else { "badge warn" }>
                        {move || if smtp_ok.get() { "SMTP: Configured" } else { "SMTP: Logging Fallback (set SMTP_HOST)" }}
                    </span>
                </div>
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || open_signup.get() on:change=move |ev| open_signup.set(event_target_checked(&ev)) />
                    <span>"Enable open user email sign-up (mobile app)"</span>
                </div>
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || verify_required.get() on:change=move |ev| verify_required.set(event_target_checked(&ev)) />
                    <span>"Require email verification"</span>
                </div>
                <button class="btn" type="submit">"Save Settings"</button>
            </form>

            <form class="card" on:submit=on_save_oidc>
                <h3 style="margin-top: 0;">"OIDC / Single Sign-On"</h3>
                {move || callback_url.get().map(|u| view! {
                    <div class="row-inline" style="margin-bottom: 10px;">
                        <span class="stat-label" style="margin: 0;">"Callback URL:"</span>
                        <code>{u.clone()}</code>
                        <CopyButton text=Signal::derive(move || u.clone()) />
                    </div>
                })}
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || oidc_enabled.get() on:change=move |ev| oidc_enabled.set(event_target_checked(&ev)) />
                    <span>"Enable OIDC SSO"</span>
                </div>
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || password_login_enabled.get() on:change=move |ev| password_login_enabled.set(event_target_checked(&ev)) />
                    <span>"Allow password login"</span>
                </div>
                <label>"Issuer URL"</label>
                <input type="text" prop:value=move || issuer_url.get() on:input=move |ev| issuer_url.set(event_target_value(&ev)) />
                <label>"Public Base URL"</label>
                <input type="text" prop:value=move || public_base_url.get() on:input=move |ev| public_base_url.set(event_target_value(&ev)) />
                <label>"Client ID"</label>
                <input type="text" prop:value=move || oidc_client_id.get() on:input=move |ev| oidc_client_id.set(event_target_value(&ev)) />
                <label>{move || if oidc_secret_set.get() { "Client Secret (configured — leave blank to keep)" } else { "Client Secret" }}</label>
                <input type="password" prop:value=move || oidc_client_secret.get() on:input=move |ev| oidc_client_secret.set(event_target_value(&ev)) />
                <label>"SSO Button Label"</label>
                <input type="text" prop:value=move || button_label.get() on:input=move |ev| button_label.set(event_target_value(&ev)) />
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || oidc_auto_signup.get() on:change=move |ev| oidc_auto_signup.set(event_target_checked(&ev)) />
                    <span>"Auto-signup new OIDC users"</span>
                </div>
                <div class="checkbox-row">
                    <input type="checkbox" prop:checked=move || oidc_auto_link.get() on:change=move |ev| oidc_auto_link.set(event_target_checked(&ev)) />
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
                                match test_oidc_settings(&b, &t).await {
                                    Ok(_) => ctx.toast_ok("OIDC discovery & JWKS validation succeeded."),
                                    Err(e) => ctx.toast_err(&e),
                                }
                            });
                        }
                    >"Test OIDC Discovery"</button>
                </div>
            </form>
        </div>
    }
}
