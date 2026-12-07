use std::{fs, path::PathBuf};
#[test]
#[ignore = "requires original APK resources extracted with tools/extract.py"]
fn original_themes() {
    let root = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../../original-assets/assets");
    for name in ["arctic", "bluebubbles", "darkblue", "day", "monet_black", "monet_dark", "monet_light", "night"] {
        let input = fs::read_to_string(root.join(format!("{name}.attheme"))).unwrap();
        let theme = ayu_theme::parse_theme(&input).unwrap_or_else(|e| panic!("{name}: {e:?}"));
        assert!(!theme.is_empty());
    }
}
