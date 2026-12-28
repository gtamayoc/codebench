//! Lectura del portapapeles de Windows. La vista web pediría permiso para hacerlo.

use windows_sys::Win32::System::DataExchange::{CloseClipboard, GetClipboardData, OpenClipboard};
use windows_sys::Win32::System::Memory::{GlobalLock, GlobalSize, GlobalUnlock};
use windows_sys::Win32::System::Ole::CF_UNICODETEXT;

/// `None` si no hay texto o el portapapeles está ocupado.
pub fn read_text() -> Option<String> {
    // SAFETY: el portapapeles se abre y se cierra en esta función; el bloque se lee solo mientras está fijado y sin
    // pasar de su tamaño.
    unsafe {
        if OpenClipboard(std::ptr::null_mut()) == 0 {
            return None;
        }
        let handle = GetClipboardData(u32::from(CF_UNICODETEXT));
        let text = (!handle.is_null())
            .then(|| {
                let data = GlobalLock(handle).cast::<u16>();
                if data.is_null() {
                    return None;
                }
                let limit = GlobalSize(handle) / 2;
                let units = std::slice::from_raw_parts(data, limit);
                let end = units.iter().position(|&unit| unit == 0).unwrap_or(limit);
                let text = String::from_utf16_lossy(&units[..end]);
                GlobalUnlock(handle);
                Some(text)
            })
            .flatten();
        CloseClipboard();
        text
    }
}
