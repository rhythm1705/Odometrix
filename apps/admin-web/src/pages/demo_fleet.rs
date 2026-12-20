use leptos::prelude::*;
use serde_json::json;
use wasm_bindgen_futures::spawn_local;

use crate::{
    api::demo_fleet::{
        demo_fleet_post, fetch_demo_fleet_status, provision_demo_fleet, DemoFleetStatusResponse,
        DemoFleetVehicle,
    },
    components::{AppCtx, CopyButton},
};

#[component]
pub fn DemoFleetView(base: String, token: String) -> impl IntoView {
    let ctx = expect_context::<AppCtx>();
    let status = RwSignal::new(Option::<DemoFleetStatusResponse>::None);
    let busy = RwSignal::new(false);
    let email = RwSignal::new("demo-fleet@odometrix.local".to_owned());
    let password = RwSignal::new("DemoFleet123!".to_owned());

    let reload = {
        let base = base.clone();
        let token = token.clone();
        move || {
            let b = base.clone();
            let t = token.clone();
            spawn_local(async move {
                match fetch_demo_fleet_status(&b, &t).await {
                    Ok(s) => status.set(Some(s)),
                    Err(e) => ctx.toast_err(&e),
                }
            });
        }
    };

    reload();

    let on_provision = {
        let base = base.clone();
        let token = token.clone();
        let reload = reload.clone();
        move |ev: leptos::ev::SubmitEvent| {
            ev.prevent_default();
            let b = base.clone();
            let t = token.clone();
            let em = email.get_untracked();
            let pw = password.get_untracked();
            let reload = reload.clone();
            busy.set(true);
            spawn_local(async move {
                match provision_demo_fleet(&b, &t, &em, &pw).await {
                    Ok(_) => {
                        ctx.toast_ok(format!(
                            "Provisioned demo client user '{em}' with all 7 Rivian, Tesla & Volvo demo vehicles."
                        ));
                        reload();
                    }
                    Err(e) => ctx.toast_err(&e),
                }
                busy.set(false);
            });
        }
    };

    let run_action = {
        let base = base.clone();
        let token = token.clone();
        let reload = reload.clone();
        move |path: String, body: serde_json::Value, msg: &'static str| {
            let b = base.clone();
            let t = token.clone();
            let reload = reload.clone();
            spawn_local(async move {
                match demo_fleet_post(&b, &t, &path, body).await {
                    Ok(_) => {
                        ctx.toast_ok(msg);
                        reload();
                    }
                    Err(e) => ctx.toast_err(&e),
                }
            });
        }
    };

    let base_for_card = base.clone();

    view! {
        <div>
            <div class="card">
                <div style="display: flex; justify-content: space-between; align-items: center; gap: 1rem; flex-wrap: wrap;">
                    <div>
                        <h2 style="margin: 0;">"Demo Fleet & Android Test User"</h2>
                        <p class="stat-label" style="margin: 0.25rem 0 0;">
                            "Provision all 7 simulated vehicles (Rivian R1S/R1T/R2, Tesla Model Y/3, Volvo EX40/XC60 PHEV) to one test account and control their live state."
                        </p>
                    </div>
                    <div style="display: flex; gap: 0.5rem; flex-wrap: wrap;">
                        <button
                            type="button"
                            class="btn btn-secondary"
                            on:click=move |_| reload()
                        >"Refresh"</button>
                        <button
                            type="button"
                            class="btn btn-secondary"
                            on:click={
                                let run_action = run_action.clone();
                                move |_| run_action("/v1/admin/demo-fleet/tick".into(), json!({ "seconds": 60 }), "Stepped simulation +1 min")
                            }
                        >"Step +1m"</button>
                        <button
                            type="button"
                            class="btn btn-secondary"
                            on:click={
                                let run_action = run_action.clone();
                                move |_| run_action("/v1/admin/demo-fleet/tick".into(), json!({ "seconds": 300 }), "Stepped simulation +5 min")
                            }
                        >"Step +5m"</button>
                    </div>
                </div>

                <form on:submit=on_provision style="margin-top: 1rem; display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 0.75rem; align-items: end;">
                    <div>
                        <label>"Demo Client Email"</label>
                        <input
                            type="email"
                            prop:value=move || email.get()
                            on:input=move |ev| email.set(event_target_value(&ev))
                            required
                        />
                    </div>
                    <div>
                        <label>"Demo Client Password"</label>
                        <input
                            type="text"
                            prop:value=move || password.get()
                            on:input=move |ev| password.set(event_target_value(&ev))
                            required
                        />
                    </div>
                    <div>
                        <button class="btn" type="submit" disabled=move || busy.get()>
                            {move || if busy.get() { "Provisioning..." } else { "Provision / Sync Demo Fleet (7 Vehicles)" }}
                        </button>
                    </div>
                </form>

                {move || status.get().map(|s| {
                    let api_url = base_for_card.clone();
                    let em_summary = s.demo_user.as_ref().map(|u| format!("{} ({} vehicles)", u.email, u.enrolled_count)).unwrap_or_else(|| "Not provisioned yet".to_owned());
                    view! {
                        <div style="margin-top: 0.75rem; padding: 0.75rem; border-radius: 0.5rem; background: rgba(255,255,255,0.04); display: flex; gap: 1.5rem; flex-wrap: wrap; font-size: 0.875rem; align-items: center;">
                            <span><strong>"Emulator: "</strong>{if !s.enabled { "Disabled (set OEM_DEV_API_BASE_URL)" } else if s.emulator_reachable { "Online" } else { "Unreachable" }}</span>
                            <span><strong>"Demo User: "</strong>{em_summary}</span>
                            <span class="row-inline">
                                <strong>"Android Server URL: "</strong>
                                <code>{api_url.clone()}</code>
                                <CopyButton text=Signal::derive(move || api_url.clone()) />
                            </span>
                            <span><strong>"Tick: "</strong>{s.tick_seq.unwrap_or(0)}</span>
                        </div>
                    }
                })}
            </div>

            <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(340px, 1fr)); gap: 1rem;">
                {move || status.get().map(|s| s.vehicles.into_iter().map(|v| {
                    let run_action = run_action.clone();
                    view! { <VehicleControlCard vehicle=v run_action=run_action /> }
                }).collect_view())}
            </div>
        </div>
    }
}

