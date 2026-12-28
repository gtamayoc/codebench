//! Compila y ejecuta un archivo de OnliCode (Java o Python) y entrega la salida según se produce.

use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::time::Duration;

use serde::Serialize;
use uuid::Uuid;

use crate::engine::{self, Language, UTF8_OUTPUT};
use crate::i18n::Texts;
use crate::log::Log;
use crate::process::{self, Cancel, Spec, Stream};
use crate::tools::{self, SystemEnv};

pub const RUN_TIMEOUT: Duration = Duration::from_secs(30);
const COMPILE_TIMEOUT: Duration = Duration::from_secs(60);

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum FileLanguage {
    Java,
    Python,
}

impl FileLanguage {
    pub fn from_file_name(name: &str) -> Option<Self> {
        let lower = name.to_lowercase();
        if lower.ends_with(".java") {
            Some(FileLanguage::Java)
        } else if lower.ends_with(".py") {
            Some(FileLanguage::Python)
        } else {
            None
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
    NoRuntime,
    InternalError,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Outcome {
    pub status: Status,
    pub exit_code: i32,
    /// Tiempo del programa, sin la compilación.
    pub millis: u64,
    /// Salida del compilador o el error interno.
    pub message: String,
}

impl Outcome {
    fn new(status: Status) -> Self {
        Self {
            status,
            exit_code: -1,
            millis: 0,
            message: String::new(),
        }
    }
}

#[derive(Clone, Copy, Debug)]
pub enum Event<'a> {
    Compiling,
    Running,
    Output(Stream, &'a str),
}

pub struct Runner {
    env: SystemEnv,
    texts: Texts,
    log: Log,
    timeout: Duration,
}

impl Runner {
    pub fn new(env: SystemEnv, texts: Texts, log: Log) -> Self {
        Self {
            env,
            texts,
            log,
            timeout: RUN_TIMEOUT,
        }
    }

    pub fn with_timeout(mut self, timeout: Duration) -> Self {
        self.timeout = timeout;
        self
    }

    /// Bloquea hasta que termina o se cancela. Los fallos van en el resultado.
    pub fn run(&self, file: &Path, cancel: &Cancel, mut listener: impl FnMut(Event)) -> Outcome {
        let mut attempt = || -> io::Result<Outcome> {
            let file = std::path::absolute(file)?;
            let folder = file
                .parent()
                .ok_or_else(|| io::Error::other("sin carpeta"))?;
            let name = file.file_name().unwrap_or_default().to_string_lossy();
            let spec = match FileLanguage::from_file_name(&name) {
                Some(FileLanguage::Java) => {
                    let Some((javac, java)) = tools::find_onlicode_java(&self.env) else {
                        return Ok(Outcome::new(Status::NoRuntime));
                    };
                    listener(Event::Compiling);
                    let errors = self.compile(&javac, &file, folder, &name, cancel)?;
                    if cancel.is_cancelled() {
                        return Ok(Outcome::new(Status::Stopped));
                    }
                    if let Some(errors) = errors {
                        return Ok(Outcome {
                            message: errors,
                            ..Outcome::new(Status::CompileError)
                        });
                    }
                    // La extensión puede venir en mayúsculas.
                    let class_name = &name[..name.len() - ".java".len()];
                    Spec::new(java, folder, self.timeout)
                        .args(UTF8_OUTPUT)
                        .args(["-cp", ".", class_name])
                }
                Some(FileLanguage::Python) => {
                    let Some(python) = tools::find_python(&self.env) else {
                        return Ok(Outcome::new(Status::NoRuntime));
                    };
                    Spec::new(python, folder, self.timeout).args([file.as_os_str()])
                }
                None => return Ok(Outcome::new(Status::NoRuntime)),
            };
            listener(Event::Running);
            let mut spec = spec;
            spec.stream_only = true;
            spec.log = Some(self.log.clone());
            // Python: salida en UTF-8 y sin búfer, para verla según se imprime.
            spec.env = vec![
                ("PYTHONIOENCODING".into(), "utf-8".into()),
                ("PYTHONUNBUFFERED".into(), "1".into()),
            ];
            let output = process::run_streaming(&spec, cancel, |stream, text| {
                listener(Event::Output(stream, text));
            })?;
            let status = if output.cancelled {
                Status::Stopped
            } else if output.timed_out {
                Status::Timeout
            } else if output.exit_code == 0 {
                Status::Ok
            } else {
                Status::RuntimeError
            };
            Ok(Outcome {
                status,
                exit_code: output.exit_code,
                millis: output.nanos / 1_000_000,
                message: String::new(),
            })
        };
        attempt().unwrap_or_else(|error| {
            if cancel.is_cancelled() {
                Outcome::new(Status::Stopped)
            } else {
                Outcome {
                    message: error.to_string(),
                    ..Outcome::new(Status::InternalError)
                }
            }
        })
    }

    /// Compila una copia temporal con los imports habituales: el archivo del usuario no se toca y se puede seguir
    /// escribiendo. Los `.class` quedan junto al fuente. `Some` son los mensajes de un fallo.
    fn compile(
        &self,
        javac: &Path,
        file: &Path,
        folder: &Path,
        name: &str,
        cancel: &Cancel,
    ) -> io::Result<Option<String>> {
        let temp = TempFolder::new()?;
        let source = String::from_utf8_lossy(&fs::read(file)?).into_owned();
        fs::write(temp.0.join(name), engine::prepare(&source, Language::Java))?;
        let mut spec = Spec::new(javac, &temp.0, COMPILE_TIMEOUT)
            .args(["-J-Dfile.encoding=UTF-8", "-encoding", "UTF-8", "-cp"])
            .args([folder.as_os_str()])
            .args(["-d"])
            .args([folder.as_os_str()])
            .args([name]);
        spec.log = Some(self.log.clone());
        let output = process::run(&spec, cancel)?;
        let messages = format!("{}{}", output.stderr, output.stdout);
        Ok(if output.timed_out {
            Some(messages + self.texts.get("engine.compileTimeout"))
        } else {
            (output.exit_code != 0).then_some(messages)
        })
    }
}

struct TempFolder(PathBuf);

impl TempFolder {
    fn new() -> io::Result<Self> {
        let folder = std::env::temp_dir().join(format!("onlicode-{}", Uuid::new_v4().simple()));
        fs::create_dir_all(&folder)?;
        Ok(Self(folder))
    }
}

impl Drop for TempFolder {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}
