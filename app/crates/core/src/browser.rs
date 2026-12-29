//! Abre una dirección en el navegador del usuario.

use std::io;

use crate::wide::to_wide;

/// Solo direcciones web: nada que Windows pueda interpretar como un programa o un archivo.
pub fn is_web_url(url: &str) -> bool {
    let lower = url.to_ascii_lowercase();
    (lower.starts_with("http://") || lower.starts_with("https://"))
        && !url.chars().any(|c| c.is_control() || c == ' ' || c == '"')
}

/// Abre una dirección web en el navegador predeterminado.
///
/// # Errors
/// Si no es una dirección web, o si Windows no la abre; el error lleva entonces su código.
pub fn open(url: &str) -> io::Result<()> {
    use windows_sys::Win32::UI::Shell::ShellExecuteW;
    use windows_sys::Win32::UI::WindowsAndMessaging::SW_SHOWNORMAL;

    if !is_web_url(url) {
        return Err(io::Error::other("solo se abren direcciones http o https"));
    }
    let (verb, target) = (to_wide("open"), to_wide(url));
    // SAFETY: las cadenas terminan en cero y viven hasta que la llamada vuelve.
    let code = unsafe {
        ShellExecuteW(
            std::ptr::null_mut(),
            verb.as_ptr(),
            target.as_ptr(),
            std::ptr::null(),
            std::ptr::null(),
            SW_SHOWNORMAL,
        )
    };
    opened(code as usize)
}

/// `ShellExecuteW` devuelve un falso identificador: por compatibilidad, 32 o menos es un error.
fn opened(code: usize) -> io::Result<()> {
    if code > 32 {
        return Ok(());
    }
    Err(io::Error::other(format!(
        "Windows no abrió la dirección (código {code} de ShellExecuteW)"
    )))
}

#[cfg(test)]
mod tests {
    use super::{is_web_url, opened};

    #[test]
    fn solo_admite_direcciones_web_sin_trucos() {
        assert!(is_web_url("https://leetcode.com/problems/two-sum/"));
        assert!(is_web_url("HTTP://x.test/a?b=1&c=2"));
        for bad in [
            "file:///C:/x.exe",
            "C:\\x.exe",
            "javascript:alert(1)",
            "https://x.test/a b",
            "http://x\n",
            "calc",
        ] {
            assert!(!is_web_url(bad), "{bad}");
        }
    }

    /// 2 es «no se encuentra» y 31, «no hay un programa asociado»: sin el número no se distinguen.
    #[test]
    fn si_windows_no_abre_la_direccion_el_error_dice_el_codigo() {
        for code in [0, 2, 31, 32] {
            let error = opened(code).unwrap_err().to_string();
            assert!(error.contains(&format!("código {code} ")), "{error}");
        }
        assert!(opened(33).is_ok());
    }
}
