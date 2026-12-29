//! JDK, `kotlinc` y Python instalados en el equipo.

use std::env;
use std::ffi::OsString;
use std::fs;
use std::path::{Path, PathBuf};
use std::time::Duration;

use crate::process::{self, Cancel, Spec};

/// Variables de entorno que deciden dónde se busca.
#[derive(Clone, Debug, Default)]
pub struct SystemEnv {
    pub path: String,
    pub java_home: Option<String>,
    pub kotlin_home: Option<String>,
}

impl SystemEnv {
    pub fn current() -> Self {
        let set = |name: &str| variable(env::var_os(name)).filter(|v| !v.trim().is_empty());
        Self {
            path: variable(env::var_os("PATH")).unwrap_or_default(),
            java_home: set("JAVA_HOME"),
            kotlin_home: set("KOTLIN_HOME"),
        }
    }

    fn path_entries(&self) -> impl Iterator<Item = PathBuf> {
        self.path
            .split(';')
            .map(|entry| entry.trim().trim_matches('"'))
            .filter(|entry| !entry.is_empty())
            .map(PathBuf::from)
    }
}

/// El valor como texto. Una carpeta con un nombre que no es Unicode no se encontrará, pero las demás del `PATH` sí.
fn variable(value: Option<OsString>) -> Option<String> {
    value.map(|value| value.to_string_lossy().into_owned())
}

/// Un JDK: su carpeta y la versión de su archivo `release` (`?` si no la dice).
#[derive(Clone, Debug, PartialEq)]
pub struct Jdk {
    pub home: PathBuf,
    pub version: String,
}

impl Jdk {
    pub fn is_jdk(home: &Path) -> bool {
        home.join("bin").join("javac.exe").is_file() && home.join("bin").join("java.exe").is_file()
    }

    pub fn at(home: &Path) -> Option<Self> {
        if !Self::is_jdk(home) {
            return None;
        }
        let version = fs::read_to_string(home.join("release"))
            .ok()
            .and_then(|release| {
                let (_, rest) = release.split_once("JAVA_VERSION=\"")?;
                Some(rest.split_once('"')?.0.to_owned())
            });
        Some(Self {
            home: home.to_path_buf(),
            version: version.unwrap_or_else(|| "?".into()),
        })
    }

    /// Versión mayor: "11.0.29" → 11, "1.8.0_351" → 8; 0 si no se conoce.
    pub fn major(&self) -> u32 {
        let version = self.version.as_str();
        let version = version.strip_prefix("1.").unwrap_or(version);
        version
            .split(|c: char| !c.is_ascii_digit())
            .next()
            .and_then(|digits| digits.parse().ok())
            .unwrap_or(0)
    }

    pub fn javac(&self) -> PathBuf {
        self.home.join("bin").join("javac.exe")
    }

    /// `javaw` no abre ventanas de consola; `java` si no existe.
    pub fn javaw(&self) -> PathBuf {
        let javaw = self.home.join("bin").join("javaw.exe");
        if javaw.is_file() {
            javaw
        } else {
            self.home.join("bin").join("java.exe")
        }
    }

    fn key(&self) -> String {
        crate::onli_state::project_key(&self.home.to_string_lossy())
    }
}

/// Los JDK en orden de preferencia: `PATH`, `JAVA_HOME` y las carpetas añadidas
/// (que pueden ser un JDK o contener varios). El primero es el predeterminado.
pub fn find_jdks(env: &SystemEnv, extra_folders: &[String]) -> Vec<Jdk> {
    let mut found: Vec<Jdk> = Vec::new();
    let mut add = |home: &Path| {
        if let Some(jdk) = Jdk::at(home)
            && !found.iter().any(|other| other.key() == jdk.key())
        {
            found.push(jdk);
        }
    };
    for entry in env.path_entries() {
        let is_bin = entry
            .file_name()
            .is_some_and(|name| name.eq_ignore_ascii_case("bin"));
        if is_bin && let Some(home) = entry.parent() {
            add(home);
        }
    }
    if let Some(home) = &env.java_home {
        add(Path::new(home.trim()));
    }
    for folder in extra_folders.iter().map(Path::new) {
        if Jdk::is_jdk(folder) {
            add(folder);
            continue;
        }
        let Ok(entries) = fs::read_dir(folder) else {
            continue;
        };
        let mut children: Vec<PathBuf> = entries.filter_map(Result::ok).map(|e| e.path()).collect();
        children.sort();
        children.iter().for_each(|child| add(child));
    }
    found
}

/// El JDK de una sesión. Si ya no está, el predeterminado; el segundo valor avisa de ello.
pub fn pick_jdk<'a>(jdks: &'a [Jdk], wanted: Option<&str>) -> (Option<&'a Jdk>, bool) {
    let Some(wanted) = wanted else {
        return (jdks.first(), false);
    };
    let key = crate::onli_state::project_key(wanted);
    match jdks.iter().find(|jdk| jdk.key() == key) {
        Some(jdk) => (Some(jdk), false),
        None => (jdks.first(), true),
    }
}

