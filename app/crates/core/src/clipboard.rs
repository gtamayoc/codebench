//! Lectura del portapapeles de Windows. La vista web pediría permiso para hacerlo.

use std::ptr;
use std::slice;

use windows_sys::Win32::System::DataExchange::{CloseClipboard, GetClipboardData, OpenClipboard};
use windows_sys::Win32::System::Memory::{GlobalLock, GlobalSize, GlobalUnlock};
use windows_sys::Win32::System::Ole::CF_UNICODETEXT;

use crate::wide::from_wide;

/// El portapapeles abierto por este hilo. Se cierra al soltarlo: mientras tanto, ningún otro programa puede usarlo.
struct Clipboard;

impl Clipboard {
    /// `None` si lo tiene abierto otro programa.
    fn open() -> Option<Self> {
        // SAFETY: no recibe punteros válidos ni los guarda; «sin ventana» es un valor admitido.
        let opened = unsafe { OpenClipboard(ptr::null_mut()) };
        (opened != 0).then_some(Self)
    }
}

impl Drop for Clipboard {
    fn drop(&mut self) {
        // SAFETY: este valor solo existe si este hilo abrió el portapapeles, y se suelta una vez.
        unsafe { CloseClipboard() };
    }
}

/// `None` si no hay texto o el portapapeles está ocupado.
pub fn read_text() -> Option<String> {
    let _open = Clipboard::open()?;
    // SAFETY: el portapapeles está abierto por este hilo.
    let block = unsafe { GetClipboardData(u32::from(CF_UNICODETEXT)) };
    if block.is_null() {
        return None;
    }
    // SAFETY: el bloque es del portapapeles, que no lo libera mientras está abierto.
    let data = unsafe { GlobalLock(block) }.cast::<u16>();
    if data.is_null() {
        return None;
    }
    // SAFETY: el bloque sigue siendo válido, por lo mismo.
    let units = unsafe { GlobalSize(block) } / size_of::<u16>();
    // SAFETY: `data` apunta al bloque fijado, que mide al menos `units` y nadie cambia con el portapapeles abierto.
    let text = from_wide(unsafe { slice::from_raw_parts(data, units) });
    // SAFETY: el bloque se fijó arriba y `text` ya es una copia.
    unsafe { GlobalUnlock(block) };
    Some(text)
}
