//! Aviso del sistema, para cuando no hay ventana donde mostrar un error.

use windows_sys::Win32::UI::WindowsAndMessaging::{MB_ICONERROR, MB_OK, MessageBoxW};

use crate::wide::to_wide;

/// Bloquea hasta que el usuario lo cierra.
pub fn error(title: &str, text: &str) {
    let (title, text) = (to_wide(title), to_wide(text));
    // SAFETY: las cadenas terminan en cero y viven hasta que la llamada vuelve.
    unsafe {
        MessageBoxW(
            std::ptr::null_mut(),
            text.as_ptr(),
            title.as_ptr(),
            MB_OK | MB_ICONERROR,
        );
    }
}
