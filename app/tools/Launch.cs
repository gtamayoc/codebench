// Lanza un programa en un escritorio de Windows aparte, dentro de un Job Object (lo usan measure.ps1 y e2e.ps1).
// e2e.ps1 -SameDesktop lo abre en el escritorio actual.
using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;

public sealed class Launch : IDisposable {
    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    struct STARTUPINFO {
        public int cb;
        public string lpReserved, lpDesktop, lpTitle;
        public int dwX, dwY, dwXSize, dwYSize, dwXCountChars, dwYCountChars, dwFillAttribute, dwFlags;
        public short wShowWindow, cbReserved2;
        public IntPtr lpReserved2, hStdInput, hStdOutput, hStdError;
    }
    [StructLayout(LayoutKind.Sequential)]
    struct PROCESS_INFORMATION { public IntPtr hProcess, hThread; public int dwProcessId, dwThreadId; }
    [StructLayout(LayoutKind.Sequential)]
    struct BASIC_LIMITS {
        public long PerProcessUserTimeLimit, PerJobUserTimeLimit;
        public uint LimitFlags;
        public UIntPtr MinimumWorkingSetSize, MaximumWorkingSetSize;
        public uint ActiveProcessLimit;
        public UIntPtr Affinity;
        public uint PriorityClass, SchedulingClass;
    }
    [StructLayout(LayoutKind.Sequential)]
    struct IO_COUNTERS { public ulong a, b, c, d, e, f; }
    [StructLayout(LayoutKind.Sequential)]
    struct EXTENDED_LIMITS {
        public BASIC_LIMITS Basic;
        public IO_COUNTERS Io;
        public UIntPtr ProcessMemoryLimit, JobMemoryLimit, PeakProcessMemoryUsed, PeakJobMemoryUsed;
    }
    [StructLayout(LayoutKind.Sequential)]
    struct RECT { public int left, top, right, bottom; }
    delegate bool EnumProc(IntPtr hwnd, IntPtr l);

