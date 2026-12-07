//! Platform-independent application state; no networking or credentials yet.
#![forbid(unsafe_code)]

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Screen {
    SignIn,
    Dialogs,
    Settings,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SessionState {
    SignedOut,
    Authorized,
}

/// The Android adapter must only signal authorization after server verification.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct AppState {
    session: SessionState,
    screen: Screen,
}

impl Default for AppState {
    fn default() -> Self {
        Self { session: SessionState::SignedOut, screen: Screen::SignIn }
    }
}

impl AppState {
    pub fn session(&self) -> SessionState { self.session }
    pub fn screen(&self) -> Screen { self.screen }

    pub fn set_session(&mut self, session: SessionState) {
        self.session = session;
        self.screen = match session {
            SessionState::SignedOut => Screen::SignIn,
            SessionState::Authorized => Screen::Dialogs,
        };
    }

    /// Reject screens inappropriate for the current session.
    pub fn navigate(&mut self, screen: Screen) -> bool {
        let allowed = matches!((self.session, screen),
            (SessionState::SignedOut, Screen::SignIn)
            | (SessionState::Authorized, Screen::Dialogs | Screen::Settings));
        if allowed { self.screen = screen; }
        allowed
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn initial_state() {
        let mut state = AppState::default();
        assert_eq!(state.screen(), Screen::SignIn);
        assert!(!state.navigate(Screen::Dialogs));
        assert!(!state.navigate(Screen::Settings));
    }
    #[test]
    fn authorized_navigation_and_logout() {
        let mut state = AppState::default();
        state.set_session(SessionState::Authorized);
        assert_eq!(state.screen(), Screen::Dialogs);
        assert!(state.navigate(Screen::Settings));
        assert!(!state.navigate(Screen::SignIn));
        state.set_session(SessionState::SignedOut);
        assert_eq!(state.screen(), Screen::SignIn);
        assert!(!state.navigate(Screen::Dialogs));
    }
}
