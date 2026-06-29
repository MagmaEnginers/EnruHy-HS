package es.javierdev.monitor;

import com.hypixel.hytale.logger.HytaleLogger;

import java.lang.management.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * AutoOptimizer — Optimizador automático de rendimiento para Hytale.
 *
 * Java 25 + G1GC aware:
 *  - Virtual Threads para no consumir hilos del OS
 *  - G1GC metrics: Young/Old/Concurrent GC separados
 *  - Detección de Full GC (pauses > umbral) → alerta SEVERE
 *  - IHOP dinámico: si Old Gen crece rápido → sugiere bajar IHOP
 *  - ThreadMXBean: deadlock, bloqueados, fugas, CPU por hilo
 *  - MemoryPoolMXBean: G1 Old Gen, G1 Eden, Metaspace
 *  - Netty direct memory monitoring
 *
 * Variables de entorno:
 *   MONITOR_OPTIMIZER_INTERVAL    — segundos entre análisis       (default: 30)
 *   MONITOR_MAX_BLOCKED_THREADS   — umbral hilos bloqueados        (default: 10)
 *   MONITOR_THREAD_LEAK_DELTA     — delta hilos fuga (10 ciclos)   (default: 50)
 *   MONITOR_GC_OVERHEAD_PCT       — % GC overhead para alerta      (default: 5)
 *   MONITOR_OLDGEN_THRESHOLD      — % Old Gen para alerta          (default: 75)
 *   MONITOR_FULLGC_PAUSE_MS       — ms de pause para alerta FullGC (default: 500)
 *   MONITOR_METASPACE_THRESHOLD   — % Metaspace para alerta        (default: 80)
 *   MONITOR_MAX_OPTIMIZER_LOG     — máx entradas log (-1=inf)      (default: -1)
 */
public class AutoOptimizer {

    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();

    // ─── Config ───────────────────────────────────────────────────────────────
    private static final int    INTERVAL_S             = env("MONITOR_OPTIMIZER_INTERVAL",   30);
    private static final int    MAX_BLOCKED_THREADS    = env("MONITOR_MAX_BLOCKED_THREADS",  10);
    private static final int    THREAD_LEAK_DELTA      = env("MONITOR_THREAD_LEAK_DELTA",    50);
    private static final double GC_OVERHEAD_THRESHOLD  = env("MONITOR_GC_OVERHEAD_PCT",      5.0);
    private static final double OLDGEN_THRESHOLD       = env("MONITOR_OLDGEN_THRESHOLD",     75.0);
    private static final long   FULLGC_PAUSE_MS        = env("MONITOR_FULLGC_PAUSE_MS",      500);
    private static final double METASPACE_THRESHOLD    = env("MONITOR_METASPACE_THRESHOLD",  80.0);
    private static final int    MAX_LOG                = env("MONITOR_MAX_OPTIMIZER_LOG",    -1);

    // ─── Umbrales fijos ───────────────────────────────────────────────────────
    private static final double RAM_GC_THRESHOLD   = 80.0;  // más agresivo con heap fijo
    private static final double RAM_CRIT_THRESHOLD = 90.0;
    private static final double TPS_WARN_THRESHOLD = 20.0;
    private static final double TPS_CRIT_THRESHOLD = 10.0;
    private static final double CPU_WARN_THRESHOLD = 80.0;

    // ─── MX Beans ─────────────────────────────────────────────────────────────
    private final ThreadMXBean                 threadBean = ManagementFactory.getThreadMXBean();
    private final List<MemoryPoolMXBean>       memPools   = ManagementFactory.getMemoryPoolMXBeans();
    private final List<GarbageCollectorMXBean> gcBeans    = ManagementFactory.getGarbageCollectorMXBeans();

    // ─── Estado GC por collector ──────────────────────────────────────────────
    private final Map<String, long[]> gcState = new ConcurrentHashMap<>();

    // ─── Estado general ───────────────────────────────────────────────────────
    private final ServerStats               stats;
    private final List<Map<String, Object>> actionLog     = new CopyOnWriteArrayList<>();
    private final Deque<Integer>            threadHistory = new ArrayDeque<>(10);

    private volatile long lastOldGenUsed = 0;

