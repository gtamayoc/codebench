//! Ejecuta un programa sin ventana de consola, con límite de tiempo, salida acotada y por fragmentos.
//! Detenerlo o agotar el tiempo mata todo su árbol de procesos (Job Object).

use std::ffi::OsString;
use std::io::{self, Read};
use std::os::windows::io::AsRawHandle;
use std::os::windows::process::CommandExt;
use std::path::PathBuf;
use std::process::{Child, Command, Stdio};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{self, RecvTimeoutError, SyncSender};
use std::thread;
use std::time::{Duration, Instant};

use windows_sys::Win32::Foundation::{CloseHandle, HANDLE, INVALID_HANDLE_VALUE};
use windows_sys::Win32::System::Diagnostics::ToolHelp::{
    CreateToolhelp32Snapshot, TH32CS_SNAPTHREAD, THREADENTRY32, Thread32First, Thread32Next,
};
use windows_sys::Win32::System::JobObjects::{
    AssignProcessToJobObject, CreateJobObjectW, JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE,
    JOBOBJECT_EXTENDED_LIMIT_INFORMATION, JobObjectExtendedLimitInformation,
    SetInformationJobObject, TerminateJobObject,
};
use windows_sys::Win32::System::Threading::{
    CREATE_NO_WINDOW, CREATE_SUSPENDED, OpenThread, ResumeThread, THREAD_SUSPEND_RESUME,
};

/// Bytes de cada flujo que se conservan.
pub const MAX_OUTPUT: usize = 64 * 1024;
/// Cuánto se espera a que terminen de leerse las salidas.
const GRACE: Duration = Duration::from_secs(2);
const POLL: Duration = Duration::from_millis(10);

/// Orden de detener, compartida entre quien ejecuta y quien la pide.
#[derive(Clone, Debug, Default)]
pub struct Cancel(Arc<AtomicBool>);

impl Cancel {
    pub fn cancel(&self) {
        self.0.store(true, Ordering::SeqCst);
    }

    pub fn is_cancelled(&self) -> bool {
        self.0.load(Ordering::SeqCst)
    }
}

#[derive(Clone, Debug)]
pub struct Spec {
    pub program: PathBuf,
    pub args: Vec<OsString>,
    pub dir: PathBuf,
    pub env: Vec<(String, String)>,
    pub timeout: Duration,
    /// Entregar toda la salida por fragmentos sin guardarla: quien la recibe decide cuánta conserva.
    pub stream_only: bool,
    /// Se añade al final de un flujo recortado.
    pub truncation_mark: String,
}

impl Spec {
    pub fn new(program: impl Into<PathBuf>, dir: impl Into<PathBuf>, timeout: Duration) -> Self {
        Self {
            program: program.into(),
            args: Vec::new(),
            dir: dir.into(),
            env: Vec::new(),
            timeout,
            stream_only: false,
            truncation_mark: "[output truncated]".into(),
        }
    }

    pub fn args<I: IntoIterator>(mut self, args: I) -> Self
    where
        I::Item: Into<OsString>,
    {
        self.args.extend(args.into_iter().map(Into::into));
        self
    }
}

