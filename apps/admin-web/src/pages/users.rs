use leptos::prelude::*;
use wasm_bindgen_futures::spawn_local;

use crate::{
    api::{
        fleet::{fetch_admin_vehicles, AdminVehicleItem},
        users::{
            create_invitation, delete_user, fetch_invitations, fetch_user_detail, fetch_users,
            grant_user_membership, remove_user_membership, revoke_invitation,
            revoke_user_vehicle_invite, update_user, update_user_membership, AccountInvitationItem,
            AdminUserItem, CreateInvitationRequest, UpdateUserRequest, UserDetailResponse,
        },
    },
    components::{AppCtx, ConfirmModal, CopyButton},
};

#[derive(Clone)]
enum PendingConfirm {
    DeleteUser(String, String),
    RevokeAccountInvite(String, String),
}

#[component]
pub fn UsersView(base: String, token: String) -> impl IntoView {
    let ctx = expect_context::<AppCtx>();
    let search = RwSignal::new(String::new());
    let users = RwSignal::new(Vec::<AdminUserItem>::new());
    let invites = RwSignal::new(Vec::<AccountInvitationItem>::new());
    let vehicles = RwSignal::new(Vec::<AdminVehicleItem>::new());

    // User detail & edit state
    let selected_detail = RwSignal::new(Option::<UserDetailResponse>::None);
    let edit_role = RwSignal::new("user".to_owned());
    let edit_plan = RwSignal::new("free".to_owned());
    let edit_max_vehicles = RwSignal::new("5".to_owned());
    let edit_disabled = RwSignal::new(false);
    let grant_vehicle_id = RwSignal::new(String::new());
    let grant_role = RwSignal::new("viewer".to_owned());

    // Invite creator state
    let invite_email = RwSignal::new(String::new());
    let invite_days = RwSignal::new("7".to_owned());
    let invite_auth = RwSignal::new("".to_owned());
    let invite_vehicle_id = RwSignal::new(String::new());
    let last_invite_token = RwSignal::new(Option::<String>::None);

    // Confirmation modal state
    let confirm_open = RwSignal::new(false);
    let confirm_title = RwSignal::new(String::new());
    let confirm_msg = RwSignal::new(String::new());
    let pending_confirm = RwSignal::new(Option::<PendingConfirm>::None);

    let reload = {
        let base = base.clone();
        let token = token.clone();
        move || {
            let b = base.clone();
            let t = token.clone();
            let q = search.get_untracked();
            spawn_local(async move {
                match fetch_users(&b, &t, &q).await {
                    Ok(list) => users.set(list),
                    Err(e) => ctx.toast_err(&e),
                }
                if let Ok(inv) = fetch_invitations(&b, &t).await {
                    invites.set(inv);
                }
                if let Ok(vehs) = fetch_admin_vehicles(&b, &t).await {
                    if let Some(first) = vehs.first() {
                        if grant_vehicle_id.get_untracked().is_empty() {
                            grant_vehicle_id.set(first.id.clone());
                        }
                    }
                    vehicles.set(vehs);
                }
            });
        }
    };
    reload();

    let open_user_detail = {
        let base = base.clone();
        let token = token.clone();
        move |u: AdminUserItem| {
            let b = base.clone();
            let t = token.clone();
            let uid = u.id.clone();
            edit_role.set(u.role.clone());
            edit_plan.set(u.plan_tier.clone().unwrap_or_else(|| "free".into()));
            edit_max_vehicles.set(u.max_vehicles.unwrap_or(5).to_string());
            edit_disabled.set(u.is_disabled);
            spawn_local(async move {
                match fetch_user_detail(&b, &t, &uid).await {
                    Ok(d) => selected_detail.set(Some(d)),
                    Err(e) => ctx.toast_err(&e),
                }
            });
        }
    };

    let on_confirm_action = {
        let base = base.clone();
        let token = token.clone();
        let reload = reload.clone();
        Callback::new(move |_| {
            let Some(action) = pending_confirm.get_untracked() else {
                return;
            };
            let b = base.clone();
            let t = token.clone();
            let r = reload.clone();
            spawn_local(async move {
                match action {
                    PendingConfirm::DeleteUser(uid, email) => {
                        match delete_user(&b, &t, &uid).await {
                            Ok(()) => {
                                ctx.toast_ok(format!("Deleted user {email}."));
                                if selected_detail
                                    .get_untracked()
                                    .as_ref()
                                    .is_some_and(|d| d.user.id == uid)
                                {
                                    selected_detail.set(None);
                                }
                                r();
                            }
                            Err(e) => ctx.toast_err(&e),
                        }
                    }
                    PendingConfirm::RevokeAccountInvite(iid, email) => {
                        match revoke_invitation(&b, &t, &iid).await {
                            Ok(()) => {
                                ctx.toast_ok(format!("Revoked invitation for {email}."));
                                r();
                            }
                            Err(e) => ctx.toast_err(&e),
                        }
                    }
                }
            });
        })
    };

    let b_inv = base.clone();
    let t_inv = token.clone();
    let r_inv = reload.clone();

    view! {
        <div>
            <h2>"Users & Quotas"</h2>

            <ConfirmModal
                open=confirm_open
                title=confirm_title
                message=confirm_msg
                confirm_label="Confirm"
                on_confirm=on_confirm_action
            />

            <div class="card row-inline">
                <input
                    type="text"
                    placeholder="Search email..."
                    style="max-width: 300px;"
                    prop:value=move || search.get()
                    on:input=move |ev| set_search(search, event_target_value(&ev))
                />
                <button
                    type="button"
                    class="btn"
                    style="margin-top: 0;"
                    on:click={
                        let reload = reload.clone();
                        move |_| reload()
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
                        {move || {
                            let od = open_user_detail.clone();
                            users.get().into_iter().map(|u| {
                                let u_for_detail = u.clone();
                                let uid_del = u.id.clone();
                                let email_del = u.email.clone();
                                let od2 = od.clone();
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
                                                    type="button"
                                                    class="btn btn-secondary btn-sm"
                                                    on:click=move |_| od2(u_for_detail.clone())
                                                >"Manage"</button>
                                                <button
                                                    type="button"
                                                    class="btn btn-danger btn-sm"
                                                    on:click=move |_| {
                                                        confirm_title.set("Delete User".into());
                                                        confirm_msg.set(format!("Permanently delete user '{}' and their memberships? This cannot be undone.", email_del));
                                                        pending_confirm.set(Some(PendingConfirm::DeleteUser(uid_del.clone(), email_del.clone())));
                                                        confirm_open.set(true);
                                                    }
                                                >"Delete"</button>
                                            </div>
                                        </td>
                                    </tr>
                                }
                            }).collect_view()
                        }}
                    </tbody>
                </table>
            </div>

            {move || selected_detail.get().map(|detail| {
                let uid = detail.user.id.clone();
                let b_save = base.clone();
                let t_save = token.clone();
                let r_save = reload.clone();
                let uid_save = uid.clone();
                let b_grant = base.clone();
                let t_grant = token.clone();
                let uid_grant = uid.clone();
                let b_mem = base.clone();
                let t_mem = token.clone();
                let uid_mem = uid.clone();
                let b_inv_r = base.clone();
                let t_inv_r = token.clone();
                let uid_inv_r = uid.clone();
                view! {
                    <div class="card drawer">
                        <div class="row-inline" style="justify-content: space-between; margin-bottom: 12px;">
                            <h3 style="margin: 0;">{format!("Manage User: {}", detail.user.email)}</h3>
                            <button
                                type="button"
                                class="btn btn-secondary btn-sm"
                                on:click=move |_| selected_detail.set(None)
                            >"Close"</button>
                        </div>

                        <div class="grid-cards">
                            <div>
                                <label>"Role"</label>
                                <select
                                    prop:value=move || edit_role.get()
                                    on:change=move |ev| edit_role.set(event_target_value(&ev))
                                >
                                    <option value="user">"user"</option>
                                    <option value="admin">"admin"</option>
                                    <option value="super_user">"super_user"</option>
                                </select>
                            </div>
                            <div>
                                <label>"Plan Tier"</label>
                                <select
                                    prop:value=move || edit_plan.get()
                                    on:change=move |ev| edit_plan.set(event_target_value(&ev))
                                >
                                    <option value="free">"free"</option>
                                    <option value="pro">"pro"</option>
                                    <option value="fleet">"fleet"</option>
                                    <option value="self_hosted">"self_hosted"</option>
                                </select>
                            </div>
                            <div>
                                <label>"Max Vehicles (1-1000)"</label>
                                <input
                                    type="number"
                                    min="1"
                                    max="1000"
                                    prop:value=move || edit_max_vehicles.get()
                                    on:input=move |ev| edit_max_vehicles.set(event_target_value(&ev))
                                />
                            </div>
                            <div style="display: flex; align-items: end;">
                                <div class="checkbox-row" style="margin: 0 0 8px 0;">
                                    <input
                                        type="checkbox"
                                        prop:checked=move || edit_disabled.get()
                                        on:change=move |ev| edit_disabled.set(event_target_checked(&ev))
                                    />
                                    <span>"Account disabled"</span>
                                </div>
                            </div>
                        </div>

                        <button
                            type="button"
                            class="btn"
                            on:click=move |_| {
                                let max_v = edit_max_vehicles.get_untracked().parse::<i32>().unwrap_or(5);
                                let req = UpdateUserRequest {
                                    role: Some(edit_role.get_untracked()),
                                    is_disabled: Some(edit_disabled.get_untracked()),
                                    plan_tier: Some(edit_plan.get_untracked()),
                                    max_vehicles: Some(max_v),
                                };
                                let b = b_save.clone();
                                let t = t_save.clone();
                                let id = uid_save.clone();
                                let r = r_save.clone();
                                spawn_local(async move {
                                    match update_user(&b, &t, &id, &req).await {
                                        Ok(()) => {
                                            ctx.toast_ok("User profile & quota updated.");
                                            if let Ok(d) = fetch_user_detail(&b, &t, &id).await {
                                                selected_detail.set(Some(d));
                                            }
                                            r();
                                        }
                                        Err(e) => ctx.toast_err(&e),
                                    }
                                });
                            }
                        >"Save User Changes"</button>

                        <h4 style="margin-top: 20px;">"Vehicle Memberships"</h4>
                        <div class="row-inline" style="margin-bottom: 10px;">
                            <select
                                style="max-width: 280px;"
                                prop:value=move || grant_vehicle_id.get()
                                on:change=move |ev| grant_vehicle_id.set(event_target_value(&ev))
                            >
                                {move || vehicles.get().into_iter().map(|v| view! {
                                    <option value=v.id.clone()>{format!("{} ({})", v.display_name, v.model)}</option>
                                }).collect_view()}
                            </select>
                            <select
                                style="max-width: 140px;"
                                prop:value=move || grant_role.get()
                                on:change=move |ev| grant_role.set(event_target_value(&ev))
                            >
                                <option value="viewer">"viewer"</option>
                                <option value="manager">"manager"</option>
                                <option value="owner">"owner"</option>
                            </select>
                            <button
                                type="button"
                                class="btn btn-secondary"
                                style="margin-top: 0;"
                                on:click=move |_| {
                                    let b = b_grant.clone();
                                    let t = t_grant.clone();
                                    let u_id = uid_grant.clone();
                                    let v_id = grant_vehicle_id.get_untracked();
                                    let role = grant_role.get_untracked();
                                    if v_id.is_empty() {
                                        return;
                                    }
                                    spawn_local(async move {
                                        match grant_user_membership(&b, &t, &u_id, &v_id, &role).await {
                                            Ok(_) => {
                                                ctx.toast_ok("Vehicle membership granted.");
                                                if let Ok(d) = fetch_user_detail(&b, &t, &u_id).await {
                                                    selected_detail.set(Some(d));
                                                }
                                            }
                                            Err(e) => ctx.toast_err(&e),
                                        }
                                    });
                                }
                            >"Grant Access"</button>
                        </div>

                        <div class="table-wrap">
                            <table>
                                <thead>
                                    <tr><th>"Vehicle"</th><th>"Role"</th><th>"Actions"</th></tr>
                                </thead>
                                <tbody>
                                    {detail.memberships.into_iter().map(|m| {
                                        let vid = m.vehicle_id.clone();
                                        let b1 = b_mem.clone();
                                        let t1 = t_mem.clone();
                                        let u1 = uid_mem.clone();
                                        let vid1 = vid.clone();
                                        let b2 = b_mem.clone();
                                        let t2 = t_mem.clone();
                                        let u2 = uid_mem.clone();
                                        let vid2 = vid.clone();
                                        let next_role = if m.role == "viewer" { "manager" } else { "viewer" };
                                        view! {
                                            <tr>
                                                <td>{m.display_name.unwrap_or(m.model)}</td>
                                                <td><span class="badge">{m.role.clone()}</span></td>
                                                <td>
                                                    <div class="row-inline">
                                                        <button
                                                            type="button"
                                                            class="btn btn-secondary btn-sm"
                                                            on:click=move |_| {
                                                                let b = b1.clone();
                                                                let t = t1.clone();
                                                                let u = u1.clone();
                                                                let v = vid1.clone();
                                                                spawn_local(async move {
                                                                    match update_user_membership(&b, &t, &u, &v, next_role).await {
                                                                        Ok(()) => {
                                                                            ctx.toast_ok(format!("Updated role to {next_role}."));
                                                                            if let Ok(d) = fetch_user_detail(&b, &t, &u).await {
                                                                                selected_detail.set(Some(d));
                                                                            }
                                                                        }
                                                                        Err(e) => ctx.toast_err(&e),
                                                                    }
                                                                });
                                                            }
                                                        >{format!("Set {next_role}")}</button>
                                                        <button
                                                            type="button"
                                                            class="btn btn-danger btn-sm"
                                                            on:click=move |_| {
                                                                let b = b2.clone();
                                                                let t = t2.clone();
                                                                let u = u2.clone();
                                                                let v = vid2.clone();
                                                                spawn_local(async move {
                                                                    match remove_user_membership(&b, &t, &u, &v).await {
                                                                        Ok(()) => {
                                                                            ctx.toast_ok("Membership removed.");
                                                                            if let Ok(d) = fetch_user_detail(&b, &t, &u).await {
                                                                                selected_detail.set(Some(d));
                                                                            }
                                                                        }
                                                                        Err(e) => ctx.toast_err(&e),
                                                                    }
                                                                });
                                                            }
                                                        >"Remove"</button>
                                                    </div>
                                                </td>
                                            </tr>
                                        }
                                    }).collect_view()}
                                </tbody>
                            </table>
                        </div>

                        {(!detail.invites.is_empty()).then(|| view! {
                            <div style="margin-top: 16px;">
                                <h4>"Pending Vehicle Invites"</h4>
                                <div class="table-wrap">
                                    <table>
                                        <thead><tr><th>"Vehicle"</th><th>"Role"</th><th>"Expires"</th><th>"Action"</th></tr></thead>
                                        <tbody>
                                            {detail.invites.into_iter().map(|vi| {
                                                let iid = vi.id.clone();
                                                let b = b_inv_r.clone();
                                                let t = t_inv_r.clone();
                                                let u = uid_inv_r.clone();
                                                view! {
                                                    <tr>
                                                        <td>{vi.vehicle_name}</td>
                                                        <td><span class="badge">{vi.role}</span></td>
                                                        <td>{vi.expires_at}</td>
                                                        <td>
                                                            <button
                                                                type="button"
                                                                class="btn btn-secondary btn-sm"
                                                                on:click=move |_| {
                                                                    let b2 = b.clone();
                                                                    let t2 = t.clone();
                                                                    let u2 = u.clone();
                                                                    let i2 = iid.clone();
                                                                    spawn_local(async move {
                                                                        match revoke_user_vehicle_invite(&b2, &t2, &u2, &i2).await {
                                                                            Ok(_) => {
                                                                                ctx.toast_ok("Vehicle invite revoked.");
                                                                                if let Ok(d) = fetch_user_detail(&b2, &t2, &u2).await {
                                                                                    selected_detail.set(Some(d));
                                                                                }
                                                                            }
                                                                            Err(e) => ctx.toast_err(&e),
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
                        })}
                    </div>
                }
            })}

            <div class="card">
                <h3 style="margin-top: 0;">"Account Invitations"</h3>
                <div class="grid-cards" style="margin-bottom: 12px;">
                    <div>
                        <label>"Invitee Email"</label>
                        <input
                            type="email"
                            placeholder="invitee@example.com"
                            prop:value=move || invite_email.get()
                            on:input=move |ev| invite_email.set(event_target_value(&ev))
                        />
                    </div>
                    <div>
                        <label>"Attach Vehicle (Optional)"</label>
                        <select
                            prop:value=move || invite_vehicle_id.get()
                            on:change=move |ev| invite_vehicle_id.set(event_target_value(&ev))
                        >
                            <option value="">"None"</option>
                            {move || vehicles.get().into_iter().map(|v| view! {
                                <option value=v.id.clone()>{format!("{} ({})", v.display_name, v.model)}</option>
                            }).collect_view()}
                        </select>
                    </div>
                    <div>
                        <label>"Expires (Days)"</label>
                        <input
                            type="number"
                            min="1"
                            max="30"
                            prop:value=move || invite_days.get()
                            on:input=move |ev| invite_days.set(event_target_value(&ev))
                        />
                    </div>
                    <div>
                        <label>"Auth Methods"</label>
                        <select
                            prop:value=move || invite_auth.get()
                            on:change=move |ev| invite_auth.set(event_target_value(&ev))
                        >
                            <option value="">"Auto (Server Default)"</option>
                            <option value="password">"password"</option>
                            <option value="sso">"sso"</option>
                            <option value="both">"both"</option>
                        </select>
                    </div>
                </div>
                <button
                    type="button"
                    class="btn"
                    style="margin-top: 0; margin-bottom: 14px;"
                    on:click=move |_| {
                        let b = b_inv.clone();
                        let t = t_inv.clone();
                        let r = r_inv.clone();
                        let vid = invite_vehicle_id.get_untracked();
                        let auth_m = invite_auth.get_untracked();
                        let req = CreateInvitationRequest {
                            email: invite_email.get_untracked(),
                            vehicle_ids: (!vid.is_empty()).then(|| vec![vid]),
                            expires_in_days: invite_days.get_untracked().parse::<i32>().ok(),
                            auth_methods: (!auth_m.is_empty()).then_some(auth_m),
                        };
                        spawn_local(async move {
                            match create_invitation(&b, &t, &req).await {
                                Ok(res) => {
                                    let tok = res["activation_token"].as_str().unwrap_or("").to_owned();
                                    if !tok.is_empty() {
                                        last_invite_token.set(Some(tok));
                                    }
                                    ctx.toast_ok("Account invitation created.");
                                    invite_email.set(String::new());
                                    r();
                                }
                                Err(e) => ctx.toast_err(&e),
                            }
                        });
                    }
                >"Create Invite"</button>

                {move || last_invite_token.get().map(|tok| view! {
                    <div class="alert ok row-inline" style="justify-content: space-between;">
                        <span><strong>"Activation Token: "</strong><code>{tok.clone()}</code></span>
                        <CopyButton text=Signal::derive(move || tok.clone()) label="Copy Token" />
                    </div>
                })}

                <div class="table-wrap">
                    <table>
                        <thead>
                            <tr><th>"Email"</th><th>"Auth"</th><th>"Vehicles"</th><th>"Status"</th><th>"Expires"</th><th>"Action"</th></tr>
                        </thead>
                        <tbody>
                            {move || invites.get().into_iter().map(|inv| {
                                let iid = inv.id.clone();
                                let em = inv.invitee_email.clone();
                                let status_label = if inv.accepted_at.is_some() {
                                    "Accepted"
                                } else if inv.revoked_at.is_some() {
                                    "Revoked"
                                } else {
                                    "Pending"
                                };
                                let vehs = if inv.vehicle_names.is_empty() { "-".to_owned() } else { inv.vehicle_names.join(", ") };
                                view! {
                                    <tr>
                                        <td>{inv.invitee_email}</td>
                                        <td>{inv.auth_methods.unwrap_or_else(|| "-".into())}</td>
                                        <td>{vehs}</td>
                                        <td><span class="badge">{status_label}</span></td>
                                        <td>{inv.expires_at}</td>
                                        <td>
                                            <button
                                                type="button"
                                                class="btn btn-secondary btn-sm"
                                                on:click=move |_| {
                                                    confirm_title.set("Revoke Invitation".into());
                                                    confirm_msg.set(format!("Revoke invitation for '{em}'?"));
                                                    pending_confirm.set(Some(PendingConfirm::RevokeAccountInvite(iid.clone(), em.clone())));
                                                    confirm_open.set(true);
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

fn set_search(sig: RwSignal<String>, val: String) {
    sig.set(val);
}
