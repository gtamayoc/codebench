//! Una solución compilada que prueba muchas entradas tipadas en un solo proceso (`JudgeRuntime.java`).

use std::fs::File;
use std::io::{self, Read};
use std::ops::ControlFlow;
use std::path::{Path, PathBuf};
use std::thread;
use std::time::Duration;

use thiserror::Error;

use super::{
    Engine, Environment, HEAP_LIMIT, HELPER_CLASSES, UTF8_OUTPUT, Workdir, check_class_name,
    classpath,
    diagnostics::{self, Diagnostic},
    error::EngineError,
    is_java_identifier, node_classes, prepare,
};
use crate::i18n::Arg;
use crate::json::{self, Object, Value};
use crate::problem::Signature;
use crate::process::{Cancel, Spec};
use crate::tools::Jdk;
use crate::typed;

/// Una solución recursiva sobre una lista larga necesita más pila que la predeterminada.
const STACK: &str = "-Xss4m";
const POLL: Duration = Duration::from_millis(5);
/// Margen de un caso además de su límite: leer la entrada y escribir la respuesta.
const CASE_MARGIN: Duration = Duration::from_secs(5);

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum CallStatus {
    Ok,
    Timeout,
    Memory,
    /// La solución lanzó `IllegalArgumentException`: una referencia rechaza así una entrada no válida.
    Invalid,
    Error,
}

/// Lo que pasó con una entrada.
#[derive(Clone, Debug)]
pub struct Call {
    /// Posición en las entradas que se pidieron. [`Program::run`] comprueba que existe y que es la que tocaba, así que
    /// sirve para indexarlas.
    pub index: usize,
    pub status: CallStatus,
    /// La respuesta, si la hubo.
    pub actual: Option<Value>,
    pub nanos: u64,
    pub heap_used_bytes: i64,
    pub message: String,
}

#[derive(Debug, Error)]
pub enum ProgramError {
    /// No compila, o no tiene el método de la firma.
    #[error("no compila: {output}")]
    Compile {
        output: String,
        diagnostics: Vec<Diagnostic>,
    },
    #[error("se detuvo")]
    Cancelled,
    #[error(transparent)]
    Internal(#[from] EngineError),
}

impl From<io::Error> for ProgramError {
    fn from(error: io::Error) -> Self {
        Self::Internal(error.into())
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum RunEnd {
    /// Se probaron todas, o la solución falló y no se pidió seguir.
    Finished,
    /// Quien recibe los resultados no quiso más.
    Stopped,
    Cancelled,
}

pub struct Program<'a> {
    engine: &'a Engine,
    dir: Workdir,
    jdk: Jdk,
    classes: String,
    file_name: String,
    signature: &'a Signature,
    class_name: String,
    method: String,
    pub compile_nanos: u64,
    /// Procesos de ejecución lanzados.
    pub launches: usize,
}

impl Engine {
    /// Compila `source` una vez para probar después las entradas que hagan falta.
    ///
    /// # Errors
    /// Si falta alguna herramienta, si el código no compila o declara un paquete, si el método o la clase no pueden
    /// llamarse así, si se cancela, o si no se puede escribir en la carpeta temporal.
    pub fn program<'a>(
        &'a self,
        source: &str,
        class_name: &str,
        method: &str,
        signature: &'a Signature,
        env: Environment,
        cancel: &Cancel,
    ) -> Result<Program<'a>, ProgramError> {
        let file_name = format!("{class_name}{}", env.language.extension());
        let failed = |output: String| ProgramError::Compile {
            diagnostics: diagnostics::errors_for(&output, &file_name),
            output,
        };
        if let Some(problem) = self.package_error(source) {
            return Err(failed(problem));
        }
        if !is_java_identifier(method) {
            let message = self
                .texts
                .format("engine.invalidMethod", &[Arg::Text(method)]);
            return Err(failed(format!("{message}\n")));
        }
        check_class_name(class_name)?;
        let (jdk, compiler, kotlinc) = env.resolve(self.texts).map_err(failed)?;
        let dir = self.workdir("judge")?;
        let code = prepare(source, env.language) + &node_classes(source, signature, env.language);
        let sources = [dir.write(&file_name, code.as_bytes())?];
        let (ok, messages, compile_nanos) =
            self.compile(compiler, jdk, kotlinc, &dir.path, &sources, cancel)?;
        if cancel.is_cancelled() {
            return Err(ProgramError::Cancelled);
        }
        if !ok {
            return Err(failed(messages));
        }
        for (name, bytes) in HELPER_CLASSES {
            dir.write(&format!("helper/{name}"), bytes)?;
        }
        let helper = dir.path.join("helper");
        let mut entries: Vec<&Path> = vec![&dir.path, &helper];
        if let Some(kotlinc) = kotlinc {
            entries.push(&kotlinc.stdlib_jar);
        }
        Ok(Program {
            engine: self,
            classes: classpath(&entries),
            jdk: jdk.clone(),
            file_name,
            signature,
            class_name: class_name.to_owned(),
            method: method.to_owned(),
            compile_nanos,
            launches: 0,
            dir,
        })
    }
}

