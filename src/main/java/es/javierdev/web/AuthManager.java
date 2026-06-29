package es.javierdev.web;

import com.hypixel.hytale.logger.HytaleLogger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * AuthManager — Gestión de autenticación segura para el panel web.
 *
 * Seguridad implementada:
 *  1. Contraseña por variable de entorno (MONITOR_PASSWORD) — nunca en código
 *  2. La contraseña se hashea con SHA-256 + salt al arrancar; el plaintext
 *     se descarta inmediatamente de memoria
 *  3. Tokens de sesión: 32 bytes aleatorios (SecureRandom) → hex 64 chars
 *  4. Expiración de sesión configurable (por defecto 8 horas)
 *  5. Rate limiting: máx 5 intentos fallidos por IP → bloqueo 15 minutos
 *  6. Constant-time comparison para prevenir timing attacks
 *  7. Limpieza automática de sesiones y bloqueos expirados cada 5 minutos
 *
 * Variables de entorno:
 *   MONITOR_PASSWORD  — contraseña del panel (OBLIGATORIA)
 *   MONITOR_USER      — nombre de usuario (por defecto: "admin")
 *   MONITOR_SESSION_H — duración de sesión en horas (por defecto: 8)
 */
public class AuthManager {

    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();

    // ─── Configuración ────────────────────────────────────────────────────────
    private static final int  MAX_ATTEMPTS      = 5;
    private static final long LOCKOUT_MS        = 15 * 60 * 1000L; // 15 minutos
    private static final int  TOKEN_BYTES        = 32;
    private static final long CLEANUP_INTERVAL_MS = 5 * 60 * 1000L;

    private final String   expectedUser;
    private final byte[]   passwordSalt;
    private final byte[]   passwordHash;   // SHA-256(salt + password)
    private final long     sessionDurationMs;
    private final boolean  authEnabled;    // false si no hay MONITOR_PASSWORD

    // ─── Estado de sesiones ───────────────────────────────────────────────────
    // token → expiry timestamp
    private final ConcurrentHashMap<String, Long> activeSessions = new ConcurrentHashMap<>();

    // ─── Rate limiting por IP ─────────────────────────────────────────────────
    // IP → [intentos fallidos, timestamp primer intento]
    private final ConcurrentHashMap<String, long[]> failedAttempts = new ConcurrentHashMap<>();
    // IP → timestamp de desbloqueo
    private final ConcurrentHashMap<String, Long> lockedIps = new ConcurrentHashMap<>();

    private final SecureRandom rng = new SecureRandom();

    // ─── Constructor ─────────────────────────────────────────────────────────