    // Para GC overhead global
    private volatile long lastTotalGcMs  = 0;
    private volatile long lastCheckMs    = System.currentTimeMillis();

    // Snapshot de GC para el panel web
    private volatile List<Map<String, Object>> gcSnapshot = new CopyOnWriteArrayList<>();

    private ScheduledExecutorService scheduler;

    public AutoOptimizer(ServerStats stats) {
        this.stats = stats;
        if (threadBean.isThreadContentionMonitoringSupported()) {
            threadBean.setThreadContentionMonitoringEnabled(true);
        }
        if (threadBean.isThreadCpuTimeSupported()) {
            threadBean.setThreadCpuTimeEnabled(true);
        }
        for (GarbageCollectorMXBean gc : gcBeans) {
            gcState.put(gc.getName(), new long[]{ gc.getCollectionCount(), gc.getCollectionTime(), System.currentTimeMillis() });
        }
        buildInitialGcSnapshot();
    }

    /**
     * Construye el GC snapshot inicial con los totales acumulados.
     * Se llama en el constructor — los deltas serán 0 pero los totales
     * y la estructura ya estarán disponibles para el panel.
     */
    private void buildInitialGcSnapshot() {
        List<Map<String, Object>> snapshot = new ArrayList<>();
        for (GarbageCollectorMXBean gc : gcBeans) {
            String name    = gc.getName();
            long   count   = Math.max(0, gc.getCollectionCount());
            long   timeMs  = Math.max(0, gc.getCollectionTime());
            boolean isFullGC     = name.contains("Old") || name.contains("Full") || name.contains("Shenandoah Pauses");
            boolean isConcurrent = name.contains("Concurrent");
            boolean isYoung      = name.contains("Young");
            double avgPauseMs    = count > 0 ? (double) timeMs / count : 0;

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name",         name);
            entry.put("type",         isFullGC ? "Full/Old" : isConcurrent ? "Concurrent" : isYoung ? "Young" : "Other");
            entry.put("totalCount",   count);
            entry.put("totalTimeMs",  timeMs);
            entry.put("deltaCount",   count);   // en el snapshot inicial, delta = total
            entry.put("deltaTimeMs",  timeMs);
            entry.put("avgPauseMs",   Math.round(avgPauseMs * 10.0) / 10.0);
            entry.put("freqS",        0.0);     // frecuencia no calculable sin intervalo
            entry.put("overheadPct",  0.0);
            entry.put("isFullGC",     isFullGC);
            snapshot.add(entry);
        }
        gcSnapshot = snapshot;
    }

    // ─── Ciclo de vida ────────────────────────────────────────────────────────

    public void start() {
        ThreadFactory vt = Thread.ofVirtual().name("monitor-optimizer-", 0).factory();
        scheduler = Executors.newScheduledThreadPool(1, vt);
        scheduler.scheduleAtFixedRate(this::analyzeAll, INTERVAL_S, INTERVAL_S, TimeUnit.SECONDS);
        log("INFO", "AutoOptimizer iniciado — Virtual Thread (Java 25), intervalo: %ds".formatted(INTERVAL_S));
    }

