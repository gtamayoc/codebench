//! Utilidades de las pruebas de integración, por lo que necesitan: solo disco, los fixtures de Java o un JDK.

#![expect(
    dead_code,
    reason = "cada archivo de pruebas es un programa que compila este módulo entero y usa solo una parte"
)]

pub mod fixtures;
pub mod java;
pub mod temp;
pub mod wait;