#[derive(Clone, Debug, Default)]
pub struct Output {
    /// -1 si no terminó por sí solo.
    pub exit_code: i32,
    pub stdout: String,
    pub stderr: String,
    pub timed_out: bool,
    pub cancelled: bool,
    pub nanos: u64,
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Stream {
    Stdout,
    Stderr,
}

/// Ejecuta y devuelve la salida completa.
pub fn run(spec: &Spec, cancel: &Cancel) -> io::Result<Output> {
    run_streaming(spec, cancel, |_, _| {})
}

/// Igual que [`run`], entregando además cada fragmento según llega.
pub fn run_streaming(
    spec: &Spec,
    cancel: &Cancel,
    mut on_output: impl FnMut(Stream, &str),
) -> io::Result<Output> {
    if cancel.is_cancelled() {
        return Ok(Output {
            exit_code: -1,
            cancelled: true,
            ..Output::default()
        });
    }
    let start = Instant::now();
    let job = Job::new()?;
    let mut child = Command::new(&spec.program)
        .args(&spec.args)
        .current_dir(&spec.dir)
        .envs(spec.env.iter().map(|(k, v)| (k, v)))
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        // Suspendido: entra en el job antes de poder crear otros procesos.
        .creation_flags(CREATE_NO_WINDOW | CREATE_SUSPENDED)
        .spawn()?;
    if let Err(error) = job.assign(&child).and_then(|()| resume(child.id())) {
        let _ = child.kill();
        let _ = child.wait();
        return Err(error);
    }

    let (sender, chunks) = mpsc::sync_channel(64);
    if let Some(pipe) = child.stdout.take() {
        pump(pipe, Stream::Stdout, sender.clone());
    }
    if let Some(pipe) = child.stderr.take() {
        pump(pipe, Stream::Stderr, sender.clone());
    }
    drop(sender);

    let mut stdout = Capture::new(spec);
    let mut stderr = Capture::new(spec);
    let mut output = Output {
        exit_code: -1,
        ..Output::default()
    };
    // `Some` cuando el programa ya terminó o se ha matado: hasta cuándo seguir leyendo.
    let mut drain_until: Option<Instant> = None;
    loop {
        let mut closed = false;
        match chunks.recv_timeout(POLL) {
            Ok((stream, bytes)) => {
                let capture = match stream {
                    Stream::Stdout => &mut stdout,
                    Stream::Stderr => &mut stderr,
                };
                capture.push(&bytes, |text| on_output(stream, text));
            }
            Err(RecvTimeoutError::Timeout) => {}
            Err(RecvTimeoutError::Disconnected) => {
                closed = true;
                thread::sleep(POLL);
            }
        }
        match drain_until {
            Some(deadline) => {
                if closed || Instant::now() >= deadline {
                    break;
                }
            }
            None => {
                output.cancelled = cancel.is_cancelled();
                output.timed_out = !output.cancelled && start.elapsed() >= spec.timeout;
                if output.cancelled || output.timed_out {
                    job.terminate();
                    let _ = child.kill();
                    let _ = child.wait();
                } else if let Some(status) = child.try_wait()? {
                    output.exit_code = status.code().unwrap_or(-1);
                } else {
                    continue;
                }
                output.nanos = start.elapsed().as_nanos() as u64;
                drain_until = Some(Instant::now() + GRACE);
            }
        }
    }
    if !output.timed_out && !output.cancelled {
        // Terminó solo: lo que haya dejado en marcha (un navegador, un servidor) sigue vivo.
        job.keep_alive();
    }
    stdout.finish(|text| on_output(Stream::Stdout, text));
    stderr.finish(|text| on_output(Stream::Stderr, text));
    output.stdout = stdout.text;
    output.stderr = stderr.text;
    Ok(output)
}

fn pump(
    mut pipe: impl Read + Send + 'static,
    stream: Stream,
    sender: SyncSender<(Stream, Vec<u8>)>,
) {
    thread::spawn(move || {
        let mut chunk = [0; 4096];
        while let Ok(n @ 1..) = pipe.read(&mut chunk) {
            if sender.send((stream, chunk[..n].to_vec())).is_err() {
                break;
            }
        }
    });
}

/// Un flujo: decodifica UTF-8 por fragmentos y conserva como mucho [`MAX_OUTPUT`] bytes.
struct Capture {
    text: String,
    pending: Vec<u8>,
    kept: usize,
    truncated: bool,
    mark: String,
    stream_only: bool,
}

impl Capture {
    fn new(spec: &Spec) -> Self {
        Self {
            text: String::new(),
            pending: Vec::new(),
            kept: 0,
            truncated: false,
            mark: spec.truncation_mark.clone(),
            stream_only: spec.stream_only,
        }
    }

    fn push(&mut self, bytes: &[u8], emit: impl FnMut(&str)) {
        let room = if self.stream_only {
            bytes.len()
        } else {
            MAX_OUTPUT - self.kept
        };
        let take = room.min(bytes.len());
        self.truncated |= take < bytes.len();
        self.kept += take;
        self.pending.extend_from_slice(&bytes[..take]);
        self.decode(false, emit);
    }

    fn finish(&mut self, mut emit: impl FnMut(&str)) {
        self.decode(true, &mut emit);
        if self.truncated {
            let mark = format!("\n{}", self.mark);
            self.text.push_str(&mark);
            emit(&mark);
        }
    }