    public void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            try { scheduler.awaitTermination(5, TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        log("INFO", "AutoOptimizer detenido.");
    }

    // ─── Análisis principal ───────────────────────────────────────────────────

    private void analyzeAll() {
        try {
            checkRam();
            checkTps();
            checkCpu();
            checkGcDetailed();
            checkOldGenGrowth();
            checkMemoryPools();
            checkNettyMemory();
            checkThreads();
        } catch (Exception e) {
            LOGGER.atWarning().log("[AutoOptimizer] Error en análisis: %s", e.getMessage());
        }
    }

    // ─── RAM ──────────────────────────────────────────────────────────────────

    private void checkRam() {
        double pct = stats.getRamPercent();
        if (pct >= RAM_CRIT_THRESHOLD) {
            long before = stats.getRamUsedMB();
            System.gc();
            pause(500); // dar tiempo al Concurrent GC
            long freed = Math.max(0, before - stats.getRamUsedMB());
            emit("CRITICAL",
                    "RAM crítica (%.0f%% — %dMB/%dMB). GC concurrente invocado. ~%dMB liberados."
                            .formatted(pct, stats.getRamUsedMB(), stats.getRamTotalMB(), freed));

        } else if (pct >= RAM_GC_THRESHOLD) {
            emit("WARNING",
                    "RAM alta (%.0f%% — %dMB/%dMB). Considera revisar cachés de plugins."
                            .formatted(pct, stats.getRamUsedMB(), stats.getRamTotalMB()));
        }
    }

    // ─── TPS ──────────────────────────────────────────────────────────────────

    private void checkTps() {
        double tps = stats.getTps();
        if      (tps < TPS_CRIT_THRESHOLD) emit("CRITICAL", "TPS crítico: %.1f/30. Servidor sobrecargado.".formatted(tps));
        else if (tps < TPS_WARN_THRESHOLD) emit("WARNING",  "TPS bajo: %.1f/30. Revisar plugins pesados.".formatted(tps));
    }

    // ─── CPU ──────────────────────────────────────────────────────────────────

    private void checkCpu() {
        double cpu = stats.getCpuPercent();
        if (cpu >= CPU_WARN_THRESHOLD) emit("WARNING", "CPU alta: %.1f%%. Revisar procesos activos.".formatted(cpu));
    }

    // ─── GC detallado por collector (G1-aware) ────────────────────────────────

    private void checkGcDetailed() {
        long now            = System.currentTimeMillis();
        long elapsed        = now - lastCheckMs;
        lastCheckMs         = now;
        if (elapsed <= 0) return;

        long totalGcMs      = 0;
        List<Map<String, Object>> snapshot = new ArrayList<>();

        for (GarbageCollectorMXBean gc : gcBeans) {
            String name      = gc.getName();
            long   count     = gc.getCollectionCount();
            long   timeMs    = gc.getCollectionTime();
            if (count < 0 || timeMs < 0) continue;

            totalGcMs += timeMs;

            long[] prev      = gcState.getOrDefault(name, new long[]{ 0, 0, now });
            long   dCount    = count   - prev[0];
            long   dTimeMs   = timeMs  - prev[1];
            long   dElapsed  = now     - prev[2];
            gcState.put(name, new long[]{ count, timeMs, now });

            double avgPauseMs = dCount > 0 ? (double) dTimeMs / dCount : 0;
            double freqS      = dCount > 0 ? (double) dElapsed / dCount / 1000.0 : 0;
            double overheadPct = dElapsed > 0 ? (double) dTimeMs / dElapsed * 100.0 : 0;

            // Clasificar el tipo de GC
            boolean isFullGC       = name.contains("Old") || name.contains("Full") || name.contains("Shenandoah Pauses");
            boolean isConcurrent   = name.contains("Concurrent") || name.contains("G1 Concurrent");
            boolean isYoung        = name.contains("Young") || name.contains("G1 Young");

            // Alertas específicas por tipo
            if (isFullGC && dCount > 0 && avgPauseMs >= FULLGC_PAUSE_MS) {
                emit("CRITICAL",
                        "Full GC detectado — [%s]: %d collections, pause media %.0fms. "
                                + "Causa probable: Old Gen saturado. Revisa retención de objetos en plugins."
                                .formatted(name, dCount, avgPauseMs));
            }

            if (isYoung && avgPauseMs > 100 && dCount > 0) {
                emit("WARNING",
                        "G1 Young GC lento — [%s]: pause media %.0fms (objetivo: <50ms). "
                                + "Considera aumentar -XX:G1NewSizePercent."
                                .formatted(name, avgPauseMs));
            }

            if (overheadPct > GC_OVERHEAD_THRESHOLD && dCount > 0) {
                emit("WARNING",
                        "GC overhead alto — [%s]: %.1f%% del tiempo en GC (%dms en %dms). "
                                + "Collections en este intervalo: %d."
                                .formatted(name, overheadPct, dTimeMs, elapsed, dCount));
            }

            // Guardar en snapshot para el panel
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name",          name);
            entry.put("type",          isFullGC ? "Full/Old" : isConcurrent ? "Concurrent" : isYoung ? "Young" : "Other");
            entry.put("totalCount",    count);
            entry.put("totalTimeMs",   timeMs);
            entry.put("deltaCount",    dCount);
            entry.put("deltaTimeMs",   dTimeMs);
            entry.put("avgPauseMs",    Math.round(avgPauseMs * 10.0) / 10.0);
            entry.put("freqS",         Math.round(freqS * 10.0) / 10.0);
            entry.put("overheadPct",   Math.round(overheadPct * 10.0) / 10.0);
            entry.put("isFullGC",      isFullGC);
            snapshot.add(entry);
        }

        gcSnapshot = snapshot;

        // GC overhead global
        long totalDelta = totalGcMs - lastTotalGcMs;
        lastTotalGcMs   = totalGcMs;
        double globalOverhead = elapsed > 0 ? (double) totalDelta / elapsed * 100.0 : 0;
        if (globalOverhead > GC_OVERHEAD_THRESHOLD * 2) {
            emit("WARNING",
                    "GC overhead global: %.1f%% del tiempo total en GC. "
                            + "El servidor puede estar en riesgo de Full GC."
                            .formatted(globalOverhead));
        }
    }

    // ─── Crecimiento sostenido de Old Gen ─────────────────────────────────────

    private void checkOldGenGrowth() {
        for (MemoryPoolMXBean pool : memPools) {
            String name = pool.getName().toLowerCase();
            if (!name.contains("old") && !name.contains("tenured")
                    && !name.contains("zheap") && !name.contains("shenandoah")) continue;

            MemoryUsage u = pool.getUsage();
            if (u == null || u.getMax() <= 0) continue;

            long usedMB  = u.getUsed() / (1024 * 1024);
            long maxMB   = u.getMax()  / (1024 * 1024);
            double pct   = (double) u.getUsed() / u.getMax() * 100.0;

            if (pct >= OLDGEN_THRESHOLD) {
                emit("WARNING",
                        "G1 Old Gen al %.0f%% (%dMB/%dMB) — [%s]. "
                                + "Riesgo de Full GC. Revisa plugins con cachés grandes."
                                .formatted(pct, usedMB, maxMB, pool.getName()));
            }

            long growth = usedMB - lastOldGenUsed;
            if (lastOldGenUsed > 0 && growth > 500) {
                emit("WARNING",
                        "Old Gen creció %dMB en %ds — de %dMB a %dMB. "
                                + "Posible retención de objetos en algún plugin."
                                .formatted(growth, INTERVAL_S, lastOldGenUsed, usedMB));
            }
            lastOldGenUsed = usedMB;
            break;
        }
    }

    // ─── Memory pools individuales ────────────────────────────────────────────

    private void checkMemoryPools() {
        for (MemoryPoolMXBean pool : memPools) {
            String name  = pool.getName();
            String lower = name.toLowerCase();
            MemoryUsage u = pool.getUsage();
            if (u == null || u.getMax() <= 0) continue;

            double pct = (double) u.getUsed() / u.getMax() * 100.0;

            if (lower.contains("metaspace") && !lower.contains("compressed")) {
                if (pct >= METASPACE_THRESHOLD) {
                    emit("WARNING",
                            "Metaspace al %.0f%% (%dMB/%dMB). "
                                    + "Demasiadas clases cargadas. Revisa plugins con class loading dinámico."
                                    .formatted(pct, u.getUsed()/(1024*1024), u.getMax()/(1024*1024)));
                }
            }

            if (lower.contains("compressed class")) {
                if (pct >= 85.0) {
                    emit("WARNING",
                            "Compressed Class Space al %.0f%% (%dMB/%dMB). "
                                    + "Considera aumentar -XX:CompressedClassSpaceSize."
                                    .formatted(pct, u.getUsed()/(1024*1024), u.getMax()/(1024*1024)));
                }
            }
        }

        MemoryUsage nonHeap = ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage();
        if (nonHeap.getUsed() > 0) {
            long usedMB = nonHeap.getUsed() / (1024 * 1024);
            if (usedMB > 400) {
                emit("WARNING",
                        "Non-heap memory alta: %dMB. Metaspace + Code Cache combinados son elevados."
                                .formatted(usedMB));
            }
        }
    }

    // ─── Netty direct memory ─────────────────────────────────────────────────

    private void checkNettyMemory() {
        try {
            List<BufferPoolMXBean> bufferPools = ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class);
            for (BufferPoolMXBean bp : bufferPools) {
                if (!"direct".equals(bp.getName())) continue;
                long usedMB    = bp.getMemoryUsed()  / (1024 * 1024);
                long capacityMB = bp.getTotalCapacity() / (1024 * 1024);
                long limitMB   = 4096;

                if (usedMB > limitMB * 0.80) {
                    emit("WARNING",
                            "Netty direct memory alta: %dMB / %dMB (límite: %dMB). "
                                    + "Posible fuga en buffers de red o demasiadas conexiones activas."
                                    .formatted(usedMB, capacityMB, limitMB));
                }
            }
        } catch (Exception ignored) {
        }
    }

