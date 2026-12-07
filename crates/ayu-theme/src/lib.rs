//! Textual built-in AyuGram theme format. Dynamic palette tokens are preserved.
use std::collections::BTreeMap;

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ThemeValue<'a> {
    Argb(u32),
    PaletteToken(&'a str),
}
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ThemeError {
    pub line: usize,
}

/// Last definition wins (pending parity verification).
/// Keys and dynamic tokens borrow the input. Embedded wallpapers are not supported.
pub fn parse_theme(input: &str) -> Result<BTreeMap<&str, ThemeValue<'_>>, ThemeError> {
    let mut result = BTreeMap::new();
    for (i, line) in input.lines().enumerate() {
        let line = line.trim();
        if line.is_empty() || line.starts_with("//") {
            continue;
        }
        let err = || ThemeError { line: i + 1 };
        let (key, value) = line.split_once('=').ok_or_else(err)?;
        let (key, value) = (key.trim(), value.trim());
        if key.is_empty() || value.is_empty() {
            return Err(err());
        }
        let parsed = if let Some(hex) = value.strip_prefix('#') {
            if !hex.bytes().all(|b| b.is_ascii_hexdigit()) {
                return Err(err());
            }
            match hex.len() {
                6 => ThemeValue::Argb(u32::from_str_radix(hex, 16).map_err(|_| err())? | 0xff00_0000),
                8 => ThemeValue::Argb(u32::from_str_radix(hex, 16).map_err(|_| err())?),
                _ => return Err(err()),
            }
        } else if let Ok(n) = value.parse::<i32>() {
            ThemeValue::Argb(n as u32)
        } else if let Ok(n) = value.parse::<u32>() {
            ThemeValue::Argb(n)
        } else if value.bytes().next().is_some_and(|b| b.is_ascii_alphabetic())
            && value.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_')
        {
            ThemeValue::PaletteToken(value)
        } else {
            return Err(err());
        };
        result.insert(key, parsed);
    }
    Ok(result)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn signed_color() {
        assert_eq!(parse_theme("a=-1").unwrap()["a"], ThemeValue::Argb(0xffffffff));
    }
    #[test]
    fn hex_and_alpha() {
        let t = parse_theme("a=#ff229af0\nb=#229af0\nc=0").unwrap();
        assert_eq!(t["a"], t["b"]);
        assert_eq!(t["c"], ThemeValue::Argb(0));
    }
    #[test]
    fn monet() {
        assert_eq!(parse_theme("a=n1_10\nb=mBlack").unwrap()["a"], ThemeValue::PaletteToken("n1_10"));
    }
    #[test]
    fn duplicate() {
        assert_eq!(parse_theme("a=1\na=2").unwrap()["a"], ThemeValue::Argb(2));
    }
    #[test]
    fn malformed() {
        assert_eq!(parse_theme("a=1\nb=#xx").unwrap_err().line, 2);
        assert!(parse_theme("a=#+12345").is_err());
    }
    #[test]
    fn blank_and_crlf() {
        assert_eq!(parse_theme("\r\na=1\r\n").unwrap().len(), 1);
    }
}