/// JDK mínimo que ejecuta el compilador de Kotlin 2.5 (igual que `Environment.KOTLIN_COMPILER_MIN_JDK` en Java).
pub const KOTLIN_COMPILER_MIN_JDK: u32 = 17;

/// Primer JDK de la lista que puede ejecutar el compilador de Kotlin, o `None`. Sigue el orden de `find_jdks`.
pub fn kotlin_compiler(jdks: &[Jdk]) -> Option<&Jdk> {
    jdks.iter()
        .find(|jdk| jdk.major() >= KOTLIN_COMPILER_MIN_JDK)
}

/// `javac` y `java` para OnliCode: primero `JAVA_HOME` y después `PATH`.
pub fn find_onlicode_java(env: &SystemEnv) -> Option<(PathBuf, PathBuf)> {
    let find = |name: &str| {
        let home = env
            .java_home
            .iter()
            .map(|home| Path::new(home.trim()).join("bin"));
        home.chain(env.path_entries())
            .map(|folder| folder.join(name))
            .find(|file| file.is_file())
    };
    Some((find("javac.exe")?, find("java.exe")?))
}

/// Compilador de Kotlin instalado.
#[derive(Clone, Debug, PartialEq)]
pub struct Kotlinc {
    /// La carpeta con el compilador y todo lo que necesita.
    pub lib: PathBuf,
    pub stdlib_jar: PathBuf,
}

impl Kotlinc {
    pub fn at(home: &Path) -> Option<Self> {
        let lib = home.join("lib");
        let stdlib_jar = lib.join("kotlin-stdlib.jar");
        (lib.join("kotlin-compiler.jar").is_file() && stdlib_jar.is_file())
            .then_some(Self { lib, stdlib_jar })
    }
}

/// `KOTLIN_HOME` y después el `kotlinc` del `PATH`.
pub fn find_kotlinc(env: &SystemEnv) -> Option<Kotlinc> {
    let from_home = env
        .kotlin_home
        .as_ref()
        .and_then(|home| Kotlinc::at(Path::new(home.trim())));
    from_home.or_else(|| {
        env.path_entries()
            .filter(|folder| {
                folder.join("kotlinc.bat").is_file() || folder.join("kotlinc").is_file()
            })
            .find_map(|folder| Kotlinc::at(folder.parent()?))
    })
}

/// El primero de `python3`, `python` y `py` que responde. Los accesos vacíos de Microsoft Store fallan y se saltan.
pub fn find_python(env: &SystemEnv) -> Option<PathBuf> {
    ["python3", "python", "py"].into_iter().find_map(|name| {
        env.path_entries()
            .map(|folder| folder.join(format!("{name}.exe")))
            .find(|file| file.exists() && answers(file))
    })
}

fn answers(program: &Path) -> bool {
    let spec = Spec::new(program, env::temp_dir(), Duration::from_secs(5)).args(["--version"]);
    process::run(&spec, &Cancel::default()).is_ok_and(|output| output.exit_code == 0)
}

#[cfg(test)]
mod tests {
    use std::os::windows::ffi::OsStringExt;

    use super::*;

    fn jdk(version: &str) -> Jdk {
        Jdk {
            home: PathBuf::from(format!("C:/jdk-{version}")),
            version: version.to_owned(),
        }
    }

    #[test]
    fn un_path_con_una_carpeta_que_no_es_unicode_conserva_las_demas() {
        let mut path: Vec<u16> = r"C:\jdk\bin;C:\".encode_utf16().collect();
        path.push(0xD800);
        path.extend(r";C:\kotlinc\bin".encode_utf16());
        let env = SystemEnv {
            path: variable(Some(OsString::from_wide(&path))).unwrap(),
            ..SystemEnv::default()
        };
        let folders: Vec<PathBuf> = env.path_entries().collect();
        assert_eq!(folders.len(), 3);
        assert_eq!(folders[0], Path::new(r"C:\jdk\bin"));
        assert_eq!(folders[2], Path::new(r"C:\kotlinc\bin"));
        assert_eq!(variable(None), None);
    }

    #[test]
    fn major_reads_the_release_version() {
        assert_eq!(jdk("11.0.29").major(), 11);
        assert_eq!(jdk("17.0.7").major(), 17);
        assert_eq!(jdk("1.8.0_351").major(), 8);
        assert_eq!(jdk("?").major(), 0);
    }

    #[test]
    fn kotlin_compiler_is_the_first_jdk_17_or_later() {
        let jdks = [jdk("11.0.29"), jdk("17.0.7"), jdk("24.0.1")];
        assert_eq!(
            kotlin_compiler(&jdks).map(|found| found.version.as_str()),
            Some("17.0.7")
        );
    }

    #[test]
    fn kotlin_compiler_is_none_without_jdk_17() {
        assert_eq!(
            kotlin_compiler(&[jdk("11.0.29"), jdk("1.8.0_351"), jdk("?")]),
            None
        );
    }
}
