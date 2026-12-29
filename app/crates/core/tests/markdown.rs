#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! El Markdown de las notas frente a las salidas de la app Java.

mod common;

use codebench_core::markdown;
use common::fixtures::fixture;

#[test]
fn el_html_y_las_casillas_son_los_de_java() {
    let cases: serde_json::Value = serde_json::from_str(&fixture("markdown.json")).unwrap();
    for case in cases.as_array().unwrap() {
        let source = case["source"].as_str().unwrap();
        assert_eq!(
            markdown::to_html(source),
            case["html"].as_str().unwrap(),
            "{source:?}"
        );
        let boxes: Vec<(usize, usize)> = (0..source.split('\n').count() + 1)
            .filter_map(|line| Some((line, markdown::task_box_offset(source, line)?)))
            .collect();
        let expected: Vec<(usize, usize)> = case["taskBoxes"]
            .as_array()
            .unwrap()
            .iter()
            .map(|found| {
                let number = |key: &str| found[key].as_u64().unwrap() as usize;
                (number("line"), number("utf16Offset"))
            })
            .collect();
        assert_eq!(boxes, expected, "{source:?}");
    }
}

#[test]
fn nada_del_usuario_llega_sin_escapar() {
    let html = markdown::to_html(
        "<script>x</script> [a](javascript:alert(1)) [b](https://x.test/?q=\"<>)",
    );
    assert!(!html.contains("<script"), "{html}");
    assert!(!html.contains("javascript:"), "{html}");
    assert!(
        html.contains("href=\"https://x.test/?q=&quot;&lt;&gt;\""),
        "{html}"
    );
}

#[test]
fn las_citas_muy_anidadas_se_muestran_como_texto() {
    let html = markdown::to_html(&format!("{}a", "> ".repeat(100)));
    assert_eq!(html.matches("<blockquote>").count(), 16);
}

/// Cada apertura recorría el resto de la línea en busca de su cierre: con este tamaño eran minutos.
#[test]
fn miles_de_marcas_sin_cierre_se_escriben_tal_cual() {
    for mark in ["[", "*a ", "[a]("] {
        let text = mark.repeat(200_000 / mark.len());
        assert_eq!(markdown::to_html(&text), format!("<p>{text}</p>\n"));
    }
}