    public AuthManager() {
        String rawPassword = System.getenv("MONITOR_PASSWORD");
        String rawUser     = System.getenv("MONITOR_USER");
        String sessionHEnv = System.getenv("MONITOR_SESSION_H");

        this.expectedUser = (rawUser != null && !rawUser.isBlank()) ? rawUser.trim() : "admin";

        long sessionHours = 8;
        if (sessionHEnv != null) {
            try { sessionHours = Long.parseLong(sessionHEnv.trim()); } catch (NumberFormatException ignored) {}
        }
        this.sessionDurationMs = sessionHours * 3600_000L;

        if (rawPassword == null || rawPassword.isBlank()) {
            this.authEnabled   = false;
            this.passwordSalt  = new byte[0];
            this.passwordHash  = new byte[0];
            LOGGER.atWarning().log(
                    "[ServerMonitor/Auth] ⚠ MONITOR_PASSWORD no configurado — " +
                            "el panel está ABIERTO. Define la variable de entorno en Pterodactyl.");
        } else {
            this.authEnabled  = true;
            this.passwordSalt = generateSalt();
            this.passwordHash = hash(passwordSalt, rawPassword);
            rawPassword = null;
            LOGGER.atInfo().log("[ServerMonitor/Auth] Autenticación activa — usuario: %s, sesión: %dh",
                    expectedUser, sessionHours);
        }

        ScheduledExecutorService cleaner = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ServerMonitor-Auth-Cleaner");
            t.setDaemon(true);
            return t;
        });
        cleaner.scheduleAtFixedRate(this::cleanup, 5, 5, TimeUnit.MINUTES);
    }

    // ─── API pública ──────────────────────────────────────────────────────────

    public boolean isAuthEnabled() { return authEnabled; }

    public String login(String ip, String user, String password) {
        if (!authEnabled) return generateToken(); // sin auth → token libre

        if (isLocked(ip)) {
            LOGGER.atWarning().log("[ServerMonitor/Auth] Login bloqueado para IP %s (brute force)", ip);
            return null;
        }

        boolean userOk  = constantTimeEquals(expectedUser, user != null ? user : "");
        boolean passOk  = password != null && constantTimeHashEquals(passwordHash, hash(passwordSalt, password));

        if (userOk && passOk) {
            clearFailedAttempts(ip);
            String token = generateToken();
            activeSessions.put(token, System.currentTimeMillis() + sessionDurationMs);
            LOGGER.atInfo().log("[ServerMonitor/Auth] Login exitoso — IP: %s, usuario: %s", ip, user);
            return token;
        } else {
            registerFailedAttempt(ip);
            LOGGER.atWarning().log("[ServerMonitor/Auth] Login fallido — IP: %s, usuario: '%s'", ip, user);
            return null;
        }
    }

    public boolean isValidToken(String token) {
        if (!authEnabled) return true;
        if (token == null || token.isBlank()) return false;

        Long expiry = activeSessions.get(token);
        if (expiry == null) return false;

        long now = System.currentTimeMillis();
        if (now > expiry) {
            activeSessions.remove(token);
            return false;
        }

        long remaining = expiry - now;
        if (remaining < sessionDurationMs / 2) {
            activeSessions.put(token, now + sessionDurationMs);
        }

        return true;
    }

    public void logout(String token) {
        if (token != null) activeSessions.remove(token);
    }

    public long getLockoutRemainingSeconds(String ip) {
        Long until = lockedIps.get(ip);
        if (until == null) return 0;
        long remaining = (until - System.currentTimeMillis()) / 1000;
        return Math.max(0, remaining);
    }

    public int getRemainingAttempts(String ip) {
        if (isLocked(ip)) return 0;
        long[] data = failedAttempts.get(ip);
        if (data == null) return MAX_ATTEMPTS;
        return (int) Math.max(0, MAX_ATTEMPTS - data[0]);
    }

    // ─── Rate limiting ────────────────────────────────────────────────────────

    private boolean isLocked(String ip) {
        Long until = lockedIps.get(ip);
        if (until == null) return false;
        if (System.currentTimeMillis() > until) {
            lockedIps.remove(ip);
            failedAttempts.remove(ip);
            return false;
        }
        return true;
    }

    private void registerFailedAttempt(String ip) {
        long[] data = failedAttempts.computeIfAbsent(ip, k -> new long[]{0, System.currentTimeMillis()});
        data[0]++;
        if (data[0] >= MAX_ATTEMPTS) {
            lockedIps.put(ip, System.currentTimeMillis() + LOCKOUT_MS);
            failedAttempts.remove(ip);
            LOGGER.atWarning().log(
                    "[ServerMonitor/Auth] IP %s bloqueada 15min por %d intentos fallidos", ip, MAX_ATTEMPTS);
        }
    }

    private void clearFailedAttempts(String ip) {
        failedAttempts.remove(ip);
        lockedIps.remove(ip);
    }

    // ─── Crypto ───────────────────────────────────────────────────────────────

    private byte[] generateSalt() {
        byte[] salt = new byte[16];
        rng.nextBytes(salt);
        return salt;
    }

    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        rng.nextBytes(bytes);
        return bytesToHex(bytes);
    }

    private byte[] hash(byte[] salt, String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt);
            md.update(input.getBytes(StandardCharsets.UTF_8));
            return md.digest();
        } catch (Exception e) {
            throw new RuntimeException("SHA-256 no disponible", e);
        }
    }

    private boolean constantTimeEquals(String a, String b) {
        byte[] ba = a.getBytes(StandardCharsets.UTF_8);
        byte[] bb = b.getBytes(StandardCharsets.UTF_8);
        return constantTimeByteEquals(ba, bb);
    }

    private boolean constantTimeHashEquals(byte[] a, byte[] b) {
        return constantTimeByteEquals(a, b);
    }

    private boolean constantTimeByteEquals(byte[] a, byte[] b) {
        int diff = a.length ^ b.length;
        int len  = Math.min(a.length, b.length);
        for (int i = 0; i < len; i++) diff |= a[i] ^ b[i];
        return diff == 0;
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    // ─── Limpieza ─────────────────────────────────────────────────────────────

    private void cleanup() {
        long now = System.currentTimeMillis();
        activeSessions.entrySet().removeIf(e -> now > e.getValue());
        lockedIps.entrySet().removeIf(e -> now > e.getValue());
        failedAttempts.entrySet().removeIf(e -> now - e.getValue()[1] > 3_600_000L);
    }
}