    // ─── Hilos: deadlock + bloqueados + fuga ─────────────────────────────────

    private void checkThreads() {
        // 1. Deadlock
        long[] deadIds = threadBean.findDeadlockedThreads();
        if (deadIds != null && deadIds.length > 0) {
            ThreadInfo[] infos = threadBean.getThreadInfo(deadIds, true, true);
            StringBuilder sb = new StringBuilder("🔴 DEADLOCK en %d hilos:".formatted(deadIds.length));
            for (ThreadInfo ti : infos) {
                if (ti == null) continue;
                sb.append("\n  • [%s] esperando '%s' retenido por '%s'".formatted(
                        ti.getThreadName(),
                        ti.getLockName()      != null ? ti.getLockName()      : "?",
                        ti.getLockOwnerName() != null ? ti.getLockOwnerName() : "?"));
            }
            emit("CRITICAL", sb.toString());
        }

        // 2. Hilos bloqueados
        ThreadInfo[] all    = threadBean.dumpAllThreads(false, false);
        int blocked         = 0;
        List<String> bNames = new ArrayList<>();
        for (ThreadInfo ti : all) {
            if (ti.getThreadState() == Thread.State.BLOCKED) {
                blocked++;
                bNames.add(ti.getThreadName());
            }
        }
        if (blocked >= MAX_BLOCKED_THREADS) {
            emit("WARNING", "%d hilos BLOQUEADOS de %d. Primeros: %s%s"
                    .formatted(blocked, all.length,
                            String.join(", ", bNames.subList(0, Math.min(5, bNames.size()))),
                            bNames.size() > 5 ? "..." : ""));
        }

        // 3. Fuga de hilos
        threadHistory.addLast(all.length);
        if (threadHistory.size() > 10) threadHistory.pollFirst();
        if (threadHistory.size() == 10) {
            int first = threadHistory.peekFirst();
            int last  = threadHistory.peekLast();
            if (last - first > THREAD_LEAK_DELTA) {
                emit("WARNING",
                        "Posible fuga de hilos: %d → %d (+%d) en 10 ciclos (~%ds). "
                                + "Revisar plugins que crean hilos sin terminarlos."
                                .formatted(first, last, last - first, 10 * INTERVAL_S));
            }
        }
    }

