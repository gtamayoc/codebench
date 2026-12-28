//! Abre una dirección en el navegador del usuario.

use std::io;

/// Solo direcciones web: nada que Windows pueda interpretar como un programa o un archivo.
pub fn is_web_url(url: &str) -> bool {
    let lower = url.to_ascii_lowercase();
    (lower.starts_with("http://") || lower.starts_with("https://"))
        && !url.chars().any(|c| c.is_control() || c == ' ' || c == '"')
}

pub fn open(url: &str) -> io::Result<()> {
    use windows_sys::Win32::UI::Shell::ShellExecuteW;
    use windows_sys::Win32::UI::WindowsAndMessaging::SW_SHOWNORMAL;

    if !is_web_url(url) {
        return Err(io::Error::other("solo se abren direcciones http o https"));
    }
    let wide = |text: &str| -> Vec<u16> { text.encode_utf16().chain([0]).collect() };
    let (verb, target) = (wide("open"), wide(url));
    // SAFETY: las cadenas terminan en cero y viven hasta que la llamada vuelve.
    let result = unsafe {
        ShellExecuteW(
            std::ptr::null_mut(),
            verb.as_ptr(),
            target.as_ptr(),
            std::ptr::null(),
            std::ptr::null(),
            SW_SHOWNORMAL,
        )
    };
    // Por compatibilidad, los errores son valores de 32 o menos.
    if result as usize > 32 {
        Ok(())
    } else {
        Err(io::Error::other(
            "no hay un navegador que abra la dirección",
        ))
    }
}

#[cfg(test)]
mod tests {
    use super::is_web_url;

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
}
