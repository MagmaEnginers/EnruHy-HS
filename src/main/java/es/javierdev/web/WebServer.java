package es.javierdev.web;

import com.google.gson.Gson;
import com.hypixel.hytale.logger.HytaleLogger;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import es.javierdev.monitor.AutoOptimizer;
import es.javierdev.monitor.ErrorTracker;
import es.javierdev.monitor.ServerStats;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * WebServer — Servidor HTTP embebido con autenticación segura.
 *
 * Endpoints protegidos:
 *   GET  /                  → Panel HTML
 *   GET  /api/stats         → Métricas + jugadores + historial
 *   GET  /api/errors        → Log de errores (?type=all, ?level=SEVERE|WARNING|INFO)
 *   GET  /api/optimizer     → Log de acciones del AutoOptimizer
 *   GET  /api/threads       → Snapshot de hilos (deadlock, bloqueados, top 15)
 *   POST /api/gc            → GC manual → { ok, freedMB, ramNow }
 *   POST /api/errors/clear  → Limpiar errores (?all=true para limpiar todo)
 *
 * Endpoints públicos:
 *   GET  /auth/login        → Página de login
 *   POST /auth/login        → Procesar credenciales
 *   GET  /auth/logout       → Invalidar sesión
 */
public class WebServer {

    private static final HytaleLogger LOGGER     = HytaleLogger.forEnclosingClass();
    private static final String       COOKIE_NAME = "sm_session";

    private final int           port;
    private final ServerStats   stats;
    private final ErrorTracker  errorTracker;
    private final AutoOptimizer optimizer;
    private final AuthManager   auth;
    private final Gson          gson = new Gson();

    private HttpServer server;

    public WebServer(int port, ServerStats stats, ErrorTracker errorTracker, AutoOptimizer optimizer) {
        this.port         = port;
        this.stats        = stats;
        this.errorTracker = errorTracker;
        this.optimizer    = optimizer;
        this.auth         = new AuthManager();
    }

    // ─── Arranque / parada ────────────────────────────────────────────────────

