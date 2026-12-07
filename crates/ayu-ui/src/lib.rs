//! Welcome screen geometry ported from upstream IntroActivity and BottomPagesView.
//! Android provides text rasterization/accessibility; Rust owns layout and page decisions.
#![forbid(unsafe_code)]

pub const PAGE_COUNT: i32 = 6;
pub const PAGE_ORDER: [i32; 6] = [1, 2, 3, 5, 4, 6];

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct IntroLayout {
    pub width: i32,
    pub height: i32,
    pub button_width: i32,
    pub button_y: i32,
    pub title_y: i32,
    pub message_y: i32,
    pub dots_y: i32,
    pub art_y: i32,
    pub density_milli: i32,
}

fn dp(value: i32, density_milli: i32) -> i32 {
    ((i64::from(value) * i64::from(density_milli) + 999) / 1000) as i32
}

impl IntroLayout {
    pub fn new(width: i32, height: i32, density_milli: i32) -> Self {
        let d = density_milli.clamp(250, 8000);
        let width = width.clamp(1, 100_000);
        // Scroll on short screens rather than overlap controls.
        let height = height.clamp(dp(500, d), 100_000);
        let quarter = height / 4;
        let art_y = (quarter * 3 - dp(275, d)) / 2;
        let title_y = art_y + dp(150, d) + dp(16, d);
        let message_y = title_y + dp(26, d) + dp(16, d);
        let available = (width - dp(32, d)).max(1);
        let button_width = if available > dp(260, d) {
            dp(320, d).min(available)
        } else {
            available
        };
        Self {
            width, height, button_width,
            button_y: quarter * 3 + (quarter - dp(50, d)) / 2,
            title_y, message_y,
            dots_y: art_y + dp(150, d) + dp(122, d),
            art_y, density_milli: d,
        }
    }

    pub fn metric(&self, index: i32) -> i32 {
        match index {
            0 => self.height, 1 => self.button_width, 2 => self.button_y,
            3 => self.title_y, 4 => self.message_y, 5 => self.dots_y,
            6 => self.art_y, _ => 0,
        }
    }
}

/// Discrete swipe preview; continuous original scroll interpolation is not implemented.
pub fn swipe_page(page: i32, delta_x: i32, delta_y: i32, density_milli: i32) -> i32 {
    let page = page.clamp(0, PAGE_COUNT - 1);
    let threshold = dp(48, density_milli.clamp(250, 8000)).unsigned_abs();
    if delta_x.unsigned_abs() < threshold || delta_x.unsigned_abs() <= delta_y.unsigned_abs() {
        return page;
    }
    (page + if delta_x < 0 { 1 } else { -1 }).clamp(0, PAGE_COUNT - 1)
}

/// ARGB values present in the reference day/night themes, with explicit defaults
/// for omitted keys (those defaults still need exact upstream verification).
pub fn color(dark: bool, slot: i32) -> u32 {
    let colors = if dark {
        [0xff181819, 0xffffffff, 0xff868686, 0xff64b5ef, 0xffffffff, 0xff555555, 0xff2ca5e0, 0xff70bce6]
    } else {
        [0xffffffff, 0xff333333, 0xff757575, 0xff3e96e8, 0xffffffff, 0xffbbbbbb, 0xff2ca5e0, 0xff368de8]
    };
    usize::try_from(slot).ok().and_then(|i| colors.get(i)).copied().unwrap_or(colors[0])
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn original_order() { assert_eq!(PAGE_ORDER, [1, 2, 3, 5, 4, 6]); }
    #[test]
    fn geometry() {
        let l = IntroLayout::new(1080, 2400, 3000);
        assert_eq!(l.art_y, 487);
        assert_eq!(l.title_y, 985);
        assert_eq!(l.message_y, 1111);
        assert_eq!(l.dots_y, 1303);
        assert_eq!(l.button_width, 960);
        assert_eq!(l.button_y, 2025);
    }
    #[test]
    fn small_screen_scrolls() {
        let l = IntroLayout::new(240, 320, 1000);
        assert_eq!(l.height, 500);
        assert_eq!(l.button_width, 208);
        assert!(l.button_y > l.dots_y);
    }
    #[test]
    fn swipe_bounds_and_direction() {
        assert_eq!(swipe_page(0, 200, 0, 1000), 0);
        assert_eq!(swipe_page(0, -200, 0, 1000), 1);
        assert_eq!(swipe_page(5, -200, 0, 1000), 5);
        assert_eq!(swipe_page(2, -15, 0, 1000), 2);
        assert_eq!(swipe_page(2, 60, 120, 1000), 2);
    }
    #[test]
    fn palette() {
        assert_eq!(color(true, 0), 0xff181819);
        assert_eq!(color(false, 1), 0xff333333);
        assert_eq!(color(true, 5), 0xff555555);
        assert_eq!(color(false, 6), 0xff2ca5e0);
    }
}