    // ─── GC manual ───────────────────────────────────────────────────────────

    public long forceGC() {
        long before = stats.getRamUsedMB();
        System.gc();
        pause(600);
        long freed = Math.max(0, before - stats.getRamUsedMB());
        emit("INFO", "GC concurrente manual invocado. ~%dMB liberados.".formatted(freed));
        return freed;
    }

    // ─── Thread snapshot (para panel web) ────────────────────────────────────

    public Map<String, Object> getThreadSnapshot() {
        ThreadInfo[] all = threadBean.dumpAllThreads(true, true);
        int runnable = 0, blocked = 0, waiting = 0, timed = 0;
        for (ThreadInfo ti : all) {
            switch (ti.getThreadState()) {
                case RUNNABLE      -> runnable++;
                case BLOCKED       -> blocked++;
                case WAITING       -> waiting++;
                case TIMED_WAITING -> timed++;
                default -> {}
            }
        }

        long[] deadIds = threadBean.findDeadlockedThreads();

        List<Map<String, Object>> threadList = new ArrayList<>();
        for (ThreadInfo ti : all) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("id",        ti.getThreadId());
            e.put("name",      ti.getThreadName());
            e.put("state",     ti.getThreadState().name());
            e.put("lock",      ti.getLockName()      != null ? ti.getLockName()      : "");
            e.put("lockOwner", ti.getLockOwnerName() != null ? ti.getLockOwnerName() : "");
            e.put("blocked",   ti.getBlockedCount());
            e.put("waited",    ti.getWaitedCount());

            long cpuNs = threadBean.isThreadCpuTimeSupported()
                    ? threadBean.getThreadCpuTime(ti.getThreadId()) : -1;
            e.put("cpuMs", cpuNs >= 0 ? cpuNs / 1_000_000 : -1);

            StackTraceElement[] stack = ti.getStackTrace();
            List<String> stackLines = new ArrayList<>();
            for (StackTraceElement el : stack) stackLines.add(el.toString());
            e.put("stackTrace", stackLines);
            e.put("stackDepth", stackLines.size());
            e.put("isMod",      isProbablyModThread(ti.getThreadName(), stack));
            threadList.add(e);
        }

