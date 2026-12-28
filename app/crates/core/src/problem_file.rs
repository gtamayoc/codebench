//! Fichas de ejercicio `.codebench.json` (versión 1): exportar, importar, descargar y normalizar enlaces.
//! El trabajo personal (notas, versiones, casos propios) nunca sale de la sesión.

use std::io::{self, Read};
use std::path::Path;
use std::time::Duration;

use serde::{Deserialize, Serialize};
use ureq::Agent;
use ureq::tls::{RootCerts, TlsConfig, TlsProvider};
use uuid::Uuid;

use crate::files::write_atomic;
use crate::json::{self, Object, Value};
use crate::judge::{self, FORMAT, Judge, JudgeCase, MAX_TIME_LIMIT_MS, MIN_TIME_LIMIT_MS};
use crate::limits::{self, Limits};
use crate::problem::{Signature, TestCase, optional, required};
use crate::session::Session;
use crate::typed::{self, java_trim};

/// Una ficha es texto escrito a mano: más que esto no es una ficha.
const MAX_DOWNLOAD: u64 = 4 * 1024 * 1024;

pub fn export(session: &Session) -> String {
    json::write(&card(session).into())
}

/// Los casos juez de una ficha (clave opcional `judge`). La app Java la ignora.
#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SharedJudge {
    time_limit_ms: u64,
    #[serde(default)]
    limits: Vec<Limits>,
    cases: Vec<JudgeCase>,
}

/// Con sus casos juez, para que quien la reciba pueda enviar. La referencia no se comparte: es la solución.
pub fn export_with_judge(session: &Session, judge: &Judge) -> Result<String, String> {
    let shared = SharedJudge {
        time_limit_ms: judge.time_limit_ms,
        limits: judge.limits.clone(),
        cases: judge.cases.clone(),
    };
    let text = serde_json::to_string(&shared).map_err(|e| e.to_string())?;
    let mut map = card(session);
    map.insert("judge", json::parse(&text).map_err(|e| e.to_string())?);
    Ok(json::write(&map.into()))
}

fn card(session: &Session) -> Object {
    let mut map = Object::new();
    map.insert("formatVersion", 1);
    map.insert("title", &session.name);
    map.insert("method", &session.method);
    map.insert("language", &session.language);
    map.insert("statement", &session.statement);
    map.insert("constraints", &session.constraints);
    map.insert("origin", &session.origin);
    if let Some(signature) = &session.signature {
        map.insert("signature", signature.to_json());
    }
    let examples = session
        .cases
        .iter()
        .filter(|case| case.example)
        .map(|case| {
            let mut example = Object::new();
            for (key, value) in case
                .to_json()
                .as_object()
                .into_iter()
                .flat_map(Object::iter)
            {
                if key != "id" && key != "provenance" {
                    example.insert(key, value.clone());
                }
            }
            Value::from(example)
        });
    map.insert("examples", examples.collect::<Vec<_>>());
    map
}

/// Una ficha leída: la sesión que se creará y, si los trae, sus casos juez.
#[derive(Debug)]
pub struct Imported {
    pub session: Session,
    pub judge: Option<Judge>,
}

pub fn import(text: &str) -> Result<Imported, String> {
    let value = json::parse(text).map_err(|e| e.to_string())?;
    let map = value.as_object().ok_or(UNSUPPORTED)?;
    let session = read_card(map)?;
    let judge = map.get("judge").map(|shared| read_judge(shared, &session));
    Ok(Imported {
        judge: judge.transpose()?,
        session,
    })
}

/// Todos los casos tienen que valer: uno mal escrito daría veredictos falsos.
fn read_judge(shared: &Value, session: &Session) -> Result<Judge, String> {
    let signature = session
        .signature
        .as_ref()
        .ok_or("Complete signature / complete la firma")?;
    let shared: SharedJudge =
        serde_json::from_str(&json::write(shared)).map_err(|e| format!("judge: {e}"))?;
    if !(MIN_TIME_LIMIT_MS..=MAX_TIME_LIMIT_MS).contains(&shared.time_limit_ms) {
        return Err("judge: timeLimitMs".into());
    }
    if shared.cases.is_empty() {
        return Err("judge: cases".into());
    }
    for (index, case) in shared.cases.iter().enumerate() {
        typed::validate(signature, &case.input, case.expected.as_deref())
            .map_err(|error| format!("Judge case / caso juez {}: {error}", index + 1))?;
    }
    let limits = if shared.limits.is_empty() {
        limits::detect(signature, &session.constraints)
    } else {
        limits::validate(&shared.limits, signature)
            .map_err(|invalid| format!("judge: limits ({})", invalid.name))?;
        shared.limits
    };
    Ok(Judge {
        format_version: FORMAT,
        time_limit_ms: shared.time_limit_ms,
        limits,
        seed: 0,
        reference: None,
        fingerprint: judge::fingerprint(signature, &session.constraints),
        cases: shared.cases,
    })
}

