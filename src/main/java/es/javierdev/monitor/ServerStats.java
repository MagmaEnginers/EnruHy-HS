package es.javierdev.monitor;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.OperatingSystemMXBean;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * ServerStats — Recolector de métricas de rendimiento en tiempo real.
 *
 * TPS funciona de dos formas:
 * - CON hook de tick: llama a onTick() desde un TickEvent del EventBus de Hytale
 * - SIN hook: estima TPS midiendo la regularidad del scheduler interno
 *
 * Historial circular de 60 muestras (1/segundo = último minuto completo).
 */
public class ServerStats {

    private final MemoryMXBean          memoryBean = ManagementFactory.getMemoryMXBean();
    private final OperatingSystemMXBean osBean     = ManagementFactory.getOperatingSystemMXBean();

    private final long startTime = System.currentTimeMillis();

    // ─── TPS ──────────────────────────────────────────────────────────────────
    private static final double TARGET_TPS            = 30;
    private static final int    TPS_SMOOTHING_SAMPLES = 5;

    private volatile double  currentTps        = TARGET_TPS;
    private final AtomicLong tickCount         = new AtomicLong(0);
    private volatile boolean hasTickHook       = false;
    private long             lastTickSampleTime = System.currentTimeMillis();
    private long             lastSampleTime     = System.currentTimeMillis();
    private final Deque<Double> tpsBuffer       = new ArrayDeque<>(TPS_SMOOTHING_SAMPLES);

    // ─── Historial ────────────────────────────────────────────────────────────
    private final Deque<Map<String, Object>> history = new ArrayDeque<>(60);

    // ─── Jugadores ────────────────────────────────────────────────────────────
    private final List<Map<String, Object>> players = new CopyOnWriteArrayList<>();

    private ScheduledExecutorService scheduler;

    // ─── Ciclo de vida ────────────────────────────────────────────────────────

    public void startTracking() {
        lastSampleTime = System.currentTimeMillis();
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ServerMonitor-Stats");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleAtFixedRate(this::sample, 1, 1, TimeUnit.SECONDS);
    }

    public void stopTracking() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            try { scheduler.awaitTermination(5, TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    // ─── Muestreo ─────────────────────────────────────────────────────────────

    private void sample() {
        long now         = System.currentTimeMillis();
        long sampleDelay = now - lastSampleTime;
        lastSampleTime   = now;

        if (hasTickHook) {
            long elapsed = now - lastTickSampleTime;
            if (elapsed >= 1000) {
                long   ticks  = tickCount.getAndSet(0);
                double rawTps = ticks * (1000.0 / elapsed);
                currentTps = smoothTps(rawTps);
                lastTickSampleTime = now;
            }
        } else {
            currentTps = smoothTps(estimateTpsFromSchedulerDelay(sampleDelay));
        }

        Map<String, Object> point = new LinkedHashMap<>();
        point.put("ts",         now);
        point.put("ramUsedMB",  getRamUsedMB());
        point.put("ramTotalMB", getRamTotalMB());
        point.put("ramPct",     getRamPercent());
        point.put("cpuPct",     getCpuPercent());
        point.put("tps",        round2(currentTps));

        synchronized (history) {
            if (history.size() >= 60) history.pollFirst();
            history.addLast(point);
        }
    }

    private double estimateTpsFromSchedulerDelay(long actualDelayMs) {
        if (System.currentTimeMillis() - startTime < 3000) return TARGET_TPS;
        double delayRatio        = 1000.0 / Math.max(actualDelayMs, 500);
        double conservativeRatio = 1.0 - (1.0 - delayRatio) * 0.7;
        return TARGET_TPS * conservativeRatio;
    }

    private synchronized double smoothTps(double rawTps) {
        double clamped = Math.max(0.0, Math.min(TARGET_TPS, rawTps));
        tpsBuffer.addLast(clamped);
        if (tpsBuffer.size() > TPS_SMOOTHING_SAMPLES) tpsBuffer.pollFirst();
        double sum = 0;
        for (Double d : tpsBuffer) sum += d;
        return sum / tpsBuffer.size();
    }

    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }


    // ─── Métricas ─────────────────────────────────────────────────────────────

    public long getRamUsedMB()  { return memoryBean.getHeapMemoryUsage().getUsed() / (1024 * 1024); }
    public long getRamTotalMB() { return memoryBean.getHeapMemoryUsage().getMax()  / (1024 * 1024); }

    public int getRamPercent() {
        long total = getRamTotalMB();
        return total > 0 ? (int) Math.round(100.0 * getRamUsedMB() / total) : 0;
    }

    public double getCpuPercent() {
        if (osBean instanceof com.sun.management.OperatingSystemMXBean sun) {
            double cpu = sun.getProcessCpuLoad();
            return cpu < 0 ? 0.0 : Math.round(cpu * 1000.0) / 10.0;
        }
        return 0.0;
    }

    public double  getTps()          { return round2(currentTps); }
    public boolean isUsingTickHook() { return hasTickHook; }

    public String getUptimeFormatted() {
        long s = (System.currentTimeMillis() - startTime) / 1000;
        return String.format("%dh %02dm %02ds", s / 3600, (s % 3600) / 60, s % 60);
    }

    // ─── Jugadores ────────────────────────────────────────────────────────────

    public void addPlayer(String username, String uuid) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("name",     username);
        p.put("uuid",     uuid);
        p.put("joinedAt", System.currentTimeMillis());
        players.removeIf(e -> uuid.equals(e.get("uuid")));
        players.add(p);
    }

    public void removePlayer(String uuid) {
        players.removeIf(p -> uuid.equals(p.get("uuid")));
    }

    public List<Map<String, Object>> getPlayers()   { return Collections.unmodifiableList(players); }
    public int                       getPlayerCount() { return players.size(); }

    public List<Map<String, Object>> getHistory() {
        synchronized (history) { return new ArrayList<>(history); }
    }
}
