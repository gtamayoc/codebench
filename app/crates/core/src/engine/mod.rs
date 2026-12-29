//! Compila y ejecuta la solución de Leet en procesos aparte: `Run` llama al `main`; las pruebas llaman al método
//! con la entrada de cada caso, un proceso por caso.

pub mod build;
pub mod diagnostics;
pub mod error;
pub mod harness;
pub mod program;
pub mod submit;

use std::fmt::Write as _;
use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::time::Duration;

use serde::Serialize;
use uuid::Uuid;

use self::error::EngineError;
use crate::i18n::{Arg, Texts};
use crate::json::{self, Object, Value};
pub use crate::language::Language;
use crate::log::Log;
use crate::problem::{ParamKind, Signature, TestCase};
use crate::process::{self, Cancel, Spec};
use crate::tools::{Jdk, Kotlinc};
use crate::typed::{self, InputError};

include!(concat!(env!("OUT_DIR"), "/helper.rs"));

pub const RUN_TIMEOUT: Duration = Duration::from_millis(5_000);
const COMPILE_TIMEOUT: Duration = Duration::from_millis(60_000);
const HEAP_LIMIT: &str = "-Xmx256m";
/// Sin esto, Java escribe en la codificación de Windows y se pierden los acentos.
/// La primera pareja vale hasta Java 18 y la segunda desde Java 19.
pub const UTF8_OUTPUT: [&str; 4] = [
    "-Dsun.stdout.encoding=UTF-8",
    "-Dsun.stderr.encoding=UTF-8",
    "-Dstdout.encoding=UTF-8",
    "-Dstderr.encoding=UTF-8",
];
pub(crate) const JAVA_DEFAULT_IMPORTS: &str = "import java.util.*; import java.util.function.*; \
import java.util.stream.*; import java.io.*; import java.math.*; ";

/// Lo que necesita una ejecución: lenguaje y herramientas instaladas.
#[derive(Clone, Copy, Debug)]
pub struct Environment<'a> {
    pub language: Language,
    pub jdk: Option<&'a Jdk>,
    pub kotlinc: Option<&'a Kotlinc>,
    /// JDK 17 o posterior que ejecuta el compilador de Kotlin. Lo elige la app, no el usuario.
    pub kotlin_compiler: Option<&'a Jdk>,
}

/// `-Xjdk-release`: Kotlin compila contra la API y el bytecode del JDK que ejecuta el programa, como `javac` sin
/// `--release`. Se usa la menor de las dos versiones, porque kotlinc no admite un release mayor que su propio JDK.
fn kotlin_release_arg(run: &Jdk, compiler: &Jdk) -> Option<String> {
    let release = run.major().min(compiler.major());
    (release >= 9).then(|| format!("-Xjdk-release={release}"))
}

/// Opción de la JVM que ejecuta kotlinc. JDK 24 avisa en stderr de cada uso de `sun.misc.Unsafe`, que kotlinc usa, y
/// esos avisos llegarían a la salida de compilación. Solo JDK 24 o posterior la conoce: en JDK 17 y 19 la JVM no arranca.
fn kotlin_jvm_arg(compiler: &Jdk) -> Option<&'static str> {
    (compiler.major() >= 24).then_some("--sun-misc-unsafe-memory-access=allow")
}

#[cfg(test)]
mod tests {
    use super::*;

    fn jdk(version: &str) -> Jdk {
        Jdk {
            home: std::path::PathBuf::from(format!("C:/jdk-{version}")),
            version: version.to_owned(),
        }
    }

    #[test]
    fn kotlin_release_follows_the_older_of_run_and_compiler() {
        let compiler = jdk("17.0.7");
        assert_eq!(
            kotlin_release_arg(&jdk("11.0.29"), &compiler).as_deref(),
            Some("-Xjdk-release=11")
        );
        assert_eq!(
            kotlin_release_arg(&jdk("24.0.1"), &compiler).as_deref(),
            Some("-Xjdk-release=17")
        );
    }

    #[test]
    fn kotlin_release_is_omitted_before_java_9() {
        assert_eq!(kotlin_release_arg(&jdk("1.8.0_351"), &jdk("17.0.7")), None);
    }

