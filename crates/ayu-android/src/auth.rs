
use grammers_client::{Client, SignInError};
use grammers_client::client::{LoginToken, PasswordToken};
use grammers_mtsender::SenderPool;
use grammers_session::storages::MemorySession;
use jni::{JNIEnv, objects::{JClass, JString}, sys::jstring};
use std::sync::{Arc, Mutex};
use tokio::runtime::{Builder, Runtime};

enum Phase {
    Phone,
    Code(LoginToken),
    Password(PasswordToken),
    Ready,
}
struct Auth {
    runtime: Runtime,
    client: Client,
    phase: Phase,
}
static AUTH: Mutex<Option<Auth>> = Mutex::new(None);

fn api() -> Option<(i32, &'static str)> {
    let id = option_env!("AYU_TG_API_ID")?.parse::<i32>().ok()?;
    let hash = option_env!("AYU_TG_API_HASH")?;
    (id > 0 && hash.len() == 32 && hash.bytes().all(|b| b.is_ascii_hexdigit())).then_some((id, hash))
}
fn valid_phone(s: &str) -> bool {
    s.starts_with('+') && (8..=16).contains(&s.len())
        && s.as_bytes().get(1).is_some_and(|b| (b'1'..=b'9').contains(b))
        && s[1..].bytes().all(|b| b.is_ascii_digit())
}
fn valid_code(s: &str) -> bool {
    (3..=10).contains(&s.len()) && s.bytes().all(|b| b.is_ascii_digit())
}
impl Auth {
    fn new(id: i32) -> Result<Self, ()> {
        let runtime = Builder::new_current_thread().enable_all().build().map_err(|_| ())?;
        let (client, runner) = {
            let _guard = runtime.enter();
            let SenderPool { runner, handle, .. } = SenderPool::new(Arc::new(MemorySession::default()), id);
            (Client::new(handle), runner)
        };
        runtime.spawn(runner.run());
        Ok(Self { runtime, client, phase: Phase::Phone })
    }
    fn execute(&mut self, action: i32, value: &str, hash: &str) -> String {
        match action {
            1 if matches!(self.phase, Phase::Phone) && valid_phone(value) => {
                match self.runtime.block_on(self.client.request_login_code(value, hash)) {
                    Ok(token) => { self.phase = Phase::Code(token); "code".into() }
                    Err(_) => "phone_error".into(),
                }
            }
            2 if valid_code(value) => {
                let Phase::Code(token) = &self.phase else { return "state_error".into() };
                match self.runtime.block_on(self.client.sign_in(token, value)) {
                    Ok(_) => { self.phase = Phase::Ready; "ready".into() }
                    Err(SignInError::PasswordRequired(token)) => {
                        self.phase = Phase::Password(token); "password".into()
                    }
                    Err(SignInError::SignUpRequired) => { self.phase = Phase::Phone; "signup".into() }
                    Err(SignInError::InvalidCode) => "code_error".into(),
                    Err(_) => "network_error".into(),
                }
            }
            3 if !value.is_empty() && matches!(self.phase, Phase::Password(_)) => {
                let Phase::Password(token) = std::mem::replace(&mut self.phase, Phase::Phone) else { unreachable!() };
                match self.runtime.block_on(self.client.check_password(token, value.as_bytes())) {
                    Ok(_) => { self.phase = Phase::Ready; "ready".into() }
                    Err(SignInError::InvalidPassword(token)) => {
                        self.phase = Phase::Password(token); "password_error".into()
                    }
                    Err(_) => "restart".into(),
                }
            }
            4 if matches!(self.phase, Phase::Ready) => {
                self.runtime.block_on(async {
                    let mut iter = self.client.iter_dialogs();
                    let mut names = Vec::new();
                    for _ in 0..50 {
                        match iter.next().await {
                            Ok(Some(dialog)) => names.push(dialog.peer().name().unwrap_or_default().to_owned()),
                            Ok(None) => break,
                            Err(_) => return "network_error".into(),
                        }
                    }
                    format!("dialogs:{}", serde_json::to_string(&names).unwrap_or_else(|_| "[]".into()))
                })
            }
            5 if matches!(self.phase, Phase::Ready) => {
                if self.runtime.block_on(self.client.sign_out()).is_ok() {
                    self.phase = Phase::Phone;
                    "phone".into()
                } else { "network_error".into() }
            }
            6 if !matches!(self.phase, Phase::Ready) => {
                self.phase = Phase::Phone; "phone".into()
            }
            0 => match self.phase {
                Phase::Phone => "phone",
                Phase::Code(_) => "code",
                Phase::Password(_) => "password",
                Phase::Ready => "ready",
            }.into(),
            _ => "state_error".into(),
        }
    }
}
fn run(action: i32, value: &str) -> String {
    let Some((id, hash)) = api() else { return "unconfigured".into() };
    let Ok(mut auth) = AUTH.lock() else { return "state_error".into() };
    if auth.is_none() {
        let Ok(new) = Auth::new(id) else { return "network_error".into() };
        *auth = Some(new);
    }
    let result = auth.as_mut().unwrap().execute(action, value, hash);
    if action == 5 && result == "phone" { *auth = None; }
    result
}
#[no_mangle]
pub extern "system" fn Java_org_ayugram_rust_preview_MainActivity_nativeAuth(
    mut env: JNIEnv<'_>, _class: JClass<'_>, action: i32, value: JString<'_>,
) -> jstring {
    let Ok(input) = env.get_string(&value) else { return std::ptr::null_mut() };
    let input: String = input.into();
    let result = std::panic::catch_unwind(|| run(action, &input)).unwrap_or_else(|_| "state_error".into());
    env.new_string(result).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn phone_format() {
        assert!(valid_phone("+49123456789"));
        for invalid in ["", "+", "123456789", "+0123456789", "+49 1234567", "+1234567890123456", "+49é123456"] {
            assert!(!valid_phone(invalid));
        }
    }
    #[test]
    fn code_format() {
        assert!(valid_code("12345"));
        assert!(!valid_code("12"));
        assert!(!valid_code("12 34"));
        assert!(!valid_code("１２３４５"));
    }
}
