//! Esperar a que pase algo, en vez de un tiempo fijo.

use std::thread;
use std::time::{Duration, Instant};

/// Espera a que se cumpla `condition`, como mucho `limit`. Devuelve si se cumplió.
///
/// Para afirmar que algo no pasa, `limit` es el tiempo en el que habría pasado: se espera entero.
pub fn wait_until(limit: Duration, condition: impl Fn() -> bool) -> bool {
    let start = Instant::now();
    loop {
        if condition() {
            return true;
        }
        if start.elapsed() >= limit {
            return false;
        }
        thread::sleep(Duration::from_millis(20));
    }
}