    public void start() {
        try {
            server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 32);

            // Públicos
            server.createContext("/auth/login",       this::handleAuthLogin);
            server.createContext("/auth/logout",      this::handleAuthLogout);

            // Protegidos
            server.createContext("/api/stats",        this::handleStats);
            server.createContext("/api/errors",       this::handleErrors);
            server.createContext("/api/optimizer",    this::handleOptimizer);
            server.createContext("/api/threads",      this::handleThreads);
            server.createContext("/api/gc-stats",     this::handleGcStats);
            server.createContext("/api/gc",           this::handleGc);
            server.createContext("/api/errors/clear", this::handleClearErrors);
            server.createContext("/",                 this::handleRoot);

            server.setExecutor(null);
            server.start();
            LOGGER.atInfo().log("[ServerMonitor] WebServer activo — http://0.0.0.0:%d | Auth: %s",
                    port, auth.isAuthEnabled() ? "ON" : "OFF (define MONITOR_PASSWORD)");
        } catch (IOException e) {
            LOGGER.atSevere().log("[ServerMonitor] Error al iniciar WebServer puerto %d: %s",
                    port, e.getMessage());
        }
    }

    public void stop() {
        if (server != null) {
            server.stop(1);
            LOGGER.atInfo().log("[ServerMonitor] WebServer detenido.");
        }
    }

    // ─── Auth ─────────────────────────────────────────────────────────────────

    private void handleAuthLogin(HttpExchange ex) throws IOException {
        String ip = getClientIp(ex);

        if ("GET".equals(ex.getRequestMethod())) {
            long lockSecs = auth.getLockoutRemainingSeconds(ip);
            sendHtml(ex, 200, LoginHtml.generate(null, auth.getRemainingAttempts(ip), lockSecs));
            return;
        }

        if ("POST".equals(ex.getRequestMethod())) {
            long lockSecs = auth.getLockoutRemainingSeconds(ip);
            if (lockSecs > 0) {
                sendHtml(ex, 429, LoginHtml.generate(null, 0, lockSecs));
                return;
            }

            Map<String, String> form = parseFormBody(ex);
            String token = auth.login(ip, form.getOrDefault("user", ""), form.getOrDefault("pass", ""));

            if (token != null) {
                ex.getResponseHeaders().set("Set-Cookie",
                        "%s=%s; Path=/; HttpOnly; SameSite=Strict; Max-Age=%d"
                                .formatted(COOKIE_NAME, token, 8 * 3600));
                sendRedirect(ex, "/");
            } else {
                long newLock   = auth.getLockoutRemainingSeconds(ip);
                int  remaining = auth.getRemainingAttempts(ip);
                sendHtml(ex, 401, LoginHtml.generate(
                        newLock > 0 ? null : "Credenciales incorrectas.", remaining, newLock));
            }
            return;
        }
        send405(ex);
    }

    private void handleAuthLogout(HttpExchange ex) throws IOException {
        auth.logout(extractToken(ex));
        ex.getResponseHeaders().set("Set-Cookie",
                COOKIE_NAME + "=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0");
        sendRedirect(ex, "/auth/login");
    }

    // ─── Panel ────────────────────────────────────────────────────────────────

    private void handleRoot(HttpExchange ex) throws IOException {
        if (!"GET".equals(ex.getRequestMethod())) { send405(ex); return; }
        if (!checkAuth(ex)) return;
        sendHtml(ex, 200, DashboardHtml.generate(port));
    }

    // ─── API ──────────────────────────────────────────────────────────────────

    private void handleStats(HttpExchange ex) throws IOException {
        if (!"GET".equals(ex.getRequestMethod())) { send405(ex); return; }
        if (!checkAuth(ex)) return;

        Map<String, Object> p = new LinkedHashMap<>();
        p.put("ramUsedMB",   stats.getRamUsedMB());
        p.put("ramTotalMB",  stats.getRamTotalMB());
        p.put("ramPercent",  stats.getRamPercent());
        p.put("cpuPercent",  stats.getCpuPercent());
        p.put("tps",         stats.getTps());
        p.put("tpsMode",     stats.isUsingTickHook() ? "real" : "estimado");
        p.put("uptime",      stats.getUptimeFormatted());
        p.put("players",     stats.getPlayerCount());
        p.put("playerList",  stats.getPlayers());
        p.put("history",     stats.getHistory());
        p.put("errorCount",  errorTracker.getCount());
        p.put("allLogCount", errorTracker.getAllCount());
        sendJson(ex, 200, p);
    }

    private void handleErrors(HttpExchange ex) throws IOException {
        if (!"GET".equals(ex.getRequestMethod())) { send405(ex); return; }
        if (!checkAuth(ex)) return;

        String level = queryParam(ex, "level");
        String type  = queryParam(ex, "type");
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("errors", errorTracker.getEntries(level, type));
        p.put("total",  errorTracker.getCount());
        sendJson(ex, 200, p);
    }

    private void handleOptimizer(HttpExchange ex) throws IOException {
        if (!"GET".equals(ex.getRequestMethod())) { send405(ex); return; }
        if (!checkAuth(ex)) return;
        sendJson(ex, 200, Map.of("actions",
                optimizer != null ? optimizer.getActionLog() : List.of()));
    }

    private void handleThreads(HttpExchange ex) throws IOException {
        if (!"GET".equals(ex.getRequestMethod())) { send405(ex); return; }
        if (!checkAuth(ex)) return;
        sendJson(ex, 200,
                optimizer != null ? optimizer.getThreadSnapshot()
                        : Map.of("error", "optimizer no disponible"));
    }

    private void handleGcStats(HttpExchange ex) throws IOException {
        if (!"GET".equals(ex.getRequestMethod())) { send405(ex); return; }
        if (!checkAuth(ex)) return;
        sendJson(ex, 200, Map.of("collectors",
                optimizer != null ? optimizer.getGcSnapshot() : List.of()));
    }

    private void handleGc(HttpExchange ex) throws IOException {
        if (!"POST".equals(ex.getRequestMethod())) { send405(ex); return; }
        if (!checkAuth(ex)) return;
        long freed = optimizer != null ? optimizer.forceGC() : 0L;
        sendJson(ex, 200, Map.of("ok", true, "freedMB", freed, "ramNow", stats.getRamUsedMB()));
    }

    private void handleClearErrors(HttpExchange ex) throws IOException {
        if (!"POST".equals(ex.getRequestMethod())) { send405(ex); return; }
        if (!checkAuth(ex)) return;
        String all = queryParam(ex, "all");
        if ("true".equals(all)) errorTracker.clearAll();
        else                    errorTracker.clear();
        sendJson(ex, 200, Map.of("ok", true));
    }

    // ─── Auth helpers ─────────────────────────────────────────────────────────

    private boolean checkAuth(HttpExchange ex) throws IOException {
        if (!auth.isAuthEnabled()) return true;
        if (auth.isValidToken(extractToken(ex))) return true;

        if (ex.getRequestURI().getPath().startsWith("/api/")) {
            sendJson(ex, 401, Map.of("error", "No autenticado", "redirect", "/auth/login"));
        } else {
            sendRedirect(ex, "/auth/login");
        }
        return false;
    }

    private String extractToken(HttpExchange ex) {
        String header = ex.getRequestHeaders().getFirst("X-Auth-Token");
        if (header != null && !header.isBlank()) return header.trim();

        String cookies = ex.getRequestHeaders().getFirst("Cookie");
        if (cookies == null) return null;
        for (String part : cookies.split(";")) {
            String t = part.trim();
            if (t.startsWith(COOKIE_NAME + "=")) return t.substring(COOKIE_NAME.length() + 1);
        }
        return null;
    }

    private String getClientIp(HttpExchange ex) {
        String forwarded = ex.getRequestHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) return forwarded.split(",")[0].trim();
        return ex.getRemoteAddress().getAddress().getHostAddress();
    }

    // ─── Parsing ──────────────────────────────────────────────────────────────

    private Map<String, String> parseFormBody(HttpExchange ex) throws IOException {
        Map<String, String> result = new HashMap<>();
        try (InputStream is = ex.getRequestBody()) {
            String body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            for (String pair : body.split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2) {
                    result.put(
                            URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                            URLDecoder.decode(kv[1], StandardCharsets.UTF_8));
                }
            }
        }
        return result;
    }

    private String queryParam(HttpExchange ex, String key) {
        String q = ex.getRequestURI().getQuery();
        if (q == null) return null;
        for (String p : q.split("&")) {
            if (p.startsWith(key + "=")) return p.substring(key.length() + 1);
        }
        return null;
    }

    // ─── Response helpers ─────────────────────────────────────────────────────

    private void securityHeaders(HttpExchange ex) {
        var h = ex.getResponseHeaders();
        h.set("X-Frame-Options",        "DENY");
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy",        "no-referrer");
        h.set("Cache-Control",          "no-store, no-cache, must-revalidate");
        h.set("X-XSS-Protection",       "1; mode=block");
    }

    private void sendHtml(HttpExchange ex, int code, String html) throws IOException {
        byte[] body = html.getBytes(StandardCharsets.UTF_8);
        securityHeaders(ex);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.sendResponseHeaders(code, body.length);
        ex.getResponseBody().write(body);
        ex.close();
    }

    private void sendJson(HttpExchange ex, int code, Object obj) throws IOException {
        byte[] body = gson.toJson(obj).getBytes(StandardCharsets.UTF_8);
        securityHeaders(ex);
        ex.getResponseHeaders().set("Content-Type",                 "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Access-Control-Allow-Origin",  "*");
        ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        ex.sendResponseHeaders(code, body.length);
        ex.getResponseBody().write(body);
        ex.close();
    }

    private void sendRedirect(HttpExchange ex, String location) throws IOException {
        securityHeaders(ex);
        ex.getResponseHeaders().set("Location", location);
        ex.sendResponseHeaders(302, -1);
        ex.close();
    }

    private void send405(HttpExchange ex) throws IOException {
        ex.sendResponseHeaders(405, -1);
        ex.close();
    }
}