        threadList.sort(Comparator
                .<Map<String, Object>>comparingInt(e -> switch ((String) e.get("state")) {
                    case "BLOCKED" -> 0; case "RUNNABLE" -> 1; default -> 2;
                })
                .thenComparingLong(e -> -((long) e.get("cpuMs"))));

        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("total",        all.length);
        snap.put("runnable",     runnable);
        snap.put("blocked",      blocked);
        snap.put("waiting",      waiting + timed);
        snap.put("deadlock",     deadIds != null && deadIds.length > 0);
        snap.put("deadlockCount",deadIds != null ? deadIds.length : 0);
        snap.put("threads",      threadList);
        snap.put("topThreads",   threadList.subList(0, Math.min(15, threadList.size())));
        return snap;
    }

    // ─── GC snapshot (para panel web) ────────────────────────────────────────

    public List<Map<String, Object>> getGcSnapshot() {
        return Collections.unmodifiableList(gcSnapshot);
    }

    // ─── Heurística mod thread ────────────────────────────────────────────────

    private boolean isProbablyModThread(String name, StackTraceElement[] stack) {
        if (name.startsWith("pool-") || name.startsWith("ForkJoin"))   return false;
        if (name.contains("GC ") || name.contains("Finalizer")
                || name.contains("Reference"))                                  return false;
        if (name.contains("Signal") || name.contains("Attach")
                || name.contains("Notification"))                               return false;
        if (name.contains("HttpClient") || name.contains("Selector"))   return false;
        if (name.startsWith("monitor-"))                                 return false;

        for (StackTraceElement el : stack) {
            String cls = el.getClassName();
            if (!cls.startsWith("java.") && !cls.startsWith("javax.")
                    && !cls.startsWith("sun.")  && !cls.startsWith("jdk.")
                    && !cls.startsWith("com.hypixel.hytale.")
                    && !cls.startsWith("com.google.")
                    && !cls.startsWith("io.netty.")) {
                return true;
            }
        }
        return false;
    }

    // ─── Log ──────────────────────────────────────────────────────────────────

    private void emit(String level, String message) {
        log(level, message);
        switch (level) {
            case "CRITICAL" -> LOGGER.atSevere().log("[AutoOptimizer] %s", message);
            case "WARNING"  -> LOGGER.atWarning().log("[AutoOptimizer] %s", message);
            default         -> LOGGER.atInfo().log("[AutoOptimizer] %s", message);
        }
    }

    private void log(String level, String message) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("timestamp", System.currentTimeMillis());
        entry.put("level",     level);
        entry.put("message",   message);
        actionLog.add(0, entry);
        if (MAX_LOG > 0) {
            while (actionLog.size() > MAX_LOG) actionLog.remove(actionLog.size() - 1);
        }
    }

    public List<Map<String, Object>> getActionLog() {
        return Collections.unmodifiableList(actionLog);
    }

    // ─── Utilidades ───────────────────────────────────────────────────────────

    private static void pause(long ms) {
        try { Thread.sleep(ms); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static int env(String key, int def) {
        String v = System.getenv(key); if (v==null||v.isBlank()) return def;
        try { return Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return def; }
    }
    private static double env(String key, double def) {
        String v = System.getenv(key); if (v==null||v.isBlank()) return def;
        try { return Double.parseDouble(v.trim()); } catch (NumberFormatException e) { return def; }
    }
}