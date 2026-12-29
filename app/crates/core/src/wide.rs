//! Texto en UTF-16, como lo piden y lo dan las funciones de Windows.

/// `text` terminado en cero.
pub fn to_wide(text: &str) -> Vec<u16> {
    text.encode_utf16().chain([0]).collect()
}

/// Hasta el primer cero, o entero si no lo hay.
pub fn from_wide(units: &[u16]) -> String {
    let text = units.split(|&unit| unit == 0).next().unwrap_or_default();
    String::from_utf16_lossy(text)
}

#[cfg(test)]
mod tests {
    use super::{from_wide, to_wide};

    #[test]
    fn un_texto_termina_en_cero_y_vuelve_igual() {
        for text in ["", "a", "ñandú €1 😀"] {
            let wide = to_wide(text);
            assert_eq!(wide.last(), Some(&0));
            assert_eq!(from_wide(&wide), text);
        }
    }

    #[test]
    fn se_lee_hasta_el_primer_cero_y_sin_pasar_del_final() {
        let units: Vec<u16> = "hola\0resto".encode_utf16().collect();
        assert_eq!(from_wide(&units), "hola");
        assert_eq!(from_wide(&units[..3]), "hol");
        assert_eq!(from_wide(&[]), "");
        // Medio carácter suelto: se sustituye, no se rechaza todo el texto.
        assert_eq!(from_wide(&[0x61, 0xD83D]), "a\u{FFFD}");
    }
}