    [DllImport("user32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    static extern IntPtr CreateDesktop(string name, string device, IntPtr devmode, int flags, uint access, IntPtr sa);
    [DllImport("user32.dll")] static extern bool CloseDesktop(IntPtr desktop);
    [DllImport("user32.dll")] static extern IntPtr GetThreadDesktop(uint thread);
    [DllImport("kernel32.dll")] static extern uint GetCurrentThreadId();
    [DllImport("user32.dll")] static extern bool EnumDesktopWindows(IntPtr desktop, EnumProc proc, IntPtr l);
    [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr hwnd);
    [DllImport("user32.dll")] static extern bool GetWindowRect(IntPtr hwnd, out RECT rect);
    [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr hwnd, out uint pid);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetWindowText(IntPtr hwnd, StringBuilder text, int max);
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    static extern bool CreateProcess(string app, StringBuilder cmd, IntPtr pa, IntPtr ta, bool inherit, uint flags,
            IntPtr env, string cwd, ref STARTUPINFO si, out PROCESS_INFORMATION pi);
    [DllImport("kernel32.dll", SetLastError = true)] static extern IntPtr CreateJobObject(IntPtr sa, string name);
    [DllImport("kernel32.dll", SetLastError = true)]
    static extern bool SetInformationJobObject(IntPtr job, int infoClass, ref EXTENDED_LIMITS info, int length);
    [DllImport("kernel32.dll", SetLastError = true)]
    static extern bool QueryInformationJobObject(IntPtr job, int infoClass, IntPtr info, int length, IntPtr returned);
    [DllImport("kernel32.dll", SetLastError = true)] static extern bool AssignProcessToJobObject(IntPtr job, IntPtr process);
    [DllImport("kernel32.dll")] static extern bool TerminateJobObject(IntPtr job, uint code);
    [DllImport("kernel32.dll")] static extern uint ResumeThread(IntPtr thread);
    [DllImport("kernel32.dll")] static extern bool TerminateProcess(IntPtr process, uint code);
    [DllImport("kernel32.dll")] static extern bool CloseHandle(IntPtr handle);

    const uint GENERIC_ALL = 0x10000000;
    const uint CREATE_SUSPENDED = 0x4;
    const uint KILL_ON_JOB_CLOSE = 0x2000;
    const int JobObjectBasicProcessIdList = 3;
    const int JobObjectExtendedLimitInformation = 9;
    const int MaxProcesses = 512;

    readonly IntPtr desktop, job;
    readonly bool ownDesktop;
    readonly Stopwatch clock;
    public readonly long StartedEpochMs;

    static Exception Fail(string what) {
        return new Win32Exception(Marshal.GetLastWin32Error(), what + " (" + Marshal.GetLastWin32Error() + ")");
    }

    public Launch(string exe) : this(exe, System.IO.Path.GetDirectoryName(exe)) {
    }

    public Launch(string exe, string folder) : this(exe, folder, true) {
    }

    public Launch(string exe, string folder, bool ownDesktop) {
        this.ownDesktop = ownDesktop;
        string name = ownDesktop ? "codebench-" + Guid.NewGuid().ToString("N") : null;
        desktop = ownDesktop
                ? CreateDesktop(name, null, IntPtr.Zero, 0, GENERIC_ALL, IntPtr.Zero)
                : GetThreadDesktop(GetCurrentThreadId());
        if (desktop == IntPtr.Zero) throw Fail("CreateDesktop");
        job = CreateJobObject(IntPtr.Zero, null);
        if (job == IntPtr.Zero) throw Fail("CreateJobObject");
        EXTENDED_LIMITS limits = new EXTENDED_LIMITS();
        limits.Basic.LimitFlags = KILL_ON_JOB_CLOSE;
        if (!SetInformationJobObject(job, JobObjectExtendedLimitInformation, ref limits, Marshal.SizeOf(limits)))
            throw Fail("SetInformationJobObject");
        STARTUPINFO si = new STARTUPINFO();
        si.cb = Marshal.SizeOf(typeof(STARTUPINFO));
        si.lpDesktop = name;
        PROCESS_INFORMATION pi;
        StartedEpochMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        clock = Stopwatch.StartNew();
        if (!CreateProcess(null, new StringBuilder("\"" + exe + "\""), IntPtr.Zero, IntPtr.Zero, false, CREATE_SUSPENDED,
                IntPtr.Zero, folder, ref si, out pi))
            throw Fail("CreateProcess");
        try {
            if (!AssignProcessToJobObject(job, pi.hProcess)) {
                TerminateProcess(pi.hProcess, 1);
                throw Fail("AssignProcessToJobObject");
            }
            ResumeThread(pi.hThread);
        } finally {
            CloseHandle(pi.hThread);
            CloseHandle(pi.hProcess);
        }
    }

    public int[] Pids() {
        int size = 8 + IntPtr.Size * MaxProcesses;
        IntPtr buffer = Marshal.AllocHGlobal(size);
        try {
            if (!QueryInformationJobObject(job, JobObjectBasicProcessIdList, buffer, size, IntPtr.Zero))
                throw Fail("QueryInformationJobObject");
            int count = Marshal.ReadInt32(buffer, 4);
            int[] pids = new int[count];
            for (int i = 0; i < count; i++) pids[i] = (int) Marshal.ReadIntPtr(buffer, 8 + i * IntPtr.Size).ToInt64();
            return pids;
        } finally {
            Marshal.FreeHGlobal(buffer);
        }
    }

    /**
     * Milisegundos desde el arranque hasta la primera ventana visible de la aplicación
     * con al menos ese ancho.
     */
    public double WaitForWindow(int minWidth, int timeoutMs) {
        var wait = Stopwatch.StartNew();
        while (wait.ElapsedMilliseconds < timeoutMs) {
            var pids = new HashSet<int>(Pids());
            if (pids.Count == 0) throw new InvalidOperationException("La aplicación terminó sin mostrar ventana.");
            bool found = false;
            EnumDesktopWindows(desktop, (hwnd, l) => {
                uint pid;
                GetWindowThreadProcessId(hwnd, out pid);
                RECT r;
                if (pids.Contains((int) pid) && IsWindowVisible(hwnd)
                        && GetWindowRect(hwnd, out r) && r.right - r.left >= minWidth && r.bottom - r.top >= 200) {
                    found = true;
                }
                return true;
            }, IntPtr.Zero);
            if (found) return clock.Elapsed.TotalMilliseconds;
            Thread.Sleep(5);
        }
        throw new TimeoutException("No apareció la ventana esperada. Ventanas visibles: " + Describe());
    }

    /** Ventanas visibles del escritorio aparte: proceso, título y tamaño. */
    public string Describe() {
        var text = new StringBuilder();
        EnumDesktopWindows(desktop, (hwnd, l) => {
            uint pid;
            GetWindowThreadProcessId(hwnd, out pid);
            RECT r;
            var title = new StringBuilder(256);
            GetWindowText(hwnd, title, 256);
            if (IsWindowVisible(hwnd) && GetWindowRect(hwnd, out r))
                text.AppendFormat("[{0} '{1}' {2}x{3}]", pid, title, r.right - r.left, r.bottom - r.top);
            return true;
        }, IntPtr.Zero);
        return text.ToString();
    }

    /** Cierra solo los procesos del job y espera a que desaparezcan. */
    public void Dispose() {
        TerminateJobObject(job, 0);
        var wait = Stopwatch.StartNew();
        while (Pids().Length > 0 && wait.ElapsedMilliseconds < 15000) Thread.Sleep(20);
        CloseHandle(job);
        if (ownDesktop) CloseDesktop(desktop);
    }
}