    #[test]
    fn unsafe_option_is_passed_only_to_jdk_24_or_later() {
        assert_eq!(
            kotlin_jvm_arg(&jdk("24.0.1")),
            Some("--sun-misc-unsafe-memory-access=allow")
        );
        assert_eq!(kotlin_jvm_arg(&jdk("17.0.7")), None);
        assert_eq!(kotlin_jvm_arg(&jdk("19.0.2")), None);
    }
}

impl Environment<'_> {
    /// El JDK que ejecuta el programa, el que ejecuta el compilador y `kotlinc` en Kotlin, o qué falta.
    fn resolve(&self, texts: Texts) -> Result<(&Jdk, &Jdk, Option<&Kotlinc>), String> {
        let jdk = self
            .jdk
            .ok_or_else(|| texts.get("engine.noJdk").to_owned())?;
        if !Jdk::is_jdk(&jdk.home) {
            let home = jdk.home.to_string_lossy();
            return Err(texts.format("engine.invalidJdk", &[Arg::Text(&home)]));
        }
        match (self.language, self.kotlinc) {
            (Language::Java, _) => Ok((jdk, jdk, None)),
            (Language::Kotlin, None) => Err(texts.get("engine.noKotlinc").to_owned()),
            (Language::Kotlin, Some(kotlinc)) => {
                let compiler = self
                    .kotlin_compiler
                    .ok_or_else(|| texts.get("engine.noKotlinJdk").to_owned())?;
                if !Jdk::is_jdk(&compiler.home) {
                    let home = compiler.home.to_string_lossy();
                    return Err(texts.format("engine.invalidJdk", &[Arg::Text(&home)]));
                }
                Ok((jdk, compiler, Some(kotlinc)))
            }
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Status {
    Ok,
    CompileError,
    RuntimeError,
    Timeout,
    Stopped,
    InternalError,
}

/// Medido dentro de la JVM; -1 es «no disponible».
#[derive(Clone, Debug, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Metrics {
    pub elapsed_nanos: i64,
    pub thread_cpu_nanos: i64,
    pub process_cpu_nanos: i64,
    pub heap_used_bytes: i64,
    pub heap_max_bytes: i64,
    pub jvm_used_bytes: i64,
}

impl Metrics {
    pub const NONE: Metrics = Metrics {
        elapsed_nanos: -1,
        thread_cpu_nanos: -1,
        process_cpu_nanos: -1,
        heap_used_bytes: -1,
        heap_max_bytes: -1,
        jvm_used_bytes: -1,
    };

    /// `metrics.txt` es `clave=valor`; si falta o está incompleto, no hay métricas.
    fn read(file: &Path) -> Self {
        let Ok(text) = fs::read_to_string(file) else {
            return Self::NONE;
        };
        let mut metrics = Self::NONE;
        let mut complete = false;
        for line in text.lines() {
            let Some((key, value)) = line.split_once('=') else {
                continue;
            };
            let Ok(value) = value.trim().parse() else {
                return Self::NONE;
            };
            match key.trim() {
                "elapsed" => {
                    metrics.elapsed_nanos = value;
                    complete = true;
                }
                "cpu" => metrics.thread_cpu_nanos = value,
                "processCpu" => metrics.process_cpu_nanos = value,
                "heapUsed" => metrics.heap_used_bytes = value,
                "heapMax" => metrics.heap_max_bytes = value,
                "jvmUsed" => metrics.jvm_used_bytes = value,
                _ => {}
            }
        }
        if complete { metrics } else { Self::NONE }
    }
}

/// Resultado de `Run`. Los tiempos van en nanosegundos: `run` es solo el código del usuario y `jvm` el arranque
/// y cierre de la máquina virtual.
#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Execution {
    pub status: Status,
    pub compile_output: String,
    pub diagnostics: Vec<diagnostics::Diagnostic>,
    pub stdout: String,
    pub stderr: String,
    pub exit_code: i32,
    pub compile_nanos: u64,
    pub run_nanos: u64,
    pub jvm_nanos: u64,
    pub message: String,
    pub metrics: Metrics,
}

