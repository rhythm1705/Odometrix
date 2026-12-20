use leptos::prelude::*;
use wasm_bindgen_futures::spawn_local;

#[derive(Clone, Copy, PartialEq, Eq)]
#[allow(dead_code)]
pub enum ToastKind {
    Ok,
    Err,
    Info,
}

#[derive(Clone)]
pub struct ToastItem {
    pub id: u64,
    pub kind: ToastKind,
    pub message: String,
}

#[derive(Clone, Copy)]
pub struct AppCtx {
    pub toasts: RwSignal<Vec<ToastItem>>,
    pub next_toast_id: RwSignal<u64>,
    pub on_session_expired: Callback<()>,
}

impl AppCtx {
    pub fn push_toast(&self, kind: ToastKind, message: impl Into<String>) {
        let id = self.next_toast_id.get_untracked() + 1;
        self.next_toast_id.set(id);
        let msg = message.into();
        self.toasts.update(|list| {
            list.push(ToastItem {
                id,
                kind,
                message: msg,
            });
            if list.len() > 5 {
                list.remove(0);
            }
        });
        let toasts = self.toasts;
        spawn_local(async move {
            gloo_timers_sleep_ms(4500).await;
            toasts.update(|list| list.retain(|t| t.id != id));
        });
    }

    pub fn toast_ok(&self, message: impl Into<String>) {
        self.push_toast(ToastKind::Ok, message);
    }

    pub fn toast_err(&self, err: &crate::api::ApiError) {
        if err.is_unauthorized() {
            self.on_session_expired.run(());
            return;
        }
        self.push_toast(ToastKind::Err, err.message.clone());
    }

    pub fn toast_err_msg(&self, message: impl Into<String>) {
        self.push_toast(ToastKind::Err, message);
    }
}

pub async fn gloo_timers_sleep_ms(ms: i32) {
    let promise = js_sys::Promise::new(&mut |resolve, _| {
        if let Some(win) = web_sys::window() {
            let _ = win.set_timeout_with_callback_and_timeout_and_arguments_0(&resolve, ms);
        }
    });
    let _ = wasm_bindgen_futures::JsFuture::from(promise).await;
}

#[component]
pub fn ToastStack(toasts: RwSignal<Vec<ToastItem>>) -> impl IntoView {
    view! {
        <div class="toast-stack" aria-live="polite">
            {move || toasts.get().into_iter().map(|t| {
                let id = t.id;
                let cls = match t.kind {
                    ToastKind::Ok => "toast ok",
                    ToastKind::Err => "toast err",
                    ToastKind::Info => "toast info",
                };
                view! {
                    <div class=cls>
                        <span style="flex: 1;">{t.message}</span>
                        <button
                            type="button"
                            class="toast-close"
                            on:click=move |_| toasts.update(|list| list.retain(|item| item.id != id))
                        >"×"</button>
                    </div>
                }
            }).collect_view()}
        </div>
    }
}

#[component]
pub fn CopyButton(
    #[prop(into)] text: Signal<String>,
    #[prop(default = "Copy")] label: &'static str,
) -> impl IntoView {
    let (copied, set_copied) = signal(false);
    view! {
        <button
            type="button"
            class="btn btn-secondary btn-sm"
            on:click=move |_| {
                let val = text.get_untracked();
                if let Some(win) = web_sys::window() {
                    let clip = win.navigator().clipboard();
                    let _ = clip.write_text(&val);
                    set_copied.set(true);
                    spawn_local(async move {
                        gloo_timers_sleep_ms(1800).await;
                        set_copied.set(false);
                    });
                }
            }
        >
            {move || if copied.get() { "Copied!" } else { label }}
        </button>
    }
}

#[component]
pub fn ConfirmModal(
    open: RwSignal<bool>,
    #[prop(into)] title: Signal<String>,
    #[prop(into)] message: Signal<String>,
    #[prop(default = "Confirm")] confirm_label: &'static str,
    #[prop(default = true)] danger: bool,
    on_confirm: Callback<()>,
) -> impl IntoView {
    view! {
        {move || open.get().then(|| {
            let btn_cls = if danger { "btn btn-danger" } else { "btn" };
            view! {
                <div class="modal-backdrop" on:click=move |_| open.set(false)>
                    <div class="modal" on:click=move |ev| ev.stop_propagation()>
                        <h3 style="margin-top: 0;">{title.get()}</h3>
                        <p class="stat-label" style="text-transform: none; font-size: 0.92rem;">{message.get()}</p>
                        <div class="row-inline" style="justify-content: flex-end; margin-top: 16px;">
                            <button
                                type="button"
                                class="btn btn-secondary"
                                style="margin-top: 0;"
                                on:click=move |_| open.set(false)
                            >"Cancel"</button>
                            <button
                                type="button"
                                class=btn_cls
                                style="margin-top: 0;"
                                on:click=move |_| {
                                    open.set(false);
                                    on_confirm.run(());
                                }
                            >{confirm_label}</button>
                        </div>
                    </div>
                </div>
            }
        })}
    }
}