impl Program<'_> {
    /// Prueba `inputs` en orden y entrega cada resultado en cuanto está. Con `keep_going` sigue tras un fallo; un
    /// caso sin fin obliga entonces a lanzar otro proceso para los siguientes.
    ///
    /// # Errors
    /// Si una entrada no encaja con la firma, si la solución no tiene el método, si no se puede escribir o ejecutar, o
    /// si los resultados no son los de estas entradas y en su orden. Que la solución falle no es un error: va en
    /// [`Call`]. Cancelar tampoco: va en [`RunEnd`].
    pub fn run(
        &mut self,
        inputs: &[&str],
        limit: Duration,
        keep_going: bool,
        cancel: &Cancel,
        mut on_call: impl FnMut(Call) -> ControlFlow<()>,
    ) -> Result<RunEnd, ProgramError> {
        if inputs.is_empty() {
            return Ok(RunEnd::Finished);
        }
        let mut lines = String::new();
        for input in inputs {
            let values = typed::arguments(self.signature, input).map_err(EngineError::from)?;
            lines += &json::write_line(&Value::Array(values));
            lines.push('\n');
        }
        let mut suite = Object::new();
        suite.insert("class", &self.class_name);
        suite.insert("method", &self.method);
        suite.insert("signature", self.signature.to_json());
        suite.insert("limitMs", limit.as_millis() as i64);
        self.dir
            .write("suite.json", json::write(&suite.into()).as_bytes())?;
        self.dir.write("inputs.txt", lines.as_bytes())?;
        drop(lines);

        let mut next = 0;
        while next < inputs.len() {
            self.launches += 1;
            let results = self.dir.path.join(format!("results-{}.txt", self.launches));
            let remaining = u32::try_from(inputs.len() - next).unwrap_or(u32::MAX);
            let total = Duration::from_secs(30) + (limit + CASE_MARGIN).saturating_mul(remaining);
            let spec = Spec::new(self.jdk.javaw(), &self.dir.path, total)
                .args([HEAP_LIMIT, STACK])
                .args(UTF8_OUTPUT)
                .args(["-cp", &self.classes, "codebench.engine.JudgeRuntime"])
                .args(["suite.json", "inputs.txt"])
                .args([results.as_os_str()])
                .args([next.to_string(), keep_going.to_string()]);
            let child = Cancel::default();
            let mut stopped = false;
            let mut setup = None;
            let mut failed = false;
            let output = thread::scope(|scope| -> Result<_, EngineError> {
                let worker = scope.spawn(|| self.engine.spawn(spec, &child));
                let mut tail = Tail::new(results.clone());
                let mut follow = || -> Result<(), EngineError> {
                    loop {
                        // Antes de leer: así la última lectura ve todo lo que escribió.
                        let finished = worker.is_finished();
                        for line in tail.lines()? {
                            let Some(call) = parse(&line).ok_or(EngineError::Unreadable)? else {
                                setup =
                                    Some(line.rsplit('\t').next().unwrap_or_default().to_owned());
                                break;
                            };
                            if stopped {
                                break;
                            }
                            // El arnés prueba las entradas en orden. Otra línea la escribió la propia solución, que
                            // comparte carpeta con este archivo: ya no se sabe qué respondió.
                            if call.index != next || next == inputs.len() {
                                return Err(EngineError::Unreadable);
                            }
                            next += 1;
                            failed = call.status != CallStatus::Ok;
                            stopped = on_call(call).is_break();
                        }
                        if finished {
                            return Ok(());
                        }
                        if stopped || cancel.is_cancelled() {
                            child.cancel();
                        }
                        thread::sleep(POLL);
                    }
                };
                let followed = follow();
                if followed.is_err() {
                    child.cancel();
                }
                let output = worker
                    .join()
                    .unwrap_or_else(|_| Err(io::Error::other("process")))?;
                followed?;
                Ok(output)
            })?;
            if let Some(message) = setup {
                return Err(self.no_method(&message));
            }
            if stopped {
                return Ok(RunEnd::Stopped);
            }
            if cancel.is_cancelled() {
                return Ok(RunEnd::Cancelled);
            }
            if next >= inputs.len() || (failed && !keep_going) {
                break;
            }
            if !failed || output.exit_code != 0 {
                // El proceso acabó sin decir nada del caso siguiente: `System.exit` o una caída de la JVM.
                let first = output
                    .stderr
                    .lines()
                    .map(str::trim)
                    .find(|line| !line.is_empty());
                let message = first.unwrap_or_else(|| self.engine.texts.get("engine.closed"));
                let call = Call {
                    index: next,
                    status: CallStatus::Error,
                    actual: None,
                    nanos: 0,
                    heap_used_bytes: -1,
                    message: message.to_owned(),
                };
                next += 1;
                if on_call(call).is_break() {
                    return Ok(RunEnd::Stopped);
                }
                if !keep_going {
                    break;
                }
            }
        }
        Ok(RunEnd::Finished)
    }

    fn no_method(&self, message: &str) -> ProgramError {
        let detail = json::parse(message)
            .ok()
            .and_then(|v| v.as_str().map(str::to_owned))
            .unwrap_or_default();
        let types: Vec<&str> = self.signature.types.iter().map(|t| t.name()).collect();
        let wanted = format!("{}({})", self.method, types.join(", "));
        let text = self.engine.texts.format(
            "engine.noMethod",
            &[
                Arg::Text(&wanted),
                Arg::Text(&self.file_name),
                Arg::Text(&detail),
            ],
        );
        ProgramError::Compile {
            output: format!("{text}\n"),
            diagnostics: Vec::new(),
        }
    }
}