#[component]
fn VehicleControlCard<F>(vehicle: DemoFleetVehicle, run_action: F) -> impl IntoView
where
    F: Fn(String, serde_json::Value, &'static str) + Clone + Send + Sync + 'static,
{
    let vin = vehicle.vin.clone();
    let fault_label = vehicle
        .fault
        .get("kind")
        .and_then(|k| k.as_str())
        .unwrap_or("none")
        .to_owned();
    let has_fault = fault_label != "none";

    let scenario_btn = {
        let vin = vin.clone();
        let run_action = run_action.clone();
        move |label: &'static str, scenario: &'static str| {
            let path = format!("/v1/admin/demo-fleet/vehicles/{vin}/scenario");
            let ra = run_action.clone();
            view! {
                <button
                    type="button"
                    class="btn btn-secondary"
                    style="padding: 0.25rem 0.5rem; font-size: 0.75rem;"
                    on:click=move |_| ra(path.clone(), json!({ "scenario": scenario }), "Updated vehicle scenario")
                >{label}</button>
            }
        }
    };

    let soc_btn = {
        let vin = vin.clone();
        let run_action = run_action.clone();
        move |pct: f64| {
            let path = format!("/v1/admin/demo-fleet/vehicles/{vin}/controls");
            let ra = run_action.clone();
            let label = format!("{pct:.0}% SoC");
            view! {
                <button
                    type="button"
                    class="btn btn-secondary"
                    style="padding: 0.25rem 0.5rem; font-size: 0.75rem;"
                    on:click=move |_| ra(path.clone(), json!({ "soc_pct": pct }), "Updated battery SoC")
                >{label}</button>
            }
        }
    };

    let toggle_btn = {
        let vin = vin.clone();
        let run_action = run_action.clone();
        move |label: String, patch: serde_json::Value| {
            let path = format!("/v1/admin/demo-fleet/vehicles/{vin}/controls");
            let ra = run_action.clone();
            view! {
                <button
                    type="button"
                    class="btn btn-secondary"
                    style="padding: 0.25rem 0.5rem; font-size: 0.75rem;"
                    on:click=move |_| ra(path.clone(), patch.clone(), "Updated vehicle control")
                >{label}</button>
            }
        }
    };

    let fault_btn = {
        let vin = vin.clone();
        let run_action = run_action.clone();
        move |label: &'static str, action: &'static str| {
            let path = format!("/v1/admin/demo-fleet/vehicles/{vin}/fault");
            let ra = run_action.clone();
            view! {
                <button
                    type="button"
                    class="btn btn-secondary"
                    style="padding: 0.25rem 0.5rem; font-size: 0.75rem;"
                    on:click=move |_| ra(path.clone(), json!({ "action": action }), "Updated fault state")
                >{label}</button>
            }
        }
    };

    view! {
        <div class="card" style="margin: 0;">
            <div style="display: flex; justify-content: space-between; align-items: start; gap: 0.5rem;">
                <div>
                    <h3 style="margin: 0;">{vehicle.display_name.clone()}</h3>
                    <div class="stat-label">{format!("{} {} • {} • {}", vehicle.year, vehicle.model, vehicle.provider.to_uppercase(), vehicle.vin)}</div>
                </div>
                <span class=if has_fault { "badge err" } else if vehicle.is_online { "badge ok" } else { "badge" }>
                    {if has_fault { fault_label } else { vehicle.scenario.clone() }}
                </span>
            </div>

            <div style="margin: 0.75rem 0; display: grid; grid-template-columns: repeat(3, 1fr); gap: 0.5rem; font-size: 0.85rem;">
                <div><strong>"SoC: "</strong>{format!("{:.1}%", vehicle.soc_pct)}</div>
                <div><strong>"Range: "</strong>{format!("{:.0} mi", vehicle.range_mi)}</div>
                <div><strong>"Power: "</strong>{format!("{:.1} kW", vehicle.power_kw)}</div>
                <div><strong>"Speed: "</strong>{format!("{:.0} mph", vehicle.speed_mph)}</div>
                <div><strong>"Odo: "</strong>{format!("{:.0} mi", vehicle.odometer_mi)}</div>
                <div>
                    {vehicle.fuel_pct.map(|f| format!("Fuel: {f:.0}%")).unwrap_or_else(|| format!("Enroll: {}", if vehicle.odometrix_vehicle_id.is_some() { "Yes" } else { "No" }))}
                </div>
            </div>

            <div style="font-size: 0.75rem; font-weight: 600; margin-bottom: 0.25rem;">"Scenario"</div>
            <div style="display: flex; gap: 0.35rem; flex-wrap: wrap; margin-bottom: 0.6rem;">
                {scenario_btn("Parked", "parked")}
                {scenario_btn("Drive Loop", "drive_loop")}
                {scenario_btn("Charge AC", "charge_ac")}
                {scenario_btn("Charge DC", "charge_dc")}
                {vehicle.has_fuel_tank.then(|| scenario_btn("Refuel", "refuel"))}
                {scenario_btn("Sleep", "sleep")}
            </div>

            <div style="font-size: 0.75rem; font-weight: 600; margin-bottom: 0.25rem;">"Controls"</div>
            <div style="display: flex; gap: 0.35rem; flex-wrap: wrap; margin-bottom: 0.6rem;">
                {soc_btn(20.0)}
                {soc_btn(50.0)}
                {soc_btn(80.0)}
                {soc_btn(100.0)}
                {toggle_btn(if vehicle.doors_locked { "Unlock".into() } else { "Lock".into() }, json!({ "doors_locked": !vehicle.doors_locked }))}
                {toggle_btn(if vehicle.frunk_open { "Close Frunk".into() } else { "Open Frunk".into() }, json!({ "frunk_open": !vehicle.frunk_open }))}
                {vehicle.has_liftgate.then(|| toggle_btn(if vehicle.liftgate_open { "Close Liftgate".into() } else { "Open Liftgate".into() }, json!({ "liftgate_open": !vehicle.liftgate_open })))}
                {vehicle.has_tailgate.then(|| toggle_btn(if vehicle.tailgate_open { "Close Tailgate".into() } else { "Open Tailgate".into() }, json!({ "tailgate_open": !vehicle.tailgate_open })))}
                {toggle_btn(if vehicle.low_tire_pressure { "Normal TPMS".into() } else { "Low TPMS".into() }, json!({ "low_tire_pressure": !vehicle.low_tire_pressure }))}
            </div>

            <div style="font-size: 0.75rem; font-weight: 600; margin-bottom: 0.25rem;">"Fault Injection"</div>
            <div style="display: flex; gap: 0.35rem; flex-wrap: wrap;">
                {fault_btn("429 Rate Limit", "rate_limit")}
                {fault_btn("Expire Token", "expire_token")}
                {fault_btn("Revoke Token", "revoke_token")}
                {fault_btn("Clear Fault", "clear")}
            </div>
        </div>
    }
}
