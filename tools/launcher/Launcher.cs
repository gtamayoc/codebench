// CodeBench.exe - lanzador portable.
// Lo genera tools\build-export.ps1. Lleva al final un paquete (zip) con la aplicacion:
// runtime de Java, jars y ayuda. La primera vez extrae el paquete en
// %LOCALAPPDATA%\CodeBench\runtime\<version> y arranca la aplicacion con la carpeta
// de este .exe como directorio de trabajo: workspace, logs y runs quedan junto al .exe.

using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Text;
using System.Threading;
using System.Windows.Forms;

internal static class Program
{
    // Trailer al final del archivo: [longitud del paquete int64 little-endian][marca ASCII].
    private const string Marker = "CBPAYLD1";
    private const int TrailerSize = 16;

    [STAThread]
    private static void Main()
    {
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        try
        {
            Run();
        }
        catch (Exception ex)
        {
            MessageBox.Show(
                "No se pudo abrir CodeBench.\r\n\r\n" + ex.Message,
                "CodeBench", MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
    }

    private static void Run()
    {
        string exePath = Assembly.GetExecutingAssembly().Location;
        string appDir = Path.GetDirectoryName(exePath);
        string cacheRoot = Path.Combine(LocalAppData(), "CodeBench", "runtime");
        string versionDir = Path.Combine(cacheRoot, BuildInfo.BuildId);

        if (!IsReady(versionDir))
        {
            long offset;
            long length;
            FindPayload(exePath, out offset, out length);
            ExtractWithProgress(exePath, offset, length, cacheRoot, versionDir);
        }

        string dataDir = ChooseDataDir(appDir);
        var psi = new ProcessStartInfo(Path.Combine(versionDir, "CodeBench.exe"))
        {
            WorkingDirectory = dataDir,
            UseShellExecute = false
        };
        Process.Start(psi);
    }

    private static string LocalAppData()
    {
        return Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
    }

    private static bool IsReady(string versionDir)
    {
        return File.Exists(Path.Combine(versionDir, ".ok"))
            && File.Exists(Path.Combine(versionDir, "CodeBench.exe"));
    }

    private static Exception Broken()
    {
        return new InvalidDataException(
            "El paquete de CodeBench no es válido o está incompleto. Genere de nuevo CodeBench.exe.");
    }

    private static void FindPayload(string exePath, out long offset, out long length)
    {
        using (var fs = new FileStream(exePath, FileMode.Open, FileAccess.Read, FileShare.Read))
        {
            if (fs.Length <= TrailerSize) throw Broken();
            fs.Seek(-TrailerSize, SeekOrigin.End);
            byte[] trailer = new byte[TrailerSize];
            ReadExactly(fs, trailer);
            if (Encoding.ASCII.GetString(trailer, 8, 8) != Marker) throw Broken();
            length = BitConverter.ToInt64(trailer, 0);
            offset = fs.Length - TrailerSize - length;
            if (length <= 0 || offset <= 0) throw Broken();
        }
    }

    private static void ReadExactly(Stream stream, byte[] buffer)
    {
        int done = 0;
        while (done < buffer.Length)
        {
            int n = stream.Read(buffer, done, buffer.Length - done);
            if (n <= 0) throw new EndOfStreamException();
            done += n;
        }
    }

    private static void ExtractWithProgress(string exePath, long offset, long length,
                                            string cacheRoot, string versionDir)
    {
        Exception failure = null;
        using (var form = new ProgressForm(exePath))
        {
            form.Shown += delegate
            {
                var worker = new Thread(() =>
                {
                    try
                    {
                        ExtractOnce(exePath, offset, length, cacheRoot, versionDir);
                    }
                    catch (Exception ex)
                    {
                        failure = ex;
                    }
                    finally
                    {
                        form.BeginInvoke(new Action(form.Close));
                    }
                });
                worker.IsBackground = true;
                worker.Start();
            };
            Application.Run(form);
        }
        if (failure != null) throw failure;
    }

    // Un solo proceso extrae cada version; los demas esperan y reutilizan el resultado.
    private static void ExtractOnce(string exePath, long offset, long length,
                                    string cacheRoot, string versionDir)
    {
        Directory.CreateDirectory(cacheRoot);
        using (var mutex = new Mutex(false, "Local\\CodeBench-Extract-" + BuildInfo.BuildId))
        {
            bool owned;
            try
            {
                owned = mutex.WaitOne();
            }
            catch (AbandonedMutexException)
            {
                owned = true;
            }
            try
            {
                if (IsReady(versionDir)) return;
                ExtractPayload(exePath, offset, length, versionDir);
                RemoveOldVersions(cacheRoot, versionDir);
            }
            finally
            {
                if (owned) mutex.ReleaseMutex();
            }
        }
    }

    private static void ExtractPayload(string exePath, long offset, long length, string versionDir)
    {
        // Se extrae en una carpeta temporal y luego se renombra: nunca queda una version a medias.
        string tmp = versionDir + ".tmp-" + Guid.NewGuid().ToString("N");
        Directory.CreateDirectory(tmp);
        try
        {
            string root = Path.GetFullPath(tmp) + Path.DirectorySeparatorChar;
            using (var file = new FileStream(exePath, FileMode.Open, FileAccess.Read, FileShare.Read, 1 << 16))
            using (var slice = new SliceStream(file, offset, length))
            using (var zip = new ZipArchive(slice, ZipArchiveMode.Read))
            {
                foreach (ZipArchiveEntry entry in zip.Entries)
                {
                    string rel = entry.FullName.Replace('/', Path.DirectorySeparatorChar);
                    string dest = Path.GetFullPath(Path.Combine(tmp, rel));
                    if (!dest.StartsWith(root, StringComparison.OrdinalIgnoreCase))
                        throw new InvalidDataException("Ruta no válida en el paquete: " + entry.FullName);
                    if (string.IsNullOrEmpty(entry.Name))
                    {
                        Directory.CreateDirectory(dest);
                        continue;
                    }
                    Directory.CreateDirectory(Path.GetDirectoryName(dest));
                    entry.ExtractToFile(dest, true);
                }
            }
            File.WriteAllText(Path.Combine(tmp, ".ok"), BuildInfo.BuildId, Encoding.ASCII);
            if (Directory.Exists(versionDir)) Directory.Delete(versionDir, true);
            Directory.Move(tmp, versionDir);
        }
        catch
        {
            TryDeleteDir(tmp);
            throw;
        }
    }

    // Conserva la version actual y la anterior; borra el resto y los temporales viejos.
    private static void RemoveOldVersions(string cacheRoot, string current)
    {
        DirectoryInfo[] dirs = new DirectoryInfo(cacheRoot).GetDirectories();
        Array.Sort(dirs, (a, b) => b.LastWriteTime.CompareTo(a.LastWriteTime));
        int kept = 0;
        foreach (DirectoryInfo d in dirs)
        {
            if (d.Name.Contains(".tmp-"))
            {
                if (d.LastWriteTime < DateTime.Now.AddDays(-1)) TryDeleteDir(d.FullName);
                continue;
            }
            if (d.FullName.Equals(current, StringComparison.OrdinalIgnoreCase)) { kept++; continue; }
            if (kept < 2) { kept++; continue; }
            TryDeleteDir(d.FullName);
        }
    }

    private static void TryDeleteDir(string path)
    {
        try { Directory.Delete(path, true); }
        catch (Exception) { }
    }

    private static string ChooseDataDir(string appDir)
    {
        if (CanWrite(appDir)) return appDir;
        string fallback = Path.Combine(LocalAppData(), "CodeBench", "data");
        bool first = !Directory.Exists(fallback);
        Directory.CreateDirectory(fallback);
        if (first)
        {
            MessageBox.Show(
                "La carpeta donde está CodeBench no permite escribir.\r\n\r\n" +
                "Los datos (workspace y logs) se guardarán en:\r\n" + fallback,
                "CodeBench", MessageBoxButtons.OK, MessageBoxIcon.Information);
        }
        return fallback;
    }

    private static bool CanWrite(string dir)
    {
        try
        {
            string probe = Path.Combine(dir, ".cb-escritura-" + Guid.NewGuid().ToString("N") + ".tmp");
            using (File.Create(probe)) { }
            File.Delete(probe);
            return true;
        }
        catch (Exception)
        {
            return false;
        }
    }

    // Ventana de progreso: solo aparece cuando hay que extraer (primer arranque de cada version).
    private sealed class ProgressForm : Form
    {
        public ProgressForm(string exePath)
        {
            Text = "CodeBench";
            try { Icon = Icon.ExtractAssociatedIcon(exePath); } catch (Exception) { }
            StartPosition = FormStartPosition.CenterScreen;
            FormBorderStyle = FormBorderStyle.FixedSingle;
            MaximizeBox = false;
            MinimizeBox = false;
            ControlBox = false;
            ShowInTaskbar = true;
            ClientSize = new Size(440, 128);
            BackColor = Color.FromArgb(0x11, 0x12, 0x14);
            ForeColor = Color.FromArgb(0xA9, 0xB7, 0xC6);
            Font = new Font("Segoe UI", 9.5f);

            var title = new Label
            {
                Text = "Preparando CodeBench...",
                Font = new Font("Segoe UI Semibold", 11f),
                AutoSize = true,
                Location = new Point(20, 18)
            };
            var detail = new Label
            {
                Text = "Solo ocurre la primera vez que se abre esta versión.",
                AutoSize = true,
                Location = new Point(20, 50)
            };
            var bar = new ProgressBar
            {
                Style = ProgressBarStyle.Marquee,
                MarqueeAnimationSpeed = 25,
                Location = new Point(20, 88),
                Size = new Size(400, 14)
            };
            Controls.Add(title);
            Controls.Add(detail);
            Controls.Add(bar);
        }
    }

    // Vista de solo lectura de un tramo del propio .exe (para leer el zip sin copiarlo).
    private sealed class SliceStream : Stream
    {
        private readonly Stream _inner;
        private readonly long _start;
        private readonly long _length;
        private long _pos;

        public SliceStream(Stream inner, long start, long length)
        {
            _inner = inner;
            _start = start;
            _length = length;
            _pos = 0;
        }

        public override bool CanRead { get { return true; } }
        public override bool CanSeek { get { return true; } }
        public override bool CanWrite { get { return false; } }
        public override long Length { get { return _length; } }

        public override long Position
        {
            get { return _pos; }
            set { _pos = value; }
        }

        public override void Flush() { }

        public override int Read(byte[] buffer, int offset, int count)
        {
            long left = _length - _pos;
            if (left <= 0) return 0;
            if (count > left) count = (int)left;
            _inner.Position = _start + _pos;
            int n = _inner.Read(buffer, offset, count);
            _pos += n;
            return n;
        }

        public override long Seek(long offset, SeekOrigin origin)
        {
            long target;
            switch (origin)
            {
                case SeekOrigin.Begin: target = offset; break;
                case SeekOrigin.Current: target = _pos + offset; break;
                default: target = _length + offset; break;
            }
            if (target < 0 || target > _length) throw new IOException("Posición fuera del paquete.");
            _pos = target;
            return _pos;
        }

        public override void SetLength(long value) { throw new NotSupportedException(); }
        public override void Write(byte[] buffer, int offset, int count) { throw new NotSupportedException(); }
    }
}
