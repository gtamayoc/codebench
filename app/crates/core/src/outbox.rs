//! Salida pendiente de mostrar. Un programa que imprime sin parar no puede inundar la interfaz: se entrega por
//! lotes y, si se acumula más de lo que la consola enseña, se descarta lo más antiguo.

use std::sync::{Mutex, MutexGuard};

use crate::process::Stream;

/// Lo que conserva la consola.
const KEEP: usize = 64 * 1024;

#[derive(Debug, Default)]
pub struct Outbox {
    pending: Mutex<Vec<(Stream, String)>>,
}

impl Outbox {
    pub fn push(&self, stream: Stream, text: &str) {
        let mut pending = self.lock();
        match pending.last_mut() {
            Some((last, buffer)) if *last == stream => buffer.push_str(text),
            _ => pending.push((stream, text.to_owned())),
        }
        let mut total: usize = pending.iter().map(|(_, t)| t.len()).sum();
        if total <= KEEP * 2 {
            return;
        }
        while total > KEEP {
            let excess = total - KEEP;
            let first = &mut pending[0].1;
            if first.len() <= excess {
                total -= first.len();
                pending.remove(0);
            } else {
                let mut cut = excess;
                while !first.is_char_boundary(cut) {
                    cut += 1;
                }
                first.drain(..cut);
                total -= cut;
            }
        }
    }

    pub fn take(&self) -> Vec<(Stream, String)> {
        std::mem::take(&mut self.lock())
    }

    fn lock(&self) -> MutexGuard<'_, Vec<(Stream, String)>> {
        self.pending
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn junta_por_flujo_y_descarta_lo_mas_antiguo() {
        let outbox = Outbox::default();
        outbox.push(Stream::Stdout, "a");
        outbox.push(Stream::Stdout, "b");
        outbox.push(Stream::Stderr, "c");
        assert_eq!(
            outbox.take(),
            [
                (Stream::Stdout, "ab".to_owned()),
                (Stream::Stderr, "c".to_owned())
            ]
        );
        assert!(outbox.take().is_empty());
        outbox.push(Stream::Stderr, "viejo");
        for _ in 0..2_000 {
            outbox.push(Stream::Stdout, &"ñ".repeat(100));
        }
        let batch = outbox.take();
        let total: usize = batch.iter().map(|(_, t)| t.len()).sum();
        assert!(total <= KEEP * 2, "{total}");
        assert_eq!(batch.len(), 1, "lo más antiguo se descarta");
    }
}