fn read_card(map: &Object) -> Result<Session, String> {
    let version = match map.get("formatVersion") {
        Some(Value::Int(i)) => *i as f64,
        Some(Value::Float(f)) => *f,
        _ => 0.0,
    };
    if version != 1.0 {
        return Err(UNSUPPORTED.into());
    }
    let title = required(map, "title")?;
    if java_trim(&title).is_empty() {
        return Err("Title / título".into());
    }
    let mut session = Session::blank(&title);
    session.method = optional(map, "method", "")?;
    session.language = optional(map, "language", "JAVA")?;
    if session.language != "JAVA" && session.language != "KOTLIN" {
        return Err("Language / lenguaje".into());
    }
    session.statement = optional(map, "statement", "")?;
    session.constraints = optional(map, "constraints", "")?;
    session.origin = optional(map, "origin", "")?;
    // Las notas de una ficha se descartan, pero un tipo inesperado la invalida.
    optional(map, "notes", "")?;
    session.signature = map.get("signature").map(Signature::from_json).transpose()?;
    let examples = map
        .get("examples")
        .and_then(Value::as_array)
        .ok_or("examples")?;
    for value in examples {
        let mut case = TestCase::from_json(value)?;
        case.id = Uuid::new_v4().to_string();
        case.example = true;
        if case.data {
            let signature = session
                .signature
                .as_ref()
                .ok_or("Complete signature / complete la firma")?;
            let expected = case.has_expected.then_some(case.expected.as_str());
            typed::validate(signature, &case.input, expected)?;
        }
        session.cases.push(case);
    }
    Ok(session)
}

const UNSUPPORTED: &str = "Unsupported format / formato incompatible";

pub fn write(path: &Path, text: &str) -> io::Result<()> {
    write_atomic(path, text)
}

/// Parte de una URL `https` sin credenciales: host y ruta. `None` si no lo es.
fn https_parts(url: &str) -> Option<(&str, &str)> {
    let forbidden = |c: char| c <= ' ' || "<>\"{}|\\^`".contains(c);
    if url.contains(forbidden) {
        return None;
    }
    let (scheme, rest) = url.split_once("://")?;
    if !scheme.eq_ignore_ascii_case("https") {
        return None;
    }
    let end = rest.find(['/', '?', '#']).unwrap_or(rest.len());
    let (authority, tail) = rest.split_at(end);
    let (host, port) = authority.split_once(':').unwrap_or((authority, ""));
    if host.is_empty() || authority.contains('@') || !port.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    let path = &tail[..tail.find(['?', '#']).unwrap_or(tail.len())];
    Some((host, path))
}

/// `true` si el enlace es de leetcode.com: se normaliza en local, sin ninguna petición.
pub fn is_leetcode(url: &str) -> bool {
    https_parts(java_trim(url)).is_some_and(|(host, _)| host.eq_ignore_ascii_case("leetcode.com"))
}

pub fn canonical_leetcode(url: &str) -> Result<String, String> {
    let (_, path) = https_parts(java_trim(url))
        .filter(|(host, _)| host.eq_ignore_ascii_case("leetcode.com"))
        .ok_or("HTTPS LeetCode problem URL / enlace de problema")?;
    let slug = path.strip_prefix("/problems/").map(|rest| {
        let rest = rest.strip_suffix('/').unwrap_or(rest);
        rest.strip_suffix("/description").unwrap_or(rest)
    });
    let valid = |c: char| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '-';
    match slug {
        Some(slug) if !slug.is_empty() && slug.chars().all(valid) => {
            Ok(format!("https://leetcode.com/problems/{slug}/"))
        }
        _ => Err("Problem URL / enlace de problema".into()),
    }
}

/// Por qué no se pudo cargar una ficha remota.
#[derive(Debug, PartialEq)]
pub enum FetchError {
    InvalidUrl,
    Network(String),
    Http(u16),
    Html,
    TooLarge,
    Incompatible,
    Invalid(String),
}

/// Descarga una ficha: solo `https`, sin redirecciones, 10 s para conectar y 20 s en total.
/// Bloquea; quien la cancele descarta el resultado.
pub fn fetch(url: &str) -> Result<Imported, FetchError> {
    let url = java_trim(url);
    if https_parts(url).is_none() {
        return Err(FetchError::InvalidUrl);
    }
    let agent: Agent = Agent::config_builder()
        .https_only(true)
        .max_redirects(0)
        .http_status_as_error(false)
        .timeout_connect(Some(Duration::from_secs(10)))
        .timeout_global(Some(Duration::from_secs(20)))
        .tls_config(
            TlsConfig::builder()
                .provider(TlsProvider::NativeTls)
                .root_certs(RootCerts::PlatformVerifier)
                .build(),
        )
        .build()
        .into();
    let network = |e: &dyn std::fmt::Display| FetchError::Network(e.to_string());
    let response = agent
        .get(url)
        .header("Accept", "application/json")
        .call()
        .map_err(|e| network(&e))?;
    let status = response.status().as_u16();
    let content_type = response
        .headers()
        .get("Content-Type")
        .and_then(|value| value.to_str().ok())
        .unwrap_or_default()
        .to_owned();
    let mut bytes = Vec::new();
    response
        .into_body()
        .into_reader()
        .take(MAX_DOWNLOAD + 1)
        .read_to_end(&mut bytes)
        .map_err(|e| network(&e))?;
    if bytes.len() as u64 > MAX_DOWNLOAD {
        return Err(FetchError::TooLarge);
    }
    read_response(status, &content_type, &String::from_utf8_lossy(&bytes))
}

/// Qué se hace con la respuesta: solo se lee, no se escribe ni se ejecuta nada.
pub fn read_response(status: u16, content_type: &str, body: &str) -> Result<Imported, FetchError> {
    if status != 200 {
        return Err(FetchError::Http(status));
    }
    if content_type.contains("text/html") || java_trim(body).starts_with('<') {
        return Err(FetchError::Html);
    }
    import(body).map_err(|error| {
        if error == UNSUPPORTED {
            FetchError::Incompatible
        } else {
            FetchError::Invalid(error)
        }
    })
}
