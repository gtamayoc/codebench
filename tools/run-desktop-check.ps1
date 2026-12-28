<#
.SYNOPSIS
Ejecuta una comprobación de escritorio (por defecto LeetNavigationCheck) en un escritorio de Windows aparte.

.DESCRIPTION
La comprobación abre ventanas de Swing reales, pero se ejecuta sobre un escritorio de Windows creado solo para ella
(CreateDesktop). Ese escritorio no es el de entrada: sus ventanas no se ven, no quitan el foco y no reciben el
teclado ni el ratón del usuario. LeetNavigationCheck tampoco usa java.awt.Robot: despacha eventos a Swing. Así se
puede seguir trabajando mientras corre.

El portapapeles es de toda la sesión de Windows, no del escritorio: la comprobación recibe -Dcheck.noClipboard=true
para no leerlo ni escribirlo y omite la prueba de Copiar solución, que queda como revisión manual.

Desde una carpeta desechable nueva (build/desktop-<guid>) deja el registro (run.log), las capturas (*.png) y el
detalle del recuento de controles (controls-*.txt). El proceso termina con el código de la comprobación; 2 si se agota
el tiempo.

.PARAMETER Check
Nombre de la clase de tools/ sin extensión. Debe ser una comprobación de escritorio (abre ventanas).

.PARAMETER TimeoutMinutes
Tiempo máximo. Al agotarlo se termina el árbol de procesos que se lanzó, y solo ese.
#>
param(
    [string]$Check = 'LeetNavigationCheck',
    [int]$TimeoutMinutes = 20
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$source = Join-Path $root "tools\$Check.java"
if (-not (Test-Path $source)) { throw "No existe tools\$Check.java" }
$java = (Get-Command java).Source

# Compilación con --release 11 en una carpeta propia: no pisa build/verify.
$out = Join-Path $root 'build\desktop-verify'
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
$fuentes = Get-ChildItem (Join-Path $root 'src') -Recurse -Filter *.java
& javac --release 11 -encoding UTF-8 -cp 'lib/*' -d $out $fuentes.FullName $source
if ($LASTEXITCODE -ne 0) { throw 'Falló la compilación' }

$validation = Join-Path $root ('build\desktop-' + [guid]::NewGuid())
New-Item -ItemType Directory $validation | Out-Null
$log = Join-Path $validation 'run.log'
$classpath = "$out;$root\assets;$root\lib\*"

Add-Type -TypeDefinition @'
using System;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text;

public static class HiddenDesktop {
    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    struct STARTUPINFO {
        public int cb;
        public string lpReserved;
        public string lpDesktop;
        public string lpTitle;
        public int dwX, dwY, dwXSize, dwYSize, dwXCountChars, dwYCountChars, dwFillAttribute, dwFlags;
        public short wShowWindow, cbReserved2;
        public IntPtr lpReserved2, hStdInput, hStdOutput, hStdError;
    }

    [StructLayout(LayoutKind.Sequential)]
    struct PROCESS_INFORMATION {
        public IntPtr hProcess, hThread;
        public int dwProcessId, dwThreadId;
    }

    [DllImport("user32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    static extern IntPtr CreateDesktop(string name, string device, IntPtr devmode, int flags, uint access, IntPtr sa);
    [DllImport("user32.dll", SetLastError = true)]
    static extern bool CloseDesktop(IntPtr desktop);
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    static extern bool CreateProcess(string app, StringBuilder cmd, IntPtr pa, IntPtr ta, bool inherit, uint flags,
            IntPtr env, string cwd, ref STARTUPINFO si, out PROCESS_INFORMATION pi);
    [DllImport("kernel32.dll")]
    static extern uint WaitForSingleObject(IntPtr handle, uint ms);
    [DllImport("kernel32.dll")]
    static extern bool GetExitCodeProcess(IntPtr handle, out uint code);
    [DllImport("kernel32.dll")]
    static extern bool CloseHandle(IntPtr handle);

    /** Devuelve el código de salida del proceso, o -2 si se agotó el tiempo. */
    public static int Run(string commandLine, string workingDirectory, string desktopName, int timeoutMs) {
        const uint GENERIC_ALL = 0x10000000;
        const uint CREATE_NO_WINDOW = 0x08000000;
        IntPtr desktop = CreateDesktop(desktopName, null, IntPtr.Zero, 0, GENERIC_ALL, IntPtr.Zero);
        if (desktop == IntPtr.Zero) {
            throw new InvalidOperationException("CreateDesktop falló: " + Marshal.GetLastWin32Error());
        }
        try {
            STARTUPINFO si = new STARTUPINFO();
            si.cb = Marshal.SizeOf(typeof(STARTUPINFO));
            si.lpDesktop = desktopName;
            PROCESS_INFORMATION pi;
            if (!CreateProcess(null, new StringBuilder(commandLine), IntPtr.Zero, IntPtr.Zero, false,
                    CREATE_NO_WINDOW, IntPtr.Zero, workingDirectory, ref si, out pi)) {
                throw new InvalidOperationException("CreateProcess falló: " + Marshal.GetLastWin32Error());
            }
            try {
                if (WaitForSingleObject(pi.hProcess, (uint) timeoutMs) != 0) {
                    // Solo el árbol que se lanzó aquí: cmd.exe y el java que cuelga de él.
                    Process.Start("taskkill", "/PID " + pi.dwProcessId + " /T /F").WaitForExit();
                    return -2;
                }
                uint code;
                GetExitCodeProcess(pi.hProcess, out code);
                return (int) code;
            } finally {
                CloseHandle(pi.hThread);
                CloseHandle(pi.hProcess);
            }
        } finally {
            CloseDesktop(desktop);
        }
    }
}
'@

$inner = '"{0}" "-Dcodebench.app={1}" -Dsun.java2d.d3d=false -Dcheck.noClipboard=true -cp "{2}" {3} > "{4}" 2>&1' -f $java, $root, $classpath, $Check, $log
$commandLine = '"{0}" /s /c "{1}"' -f $env:ComSpec, $inner
$desktopName = 'codebench-' + [guid]::NewGuid().ToString('N')

Write-Host "Carpeta de la ejecución: $validation"
Write-Host "Escritorio aparte: $desktopName (no se muestra ni recibe tu teclado ni tu ratón)"
$code = [HiddenDesktop]::Run($commandLine, $validation, $desktopName, $TimeoutMinutes * 60 * 1000)

if (Test-Path $log) {
    Write-Host '--- run.log (final) ---'
    Get-Content $log -Tail 25
}
Write-Host "Capturas: $((Get-ChildItem $validation -Filter *.png | Measure-Object).Count), recuentos: $((Get-ChildItem $validation -Filter 'controls-*.txt' | Measure-Object).Count)"
if ($code -eq -2) { Write-Host "Tiempo agotado ($TimeoutMinutes min)."; exit 2 }
Write-Host "Código de salida: $code"
exit $code