/// Una línea del archivo de resultados. `Some(None)` si no se pudo preparar la solución.
fn parse(line: &str) -> Option<Option<Call>> {
    let mut fields = line.splitn(5, '\t');
    let index: i64 = fields.next()?.parse().ok()?;
    let status = match fields.next()? {
        "OK" => CallStatus::Ok,
        "TIMEOUT" => CallStatus::Timeout,
        "MEMORY" => CallStatus::Memory,
        "INVALID" => CallStatus::Invalid,
        "ERROR" => CallStatus::Error,
        "SETUP" => return Some(None),
        _ => return None,
    };
    let nanos = fields.next()?.parse().ok()?;
    let heap_used_bytes = fields.next()?.parse().ok()?;
    let value = json::parse(fields.next()?).ok()?;
    let ok = status == CallStatus::Ok;
    Some(Some(Call {
        index: usize::try_from(index).ok()?,
        status,
        nanos,
        heap_used_bytes,
        message: match &value {
            Value::String(text) if !ok => text.clone(),
            _ => String::new(),
        },
        actual: ok.then_some(value),
    }))
}

/// Lee un archivo mientras otro proceso lo escribe, por líneas completas.
struct Tail {
    path: PathBuf,
    file: Option<File>,
    pending: Vec<u8>,
}

impl Tail {
    fn new(path: PathBuf) -> Self {
        Self {
            path,
            file: None,
            pending: Vec::new(),
        }
    }

    fn lines(&mut self) -> io::Result<Vec<String>> {
        if self.file.is_none() {
            self.file = match File::open(&self.path) {
                Ok(file) => Some(file),
                Err(error) if error.kind() == io::ErrorKind::NotFound => return Ok(Vec::new()),
                Err(error) => return Err(error),
            };
        }
        if let Some(file) = &mut self.file {
            file.read_to_end(&mut self.pending)?;
        }
        let Some(end) = self.pending.iter().rposition(|b| *b == b'\n') else {
            return Ok(Vec::new());
        };
        let rest = self.pending.split_off(end + 1);
        let complete = std::mem::replace(&mut self.pending, rest);
        let text = String::from_utf8_lossy(&complete);
        Ok(text.lines().map(str::to_owned).collect())
    }
}
