//! Minimal stateless JNI bridge. No credentials or networking are accepted.
use ayu_core::{AppState, Screen};
use std::ffi::c_void;

pub const BRIDGE_VERSION: i32 = 1;

pub fn screen_code(screen: Screen) -> i32 {
    match screen {
        Screen::SignIn => 0,
        Screen::Dialogs => 1,
        Screen::Settings => 2,
    }
}

pub fn initial_screen() -> i32 {
    screen_code(AppState::default().screen())
}

// Both JNI parameters are opaque pointers; neither is dereferenced.
// Java int and JNI jint are signed 32-bit integers.
#[no_mangle]
pub extern "system" fn Java_org_ayugram_rust_preview_MainActivity_nativeBridgeVersion(
    _env: *mut c_void,
    _class: *mut c_void,
) -> i32 {
    BRIDGE_VERSION
}

#[no_mangle]
pub extern "system" fn Java_org_ayugram_rust_preview_MainActivity_nativeInitialScreen(
    _env: *mut c_void,
    _class: *mut c_void,
) -> i32 {
    initial_screen()
}


#[no_mangle]
pub extern "system" fn Java_org_ayugram_rust_preview_MainActivity_nativeMetric(
    _env: *mut c_void, _class: *mut c_void,
    width: i32, height: i32, density: i32, index: i32,
) -> i32 {
    ayu_ui::IntroLayout::new(width, height, density).metric(index)
}
#[no_mangle]
pub extern "system" fn Java_org_ayugram_rust_preview_MainActivity_nativePage(
    _env: *mut c_void, _class: *mut c_void,
    page: i32, dx: i32, dy: i32, density: i32,
) -> i32 {
    ayu_ui::swipe_page(page, dx, dy, density)
}
#[no_mangle]
pub extern "system" fn Java_org_ayugram_rust_preview_MainActivity_nativeColor(
    _env: *mut c_void, _class: *mut c_void, dark: u8, slot: i32,
) -> i32 {
    ayu_ui::color(dark != 0, slot) as i32
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn stable_screen_codes() {
        assert_eq!(screen_code(Screen::SignIn), 0);
        assert_eq!(screen_code(Screen::Dialogs), 1);
        assert_eq!(screen_code(Screen::Settings), 2);
    }
    #[test]
    fn fresh_install_is_signed_out() {
        assert_eq!(initial_screen(), 0);
    }
    #[test]
    fn jni_exports_return_expected_values() {
        let p = std::ptr::null_mut();
        assert_eq!(Java_org_ayugram_rust_preview_MainActivity_nativeBridgeVersion(p, p), 1);
        assert_eq!(Java_org_ayugram_rust_preview_MainActivity_nativeInitialScreen(p, p), 0);
    }
}
