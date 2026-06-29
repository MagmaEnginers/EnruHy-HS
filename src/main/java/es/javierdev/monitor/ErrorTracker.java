package es.javierdev.monitor;

import com.hypixel.hytale.logger.backend.HytaleLoggerBackend;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.LogRecord;

/**
 * ErrorTracker — Captura todos los logs del servidor en tiempo real.
 *
 * API real de Hytale:
 *   HytaleLoggerBackend.subscribe(CopyOnWriteArrayList<LogRecord>)
 *   HytaleLoggerBackend.unsubscribe(CopyOnWriteArrayList<LogRecord>)
 *
 * Límites configurables por variable de entorno (Pterodactyl):
 *   MONITOR_MAX_ERRORS  — máx entradas WARNING+SEVERE  (por defecto: -1 = sin límite)
 *   MONITOR_MAX_LOGS    — máx entradas de todos los niveles (por defecto: -1 = sin límite)
 *
 *   -1 o 0 = sin límite, guarda todo desde que arrancó el plugin.
 *   Ejemplo con tope: MONITOR_MAX_ERRORS=5000
 */
public class ErrorTracker {

    // -1 = sin límite
    private static final int MAX_ERRORS = resolveLimit("MONITOR_MAX_ERRORS", -1);
    private static final int MAX_ALL    = resolveLimit("MONITOR_MAX_LOGS",   -1);

    private static int resolveLimit(String envVar, int defaultValue) {
        String val = System.getenv(envVar);
        if (val == null || val.isBlank()) return defaultValue;
        try {
            int parsed = Integer.parseInt(val.trim());
            return parsed <= 0 ? -1 : parsed;
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /** Recorta el buffer solo si hay límite activo. */
    private static void applyLimit(List<?> list, int max) {
        if (max > 0) {
            while (list.size() > max) list.remove(list.size() - 1);
        }
    }

    // ─── Buffers ──────────────────────────────────────────────────────────────
    // Lista que Hytale rellena directamente al hacer subscribe
    private final CopyOnWriteArrayList<LogRecord> incoming = new CopyOnWriteArrayList<>();

    // Buffers procesados (más reciente primero)
    private final List<Map<String, Object>> errors  = new CopyOnWriteArrayList<>();
    private final List<Map<String, Object>> allLogs = new CopyOnWriteArrayList<>();

    // ─── Attach / detach ─────────────────────────────────────────────────────

    public void attach() {
        HytaleLoggerBackend.subscribe(incoming);
    }

    public void detach() {
        HytaleLoggerBackend.unsubscribe(incoming);
        incoming.clear();
    }

    // ─── Drenado ─────────────────────────────────────────────────────────────

    private void drain() {
        if (incoming.isEmpty()) return;

        List<LogRecord> batch = new ArrayList<>(incoming);
        incoming.removeAll(batch);

        for (LogRecord record : batch) {
            if (record == null) continue;

            Map<String, Object> entry = buildEntry(record);

            allLogs.add(0, entry);
            applyLimit(allLogs, MAX_ALL);

            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                errors.add(0, entry);
                applyLimit(errors, MAX_ERRORS);
            }
        }
    }

    // ─── Construcción de entrada ─────────────────────────────────────────────

    private Map<String, Object> buildEntry(LogRecord record) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id",         System.nanoTime());
        entry.put("timestamp",  record.getMillis());
        entry.put("level",      levelName(record.getLevel()));
        entry.put("source",     resolveSource(record));
        entry.put("message",    safeMessage(record));
        entry.put("stackTrace", formatThrowable(record.getThrown()));
        return entry;
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private String levelName(Level level) {
        if (level == null) return "INFO";
        int v = level.intValue();
        if (v >= Level.SEVERE.intValue())  return "SEVERE";
        if (v >= Level.WARNING.intValue()) return "WARNING";
        if (v >= Level.INFO.intValue())    return "INFO";
        return "DEBUG";
    }

    private String resolveSource(LogRecord r) {
        String name = r.getLoggerName();
        if (name != null && !name.isBlank()) return name;
        String cls = r.getSourceClassName();
        return cls != null ? cls : "hytale-server";
    }

    private String safeMessage(LogRecord r) {
        try {
            String msg = r.getMessage();
            return msg != null ? msg : "";
        } catch (Exception e) {
            return "(mensaje no disponible)";
        }
    }

    private String formatThrowable(Throwable t) {
        if (t == null) return "";
        StringBuilder sb = new StringBuilder(t.toString()).append("\n");
        for (StackTraceElement el : t.getStackTrace()) {
            sb.append("  at ").append(el).append("\n");
            if (sb.length() > 4000) { sb.append("  ...(truncado)"); break; }
        }
        return sb.toString().trim();
    }

    // ─── Getters ─────────────────────────────────────────────────────────────

    public List<Map<String, Object>> getEntries(String levelFilter, String logType) {
        drain();

        List<Map<String, Object>> source =
                "all".equalsIgnoreCase(logType) ? allLogs : errors;

        if (levelFilter == null || levelFilter.isBlank()) {
            return Collections.unmodifiableList(new ArrayList<>(source));
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> e : source) {
            if (levelFilter.equalsIgnoreCase(String.valueOf(e.get("level")))) {
                result.add(e);
            }
        }
        return result;
    }

    public List<Map<String, Object>> getEntries(String levelFilter) {
        return getEntries(levelFilter, "errors");
    }

    public int  getCount()    { drain(); return errors.size(); }
    public int  getAllCount()  { drain(); return allLogs.size(); }
    public void clear()       { errors.clear(); }
    public void clearAll()    { errors.clear(); allLogs.clear(); }
}