//! Fichas de ejercicio `.codebench.json` (versión 1): exportar, importar, descargar y normalizar enlaces.
//! El trabajo personal (notas, versiones, casos propios) nunca sale de la sesión.

use std::fmt;
use std::fs::File;
use std::io::{self, Read};
use std::path::Path;
use std::time::Duration;

use serde::{Deserialize, Serialize};
use ureq::Agent;
use ureq::tls::{RootCerts, TlsConfig, TlsProvider};
use uuid::Uuid;

use crate::files::write_atomic;
use crate::i18n::{Arg, Texts};
use crate::json::{self, Object, Value};
use crate::judge::{self, FORMAT, Judge, JudgeCase, MAX_TIME_LIMIT_MS, MIN_TIME_LIMIT_MS};
use crate::limits::{self, Limits};
use crate::problem::{self, DataError, Signature, TestCase, optional, required};
use crate::session::Session;
use crate::typed::{self, InputError, java_trim};

/// Una ficha es texto escrito a mano: más que esto no es una ficha.
const MAX_DOWNLOAD: u64 = 4 * 1024 * 1024;
/// Lo más grande que se abre del disco. La app exporta fichas con hasta 64 MB de casos juez (`engine::build`), que al
/// escribirse dentro de otro JSON pueden ocupar el doble: tienen que poder volver a abrirse.
const MAX_FILE: u64 = 128 * 1024 * 1024;