    /// Un carácter partido entre dos fragmentos espera al siguiente, salvo al final.
    fn decode(&mut self, last: bool, mut emit: impl FnMut(&str)) {
        let complete = if last {
            self.pending.len()
        } else {
            complete_length(&self.pending)
        };
        if complete == 0 {
            return;
        }
        let text = String::from_utf8_lossy(&self.pending[..complete]).into_owned();
        self.pending.drain(..complete);
        if !self.stream_only {
            self.text.push_str(&text);
        }
        emit(&text);
    }
}

/// Longitud sin el posible carácter UTF-8 incompleto del final.
fn complete_length(bytes: &[u8]) -> usize {
    let tail = bytes.len().saturating_sub(3);
    for start in (tail..bytes.len()).rev() {
        let needed = match bytes[start] {
            0x00..=0x7F => 1,
            0xC0..=0xDF => 2,
            0xE0..=0xEF => 3,
            0xF0..=0xF7 => 4,
            _ => continue,
        };
        return if start + needed > bytes.len() {
            start
        } else {
            bytes.len()
        };
    }
    bytes.len()
}

struct Job(HANDLE);

impl Job {
    fn new() -> io::Result<Self> {
        // SAFETY: sin atributos ni nombre; el handle se cierra en `drop`.
        let handle = unsafe { CreateJobObjectW(std::ptr::null(), std::ptr::null()) };
        if handle.is_null() {
            return Err(io::Error::last_os_error());
        }
        let job = Self(handle);
        // Si la app se cierra o cae durante una ejecución, sus procesos mueren con ella.
        job.set_limits(JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE)?;
        Ok(job)
    }

    fn set_limits(&self, flags: u32) -> io::Result<()> {
        let mut limits = JOBOBJECT_EXTENDED_LIMIT_INFORMATION::default();
        limits.BasicLimitInformation.LimitFlags = flags;
        // SAFETY: la estructura vive durante la llamada y su tamaño es el que se indica.
        let ok = unsafe {
            SetInformationJobObject(
                self.0,
                JobObjectExtendedLimitInformation,
                (&raw const limits).cast(),
                size_of_val(&limits) as u32,
            )
        };
        if ok == 0 {
            return Err(io::Error::last_os_error());
        }
        Ok(())
    }

    fn assign(&self, child: &Child) -> io::Result<()> {
        // SAFETY: los dos handles están abiertos.
        let ok = unsafe { AssignProcessToJobObject(self.0, child.as_raw_handle()) };
        if ok == 0 {
            return Err(io::Error::last_os_error());
        }
        Ok(())
    }

    fn terminate(&self) {
        // SAFETY: el handle está abierto.
        unsafe { TerminateJobObject(self.0, 1) };
    }

    fn keep_alive(&self) {
        let _ = self.set_limits(0);
    }
}

impl Drop for Job {
    fn drop(&mut self) {
        // SAFETY: el handle es propio y se cierra una sola vez.
        unsafe { CloseHandle(self.0) };
    }
}

/// Reanuda un proceso recién creado con `CREATE_SUSPENDED`: la biblioteca estándar no expone su hilo.
fn resume(process_id: u32) -> io::Result<()> {
    // SAFETY: la instantánea y cada hilo abierto se cierran; la estructura lleva su tamaño.
    unsafe {
        let snapshot = CreateToolhelp32Snapshot(TH32CS_SNAPTHREAD, 0);
        if snapshot == INVALID_HANDLE_VALUE {
            return Err(io::Error::last_os_error());
        }
        let mut entry = THREADENTRY32 {
            dwSize: size_of::<THREADENTRY32>() as u32,
            ..THREADENTRY32::default()
        };
        let mut resumed = false;
        let mut more = Thread32First(snapshot, &mut entry);
        while more != 0 {
            if entry.th32OwnerProcessID == process_id {
                let thread = OpenThread(THREAD_SUSPEND_RESUME, 0, entry.th32ThreadID);
                if !thread.is_null() {
                    resumed |= ResumeThread(thread) != u32::MAX;
                    CloseHandle(thread);
                }
            }
            more = Thread32Next(snapshot, &mut entry);
        }
        CloseHandle(snapshot);
        if resumed {
            Ok(())
        } else {
            Err(io::Error::other("no se pudo iniciar el proceso"))
        }
    }
}
