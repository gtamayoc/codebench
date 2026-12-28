package codebench.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Historial de ejecuciones en SQLite (workspace\history.db). Requiere el driver sqlite-jdbc en lib\.
 * Si el driver o la base no están disponibles, {@link #open} devuelve null y la app sigue sin historial.
 */
public final class History {

    private final String url;

    private History(String url) {
        this.url = url;
    }

    /** Abre (o crea) la base de datos. Devuelve null si no se puede usar, y lo registra. */
    public static History open(Path dbFile) {
        History history = new History("jdbc:sqlite:" + dbFile.toAbsolutePath());
        try {
            Files.createDirectories(dbFile.toAbsolutePath().getParent());
        } catch (IOException e) {
            AppLog.error("No se pudo crear la carpeta del historial", e);
            return null;
        }
        try (Connection c = DriverManager.getConnection(history.url);
             Statement s = c.createStatement()) {
            s.executeUpdate("PRAGMA journal_mode=WAL");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS executions ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "session_id TEXT NOT NULL, "
                    + "created_at INTEGER NOT NULL, "
                    + "kind TEXT NOT NULL, "
                    + "status TEXT NOT NULL, "
                    + "summary TEXT, "
                    + "compile_ms REAL, "
                    + "run_ms REAL, "
                    + "jvm_ms REAL, "
                    + "heap_used_bytes INTEGER, "
                    + "heap_max_bytes INTEGER, "
                    + "jvm_used_bytes INTEGER)");
            return history;
        } catch (SQLException e) {
            AppLog.error("Historial no disponible (¿falta lib\\sqlite-jdbc?)", e);
            return null;
        }
    }

    /** Registra una ejecución. Los valores no disponibles deben pasarse como null. */
    public void record(String sessionId, String kind, String status, String summary,
                       Double compileMs, Double runMs, Double jvmMs,
                       Long heapUsedBytes, Long heapMaxBytes, Long jvmUsedBytes) {
        String sql = "INSERT INTO executions (session_id, created_at, kind, status, summary, "
                + "compile_ms, run_ms, jvm_ms, heap_used_bytes, heap_max_bytes, jvm_used_bytes) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = DriverManager.getConnection(url);
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, sessionId);
            ps.setLong(2, System.currentTimeMillis());
            ps.setString(3, kind);
            ps.setString(4, status);
            ps.setString(5, summary);
            setDouble(ps, 6, compileMs);
            setDouble(ps, 7, runMs);
            setDouble(ps, 8, jvmMs);
            setLong(ps, 9, heapUsedBytes);
            setLong(ps, 10, heapMaxBytes);
            setLong(ps, 11, jvmUsedBytes);
            ps.executeUpdate();
        } catch (SQLException e) {
            AppLog.error("No se pudo registrar la ejecución en el historial", e);
        }
    }

    /** Número de ejecuciones guardadas de una sesión. */
    public int count(String sessionId) {
        try (Connection c = DriverManager.getConnection(url);
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM executions WHERE session_id = ?")) {
            ps.setString(1, sessionId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            AppLog.error("No se pudo consultar el historial", e);
            return 0;
        }
    }

    private static void setDouble(PreparedStatement ps, int index, Double value) throws SQLException {
        if (value == null) {
            ps.setNull(index, java.sql.Types.REAL);
        } else {
            ps.setDouble(index, value);
        }
    }

    private static void setLong(PreparedStatement ps, int index, Long value) throws SQLException {
        if (value == null) {
            ps.setNull(index, java.sql.Types.INTEGER);
        } else {
            ps.setLong(index, value);
        }
    }
}