impl Execution {
    fn new(status: Status, message: impl Into<String>) -> Self {
        Self {
            status,
            compile_output: String::new(),
            diagnostics: Vec::new(),
            stdout: String::new(),
            stderr: String::new(),
            exit_code: -1,
            compile_nanos: 0,
            run_nanos: 0,
            jvm_nanos: 0,
            message: message.into(),
            metrics: Metrics::NONE,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum CaseStatus {
    Passed,
    Failed,
    Error,
    Timeout,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CaseResult {
    pub index: usize,
    pub status: CaseStatus,
    pub actual: String,
    /// Solo la llamada al método.
    pub run_nanos: u64,
    /// -1 si no se midió.
    pub heap_used_bytes: i64,
    pub message: String,
    /// Lo que imprimió la solución en este caso.
    pub stdout: String,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TestReport {
    pub compiled: bool,
    pub compile_output: String,
    pub diagnostics: Vec<diagnostics::Diagnostic>,
    pub results: Vec<CaseResult>,
}

#[derive(Clone, Copy, Debug)]
pub enum Progress<'a> {
    Started(usize),
    Finished(&'a CaseResult),
}

/// Qué se prueba: la clase, el método, su firma (para los casos tipados) y los casos.
#[derive(Clone, Debug)]
pub struct Suite<'a> {
    pub source: &'a str,
    pub class_name: &'a str,
    pub method: &'a str,
    pub signature: Option<&'a Signature>,
    pub cases: &'a [TestCase],
}

/// Carpeta temporal de una ejecución; se borra al soltarla.
struct Workdir {
    path: PathBuf,
    log: Log,
}

impl Workdir {
    fn write(&self, name: &str, content: &[u8]) -> io::Result<PathBuf> {
        let file = self.path.join(name);
        if let Some(folder) = file.parent() {
            fs::create_dir_all(folder)?;
        }
        fs::write(&file, content)?;
        Ok(file)
    }
}

impl Drop for Workdir {
    fn drop(&mut self) {
        let mut attempts = 5;
        while let Err(error) = fs::remove_dir_all(&self.path) {
            attempts -= 1;
            if !self.path.exists() {
                return;
            }
            if attempts == 0 {
                let message = format!("No se pudo borrar {}", self.path.display());
                return self.log.error(&message, error);
            }
            // Windows puede tardar un instante en soltar los archivos de un proceso recién cerrado.
            std::thread::sleep(Duration::from_millis(100));
        }
    }
}

#[derive(Clone, Debug)]
pub struct Engine {
    runs_root: PathBuf,
    texts: Texts,
    log: Log,
}

/// Si el código declara un paquete, por qué no se admite.
pub(crate) fn declares_package(source: &str) -> bool {
    source
        .trim_start_matches(|c| u16::try_from(u32::from(c)).is_ok_and(json::is_java_whitespace))
        .starts_with("package ")
}

/// El texto que se compila. En Java los imports van en la línea 1, sin desplazar los números de línea.
pub fn prepare(source: &str, language: Language) -> String {
    match language {
        Language::Java => format!("{JAVA_DEFAULT_IMPORTS}{source}"),
        Language::Kotlin => source.to_owned(),
    }
}

/// Las clases `ListNode` y `TreeNode` que pida la firma y el código no defina ya.
pub fn node_sources(suite: &Suite, language: Language) -> String {
    match suite.signature {
        Some(signature) if suite.cases.iter().any(|case| case.data) => {
            node_classes(suite.source, signature, language)
        }
        _ => String::new(),
    }
}

fn node_classes(source: &str, signature: &Signature, language: Language) -> String {
    // Escribir en un `String` no falla.
    let mut out = String::new();
    for node in [ParamKind::ListNode, ParamKind::TreeNode] {
        let used = signature.types.contains(&node) || signature.returns == Some(node);
        if !used || defines_class(source, node.name()) {
            continue;
        }
        let list = node == ParamKind::ListNode;
        match language {
            Language::Java => {
                let members = if list { " next;" } else { " left, right;" };
                let _ = writeln!(
                    out,
                    "\nclass {node} {{ public int val; public {node}{members} public {node}(int val) {{ this.val = val; }} }}"
                );
            }
            Language::Kotlin => {
                let _ = writeln!(out, "\nclass {node}(@JvmField var `val`: Int) {{");
                let members: &[&str] = if list { &["next"] } else { &["left", "right"] };
                for member in members {
                    let _ = writeln!(out, "@JvmField var {member}: {node}? = null");
                }
                out += "}\n";
            }
        }
    }
    out
}

/// `\bclass\s+Nombre\b`
fn defines_class(source: &str, name: &str) -> bool {
    let word = |c: char| c.is_ascii_alphanumeric() || c == '_';
    source.match_indices("class").any(|(start, _)| {
        let after = &source[start + 5..];
        let rest = after.trim_start_matches([' ', '\t', '\n', '\r', '\u{b}', '\u{c}']);
        !source[..start].chars().next_back().is_some_and(word)
            && rest.len() < after.len()
            && rest
                .strip_prefix(name)
                .is_some_and(|tail| !tail.chars().next().is_some_and(word))
    })
}

/// El contenido del `case-N.json` que lee el ayudante Java.
pub fn case_file(suite: &Suite, signature: &Signature, arguments: Vec<Value>) -> String {
    let mut data = Object::new();
    data.insert("class", suite.class_name);
    data.insert("method", suite.method);
    data.insert("signature", signature.to_json());
    data.insert("arguments", arguments);
    json::write(&data.into())
}

/// El nombre se escribe en el código que se genera y en nombres de archivo. La regla de Java sirve para Kotlin: lo que
/// acepta de más, `$`, no abre ni cierra nada; como mucho, no compila.
fn check_class_name(name: &str) -> Result<(), EngineError> {
    if is_java_identifier(name) {
        Ok(())
    } else {
        Err(EngineError::ClassName(name.to_owned()))
    }
}

fn is_java_identifier(name: &str) -> bool {
    let start = |c: char| c.is_ascii_alphabetic() || c == '_' || c == '$';
    name.starts_with(start) && name.chars().all(|c| start(c) || c.is_ascii_digit())
}

fn classpath(entries: &[&Path]) -> String {
    entries
        .iter()
        .map(|p| p.to_string_lossy())
        .collect::<Vec<_>>()
        .join(";")
}

impl Engine {
    pub fn new(runs_root: impl Into<PathBuf>, texts: Texts, log: Log) -> Self {
        Self {
            runs_root: runs_root.into(),
            texts,
            log,
        }
    }

    pub fn texts(&self) -> Texts {
        self.texts
    }

    fn workdir(&self, prefix: &str) -> io::Result<Workdir> {
        let name = format!("{prefix}-{}", Uuid::new_v4().simple());
        let path = std::path::absolute(&self.runs_root)?.join(name);
        fs::create_dir_all(&path)?;
        Ok(Workdir {
            path,
            log: self.log.clone(),
        })
    }

    fn package_error(&self, source: &str) -> Option<String> {
        declares_package(source).then(|| format!("{}\n", self.texts.get("engine.package")))
    }

    /// Una pista si el error viene del arnés.
    fn with_harness_hint(&self, mut messages: String) -> String {
        if messages.contains(&format!("{}.", harness::CLASS)) {
            messages += self.texts.get("engine.harnessHint");
        }
        messages
    }

    /// Lo que se enseña de un fallo. Si es de la app, queda además en el registro.
    pub fn explain(&self, error: &EngineError) -> String {
        if !error.is_about_data() {
            self.log.error("El motor no pudo terminar", error);
        }
        error.message(self.texts)
    }

    /// Compila `source` como `class_name` y llama a su `main`. Los fallos van en el resultado.
    pub fn run(
        &self,
        source: &str,
        class_name: &str,
        timeout: Duration,
        env: Environment,
        cancel: &Cancel,
    ) -> Execution {
        let compile_error = |output: String, nanos: u64, file: &str| {
            let mut execution =
                Execution::new(Status::CompileError, self.texts.get("status.compileError"));
            execution.diagnostics = diagnostics::errors_for(&output, file);
            execution.compile_output = output;
            execution.compile_nanos = nanos;
            execution
        };
        let file_name = format!("{class_name}{}", env.language.extension());
        if let Some(problem) = self.package_error(source) {
            return compile_error(problem, 0, &file_name);
        }
        let (jdk, compiler, kotlinc) = match env.resolve(self.texts) {
            Ok(tools) => tools,
            Err(problem) => return compile_error(problem, 0, &file_name),
        };
        let attempt = || -> Result<Execution, EngineError> {
            check_class_name(class_name)?;
            let dir = self.workdir("exec")?;
            let kotlin = env.language == Language::Kotlin;
            let harness_name = format!("{}{}", harness::CLASS, env.language.extension());
            let sources = [
                dir.write(&file_name, prepare(source, env.language).as_bytes())?,
                dir.write(
                    &harness_name,
                    harness::run_source(kotlin, class_name).as_bytes(),
                )?,
            ];
            let (ok, messages, compile_nanos) =
                self.compile(compiler, jdk, kotlinc, &dir.path, &sources, cancel)?;
            if cancel.is_cancelled() {
                return Ok(Execution::new(
                    Status::Stopped,
                    self.texts.get("engine.interrupted"),
                ));
            }
            if !ok {
                return Ok(compile_error(
                    self.with_harness_hint(messages),
                    compile_nanos,
                    &file_name,
                ));
            }
            let classes = match kotlinc {
                Some(kotlinc) => classpath(&[&dir.path, &kotlinc.stdlib_jar]),
                None => classpath(&[&dir.path]),
            };
            let spec = Spec::new(jdk.javaw(), &dir.path, timeout)
                .args([HEAP_LIMIT])
                .args(UTF8_OUTPUT)
                .args(["-cp", &classes, harness::CLASS]);
            let output = self.spawn(spec, cancel)?;
            let mut execution = Execution::new(Status::Ok, "");
            execution.compile_output = messages;
            execution.compile_nanos = compile_nanos;
            execution.stdout = output.stdout;
            execution.stderr = output.stderr;
            execution.exit_code = output.exit_code;
            if output.cancelled {
                execution.status = Status::Stopped;
                execution.message = self.texts.get("engine.interrupted").into();
            } else if output.timed_out {
                execution.status = Status::Timeout;
                execution.run_nanos = output.nanos;
                execution.message = self
                    .texts
                    .format("engine.timeout", &[Arg::Int(timeout.as_millis() as i64)]);
            } else {
                execution.metrics = Metrics::read(&dir.path.join(harness::METRICS_FILE));
                let inside = u64::try_from(execution.metrics.elapsed_nanos).ok();
                execution.run_nanos = inside.unwrap_or(output.nanos);
                execution.jvm_nanos =
                    inside.map_or(0, |inside| output.nanos.saturating_sub(inside));
                let note = if inside.is_some() {
                    ""
                } else {
                    self.texts.get("engine.totalTime")
                };
                execution.message = if output.exit_code == 0 {
                    self.texts.format("engine.ok", &[Arg::Text(note)])
                } else {
                    execution.status = Status::RuntimeError;
                    let code = Arg::Int(output.exit_code.into());
                    self.texts
                        .format("engine.runtimeError", &[code, Arg::Text(note)])
                };
            }
            Ok(execution)
        };
        attempt()
            .unwrap_or_else(|error| Execution::new(Status::InternalError, self.explain(&error)))
    }

    /// Compila una vez y ejecuta los casos, cada uno en su proceso. Al cancelar no empieza los siguientes.
    pub fn run_all(
        &self,
        suite: &Suite,
        timeout: Duration,
        env: Environment,
        cancel: &Cancel,
        mut progress: impl FnMut(Progress),
    ) -> TestReport {
        let file_name = format!("{}{}", suite.class_name, env.language.extension());
        let failed = |output: String| TestReport {
            compiled: false,
            diagnostics: diagnostics::errors_for(&output, &file_name),
            compile_output: output,
            results: Vec::new(),
        };
        if let Some(problem) = self.package_error(suite.source) {
            return failed(problem);
        }
        if !is_java_identifier(suite.method) {
            let message = self
                .texts
                .format("engine.invalidMethod", &[Arg::Text(suite.method)]);
            return failed(format!("{message}\n"));
        }
        if suite.cases.is_empty() {
            return failed(format!("{}\n", self.texts.get("engine.noCases")));
        }
        let (jdk, compiler, kotlinc) = match env.resolve(self.texts) {
            Ok(tools) => tools,
            Err(problem) => return failed(problem),
        };
        // Los datos tipados se comprueban antes de compilar nada. Un error aquí es de quien escribió
        // el caso, no de la app: se muestra tal cual, sin el prefijo de error interno.
        let typed_inputs = || -> Result<_, InputError> {
            let mut arguments = Vec::new();
            for (i, case) in suite.cases.iter().enumerate().filter(|(_, c)| c.data) {
                let signature = suite.signature.ok_or(InputError::NoSignature)?;
                let expected = case.has_expected.then_some(case.expected.as_str());
                typed::validate(signature, &case.input, expected)?;
                arguments.push((i, signature, typed::arguments(signature, &case.input)?));
            }
            Ok(arguments)
        };
        let arguments = match typed_inputs() {
            Ok(arguments) => arguments,
            Err(error) => return failed(format!("{}\n", error.message(self.texts))),
        };
        let attempt = || -> Result<TestReport, EngineError> {
            check_class_name(suite.class_name)?;
            let dir = self.workdir("tests")?;
            let kotlin = env.language == Language::Kotlin;
            let code = prepare(suite.source, env.language) + &node_sources(suite, env.language);
            for (i, signature, values) in arguments {
                let content = case_file(suite, signature, values);
                dir.write(&format!("case-{i}.json"), content.as_bytes())?;
            }
            let inputs: Vec<Option<&str>> = suite
                .cases
                .iter()
                .map(|case| (!case.data).then_some(case.input.as_str()))
                .collect();
            let harness_name = format!("{}{}", harness::CLASS, env.language.extension());
            let harness_source =
                harness::test_source(kotlin, suite.class_name, suite.method, &inputs);
            let sources = [
                dir.write(&file_name, code.as_bytes())?,
                dir.write(&harness_name, harness_source.as_bytes())?,
            ];
            let (ok, messages, _) =
                self.compile(compiler, jdk, kotlinc, &dir.path, &sources, cancel)?;
            if cancel.is_cancelled() {
                return Ok(failed(format!(
                    "{}\n",
                    self.texts.get("engine.interrupted")
                )));
            }
            if !ok {
                return Ok(failed(self.with_harness_hint(messages)));
            }
            for (name, bytes) in HELPER_CLASSES {
                dir.write(&format!("helper/{name}"), bytes)?;
            }
            let mut results = Vec::new();
            for (index, case) in suite.cases.iter().enumerate() {
                if cancel.is_cancelled() {
                    break;
                }
                progress(Progress::Started(index));
                let result = self.run_case(
                    jdk,
                    kotlinc,
                    &dir.path,
                    index,
                    case,
                    suite.signature,
                    timeout,
                    cancel,
                )?;
                progress(Progress::Finished(&result));
                results.push(result);
            }
            Ok(TestReport {
                compiled: true,
                diagnostics: diagnostics::errors_for(&messages, &file_name),
                compile_output: messages,
                results,
            })
        };
        attempt().unwrap_or_else(|error| failed(format!("{}\n", self.explain(&error))))
    }

    #[expect(
        clippy::too_many_arguments,
        reason = "run_case recibe el JDK, el compilador, la carpeta, el caso, la firma, el tiempo y la cancelación, que llegan de sitios distintos"
    )]
    fn run_case(
        &self,
        jdk: &Jdk,
        kotlinc: Option<&Kotlinc>,
        dir: &Path,
        index: usize,
        case: &TestCase,
        signature: Option<&Signature>,
        timeout: Duration,
        cancel: &Cancel,
    ) -> io::Result<CaseResult> {
        let result = |status, message: String| CaseResult {
            index,
            status,
            actual: String::new(),
            run_nanos: 0,
            heap_used_bytes: -1,
            message,
            stdout: String::new(),
        };
        let result_file = dir.join(harness::RESULT_FILE);
        if result_file.exists() {
            fs::remove_file(&result_file)?;
        }
        let helper = dir.join("helper");
        let mut classes = vec![dir];
        if let Some(kotlinc) = kotlinc {
            classes.push(&kotlinc.stdlib_jar);
        }
        let mut spec = Spec::new(jdk.javaw(), dir, timeout)
            .args([HEAP_LIMIT])
            .args(UTF8_OUTPUT);
        spec = if case.data {
            classes.push(&helper);
            let file = format!("case-{index}.json");
            spec.args([
                "-cp",
                &classpath(&classes),
                "codebench.engine.TypedRuntime",
                &file,
            ])
        } else {
            let index = index.to_string();
            spec.args(["-cp", &classpath(&classes), harness::CLASS, &index])
        };
        let output = self.spawn(spec, cancel)?;
        let stdout = output.stdout.clone();
        let result = |status, message| CaseResult {
            stdout: stdout.clone(),
            ..result(status, message)
        };
        if output.cancelled {
            return Ok(result(
                CaseStatus::Error,
                self.texts.get("engine.interrupted").into(),
            ));
        }
        if output.timed_out {
            let millis = Arg::Int(timeout.as_millis() as i64);
            return Ok(result(
                CaseStatus::Timeout,
                self.texts.format("engine.timeout", &[millis]),
            ));
        }
        if output.exit_code != 0 {
            let first = output
                .stderr
                .lines()
                .map(str::trim)
                .find(|line| !line.is_empty());
            let message = first.unwrap_or_else(|| self.texts.get("engine.unknownError"));
            return Ok(result(CaseStatus::Error, message.to_owned()));
        }
        if !result_file.is_file() {
            return Ok(result(
                CaseStatus::Error,
                self.texts.get("engine.noResult").into(),
            ));
        }
        let text = String::from_utf8_lossy(&fs::read(&result_file)?).into_owned();
        let judged = judge(index, case, signature, &text);
        Ok(judged.map_or_else(
            || {
                let message = self.texts.get("engine.unreadable").into();
                result(CaseStatus::Error, message)
            },
            |found| CaseResult {
                stdout: stdout.clone(),
                ..found
            },
        ))
    }

    /// Éxito, mensajes (sin la ruta temporal) y tiempo.
    fn compile(
        &self,
        compiler: &Jdk,
        run: &Jdk,
        kotlinc: Option<&Kotlinc>,
        dir: &Path,
        sources: &[PathBuf],
        cancel: &Cancel,
    ) -> io::Result<(bool, String, u64)> {
        // Los mensajes citan el código: sin esto los acentos salían dañados.
        let mut spec = Spec::new(compiler.javaw(), dir, COMPILE_TIMEOUT)
            .args(["-Dfile.encoding=UTF-8"])
            .args(UTF8_OUTPUT);
        spec = match kotlinc {
            Some(kotlinc) => spec
                .args(kotlin_jvm_arg(compiler))
                .args(["-Xmx512m", "-cp"])
                .args([kotlinc.lib.join("*")])
                .args([
                    "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
                    "-no-stdlib",
                    "-no-reflect",
                    "-jdk-home",
                ])
                .args([compiler.home.as_os_str()])
                .args(kotlin_release_arg(run, compiler))
                .args(["-cp"])
                .args([kotlinc.stdlib_jar.as_os_str()]),
            None => spec.args([
                "-m",
                "jdk.compiler/com.sun.tools.javac.Main",
                "-encoding",
                "UTF-8",
            ]),
        };
        spec = spec.args(["-d"]).args([dir.as_os_str()]).args(sources);
        let output = self.spawn(spec, cancel)?;
        if output.timed_out {
            let message = format!("{}\n", self.texts.get("engine.compileTimeout"));
            return Ok((false, message, output.nanos));
        }
        let prefix = format!("{}\\", dir.to_string_lossy());
        let text = format!("{}{}", output.stderr, output.stdout).replace(&prefix, "");
        let text = text.trim();
        let messages = if text.is_empty() {
            String::new()
        } else {
            format!("{text}\n")
        };
        Ok((output.exit_code == 0, messages, output.nanos))
    }

    fn spawn(&self, mut spec: Spec, cancel: &Cancel) -> io::Result<process::Output> {
        spec.truncation_mark = self.texts.get("engine.outputTruncated").into();
        spec.log = Some(self.log.clone());
        process::run(&spec, cancel)
    }
}

/// `result.txt`: nanosegundos, memoria y el valor devuelto. `None` si no se entiende.
fn judge(
    index: usize,
    case: &TestCase,
    signature: Option<&Signature>,
    text: &str,
) -> Option<CaseResult> {
    let mut lines = text.lines();
    let run_nanos = lines.next()?.trim().parse().ok()?;
    let heap_used_bytes = lines.next()?.trim().parse().ok()?;
    let actual = lines.collect::<Vec<_>>().join("\n");
    let actual = typed::java_trim(&actual).to_owned();
    let mut same = actual == typed::java_trim(&case.expected);
    if case.data && case.has_expected {
        let actual = json::parse(&actual).ok()?;
        let expected = json::parse(&case.expected).ok()?;
        same = typed::equal(&actual, &expected, typed::result_type(signature?).ok()?).ok()?;
    }
    // Sin resultado esperado no se puede aprobar.
    let status = if same && case.has_expected {
        CaseStatus::Passed
    } else {
        CaseStatus::Failed
    };
    Some(CaseResult {
        index,
        status,
        actual,
        run_nanos,
        heap_used_bytes,
        message: String::new(),
        stdout: String::new(),
    })
}