/// Por qué no vale una ficha.
#[derive(Clone, Debug, PartialEq, Eq, thiserror::Error)]
pub enum Error {
    /// No es una ficha, o es de una versión que no se conoce.
    #[error("{}", Texts::new("es").get("leet.fileUnsupported"))]
    Unsupported,
    #[error(transparent)]
    Json(#[from] json::Error),
    #[error(transparent)]
    Data(#[from] DataError),
    /// Sin título.
    #[error("{}", Texts::new("es").get("leet.fileNoTitle"))]
    Title,
    /// Los datos de un ejemplo.
    #[error(transparent)]
    Example(#[from] InputError),
    #[error("Caso juez {number}: {problem}")]
    JudgeCase { number: usize, problem: InputError },
    #[error("judge: timeLimitMs")]
    JudgeTime,
    #[error("judge: cases")]
    NoJudgeCases,
    /// El parámetro cuyos límites no valen.
    #[error("judge: limits ({0})")]
    JudgeLimits(String),
    /// La clave `judge` no tiene la forma esperada: lo que dijo `serde_json`.
    #[error("judge: {0}")]
    Judge(String),
}

impl Error {
    /// Lo que se enseña. De los casos juez mal escritos se dice la clave, igual en todos los idiomas.
    pub fn message(&self, texts: Texts) -> String {
        match self {
            Self::Unsupported => texts.get("leet.fileUnsupported").to_owned(),
            Self::Json(error) => error.message(texts),
            Self::Data(error) => error.message(texts),
            Self::Title => texts.get("leet.fileNoTitle").to_owned(),
            Self::Example(error) => error.message(texts),
            Self::JudgeCase { number, problem } => texts.format(
                "typed.judgeCase",
                &[Arg::Int(*number as i64), Arg::Text(&problem.message(texts))],
            ),
            Self::JudgeTime | Self::NoJudgeCases | Self::JudgeLimits(_) | Self::Judge(_) => {
                self.to_string()
            }
        }
    }
}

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
///
/// # Errors
/// Si los casos juez no se pueden escribir como JSON.
pub fn export_with_judge(session: &Session, judge: &Judge) -> Result<String, Error> {
    let shared = SharedJudge {
        time_limit_ms: judge.time_limit_ms,
        limits: judge.limits.clone(),
        cases: judge.cases.clone(),
    };
    let text = serde_json::to_string(&shared).map_err(|e| Error::Judge(e.to_string()))?;
    let mut map = card(session);
    map.insert("judge", json::parse(&text)?);
    Ok(json::write(&map.into()))
}

fn card(session: &Session) -> Object {
    let mut map = Object::new();
    map.insert("formatVersion", 1);
    map.insert("title", &session.name);
    map.insert("method", &session.method);
    map.insert("language", session.language.name());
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

/// Lee una ficha. La sesión que devuelve es nueva: no se ha guardado. Un ejemplo que no es un dato (`data`) es código
/// que se compilará: quien la abra tiene que enseñarlo y preguntar.
///
/// # Errors
/// Si no es una ficha de la versión 1, o si algún dato, ejemplo o caso juez no vale: se rechaza entera.
pub fn import(text: &str) -> Result<Imported, Error> {
    let value = json::parse(text)?;
    let map = value.as_object().ok_or(Error::Unsupported)?;
    let session = read_card(map)?;
    let judge = map.get("judge").map(|shared| read_judge(shared, &session));
    Ok(Imported {
        judge: judge.transpose()?,
        session,
    })
}

/// Todos los casos tienen que valer: uno mal escrito daría veredictos falsos.
fn read_judge(shared: &Value, session: &Session) -> Result<Judge, Error> {
    let signature = session.signature.as_ref().ok_or(InputError::NoSignature)?;
    let shared: SharedJudge =
        serde_json::from_str(&json::write(shared)).map_err(|e| Error::Judge(e.to_string()))?;
    if !(MIN_TIME_LIMIT_MS..=MAX_TIME_LIMIT_MS).contains(&shared.time_limit_ms) {
        return Err(Error::JudgeTime);
    }
    if shared.cases.is_empty() {
        return Err(Error::NoJudgeCases);
    }
    for (index, case) in shared.cases.iter().enumerate() {
        typed::validate(signature, &case.input, case.expected.as_deref()).map_err(|problem| {
            Error::JudgeCase {
                number: index + 1,
                problem,
            }
        })?;
    }
    let limits = if shared.limits.is_empty() {
        limits::detect(signature, &session.constraints)
    } else {
        limits::validate(&shared.limits, signature)
            .map_err(|invalid| Error::JudgeLimits(invalid.name))?;
        shared.limits
    };
    let fingerprint = judge::fingerprint(signature, &session.constraints)
        .map_err(|e| Error::Judge(e.to_string()))?;
    Ok(Judge {
        format_version: FORMAT,
        time_limit_ms: shared.time_limit_ms,
        limits,
        seed: 0,
        reference: None,
        fingerprint,
        cases: shared.cases,
    })
}

fn read_card(map: &Object) -> Result<Session, Error> {
    let version = match map.get("formatVersion") {
        Some(Value::Int(i)) => *i as f64,
        Some(Value::Float(f)) => *f,
        _ => 0.0,
    };
    if version != 1.0 {
        return Err(Error::Unsupported);
    }
    let title = required(map, "title")?;
    if java_trim(&title).is_empty() {
        return Err(Error::Title);
    }
    let mut session = Session::blank(&title);
    session.method = optional(map, "method", "")?;
    session.language = problem::language(map)?;
    session.statement = optional(map, "statement", "")?;
    session.constraints = optional(map, "constraints", "")?;
    session.origin = optional(map, "origin", "")?;
    // Las notas de una ficha se descartan, pero un tipo inesperado la invalida.
    optional(map, "notes", "")?;
    session.signature = map.get("signature").map(Signature::from_json).transpose()?;
    let examples = map
        .get("examples")
        .and_then(Value::as_array)
        .ok_or(DataError::Field("examples"))?;
    for value in examples {
        let mut case = TestCase::from_json(value)?;
        case.id = Uuid::new_v4().to_string();
        case.example = true;
        if case.data {
            let signature = session.signature.as_ref().ok_or(InputError::NoSignature)?;
            let expected = case.has_expected.then_some(case.expected.as_str());
            typed::validate(signature, &case.input, expected)?;
        }
        session.cases.push(case);
    }
    Ok(session)
}

/// Por qué no se pudo leer una ficha del disco.
#[derive(Debug, thiserror::Error)]
pub enum ReadError {
    #[error("la ficha pasa de {} MB", MAX_FILE / 1024 / 1024)]
    TooLarge,
    #[error(transparent)]
    Io(#[from] io::Error),
}

/// El texto de una ficha del disco, para [`import`].
///
/// # Errors
/// [`ReadError::TooLarge`] si pasa de 128 MB, sin llegar a leerla. Los del sistema de archivos, y también si no es texto
/// UTF-8.
pub fn read(path: &Path) -> Result<String, ReadError> {
    read_up_to(path, MAX_FILE)
}

fn read_up_to(path: &Path, limit: u64) -> Result<String, ReadError> {
    let file = File::open(path)?;
    if file.metadata()?.len() > limit {
        return Err(ReadError::TooLarge);
    }
    Ok(io::read_to_string(file)?)
}

/// Escribe la ficha entera o no la escribe.
///
/// # Errors
/// Los del sistema de archivos al escribir la ficha.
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

/// Por qué un enlace no lleva a un problema de LeetCode.
#[derive(Clone, Copy, Debug, PartialEq, Eq, thiserror::Error)]
pub enum LinkError {
    /// No es una dirección `https` de leetcode.com.
    NotLeetCode,
    /// Es de leetcode.com, pero no de un problema.
    NotAProblem,
}

impl LinkError {
    /// La clave del aviso en `app/i18n`.
    pub fn text_key(self) -> &'static str {
        match self {
            Self::NotLeetCode => "leet.linkNotLeetCode",
            Self::NotAProblem => "leet.linkNotAProblem",
        }
    }
}

/// En español, como el registro.
impl fmt::Display for LinkError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(Texts::new("es").get(self.text_key()))
    }
}

/// `https://leetcode.com/problems/<nombre>/`, sin nada detrás.
///
/// # Errors
/// Si el enlace no es de un problema de leetcode.com.
pub fn canonical_leetcode(url: &str) -> Result<String, LinkError> {
    let (_, path) = https_parts(java_trim(url))
        .filter(|(host, _)| host.eq_ignore_ascii_case("leetcode.com"))
        .ok_or(LinkError::NotLeetCode)?;
    let slug = path.strip_prefix("/problems/").map(|rest| {
        let rest = rest.strip_suffix('/').unwrap_or(rest);
        rest.strip_suffix("/description").unwrap_or(rest)
    });
    let valid = |c: char| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '-';
    match slug {
        Some(slug) if !slug.is_empty() && slug.chars().all(valid) => {
            Ok(format!("https://leetcode.com/problems/{slug}/"))
        }
        _ => Err(LinkError::NotAProblem),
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
    /// Trae ejemplos que son expresiones: se compilarían al ejecutar los casos.
    Code,
    Invalid(Error),
}

/// Descarga una ficha: solo `https`, sin redirecciones, 10 s para conectar y 20 s en total.
/// Bloquea; quien la cancele descarta el resultado.
///
/// # Errors
/// Si la dirección no es `https`, si falla la red, si la respuesta pasa de 4 MB y los de [`read_response`].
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
///
/// # Errors
/// Si el servidor no respondió 200, si devolvió una página HTML, si el texto no es una ficha válida o si trae ejemplos
/// que son código.
pub fn read_response(status: u16, content_type: &str, body: &str) -> Result<Imported, FetchError> {
    if status != 200 {
        return Err(FetchError::Http(status));
    }
    if content_type.contains("text/html") || java_trim(body).starts_with('<') {
        return Err(FetchError::Html);
    }
    let imported = import(body).map_err(|error| match error {
        Error::Unsupported => FetchError::Incompatible,
        error => FetchError::Invalid(error),
    })?;
    if imported.session.cases.iter().any(|case| !case.data) {
        return Err(FetchError::Code);
    }
    Ok(imported)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::judge_cases::{Group, Inputs};
    use crate::testing::Folder;

    #[test]
    fn una_ficha_se_lee_hasta_el_tope_y_ni_un_byte_mas() {
        let folder = Folder::new();
        let file = folder.join("ficha.json");
        std::fs::write(&file, "ñ".repeat(5)).expect("escribir la ficha");
        assert_eq!(read_up_to(&file, 10).expect("cabe"), "ñ".repeat(5));
        assert!(matches!(read_up_to(&file, 9), Err(ReadError::TooLarge)));
        let missing = read(&folder.join("no-existe.json"));
        assert!(matches!(missing, Err(ReadError::Io(_))));
    }

    #[test]
    fn una_ficha_con_casos_juez_grandes_se_vuelve_a_abrir() {
        let folder = Folder::new();
        let file = folder.join("ficha.json");
        let (session, mut judge) = crate::sample::ready("x", crate::i18n::Texts::new("es"));
        let signature = session.signature.as_ref().expect("la de ejemplo la tiene");
        let mut limits = limits::detect(signature, "");
        for limit in &mut limits {
            limit.size = limit.size.map(|_| limits::Range::new(100_000, 100_000));
            limit.value = Some(limits::Range::new(-1_000_000_000, 1_000_000_000));
        }
        let large = Inputs::new(&limits, 1).take(Group::Large, 5);
        judge.cases = large
            .into_iter()
            .map(|input| JudgeCase {
                input: input.text,
                expected: None,
            })
            .collect();
        let text = export_with_judge(&session, &judge).expect("exportar");
        assert!(text.len() as u64 > MAX_DOWNLOAD, "{} bytes", text.len());
        write(&file, &text).expect("escribir la ficha");
        let read = read(&file).expect("la ha escrito la app");
        let imported = import(&read).expect("es la misma ficha").judge;
        assert!(imported.is_some_and(|imported| imported.cases == judge.cases));
    }

    #[test]
    fn un_archivo_enorme_no_se_lee() {
        let folder = Folder::new();
        let file = folder.join("ficha.json");
        let created = File::create(&file).expect("crear el archivo");
        created.set_len(MAX_FILE + 1).expect("darle tamaño");
        assert!(matches!(read(&file), Err(ReadError::TooLarge)));
    }
}
