package es.javierdev;

import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.event.events.player.PlayerDisconnectEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerReadyEvent;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import es.javierdev.events.PlayerEvents;
import es.javierdev.monitor.AutoOptimizer;
import es.javierdev.monitor.ErrorTracker;
import es.javierdev.monitor.ServerStats;
import es.javierdev.web.WebServer;

import javax.annotation.Nonnull;

/**
 * ServerMonitorPlugin — Plugin de monitoreo para Hytale.
 *
 * Panel web en http://localhost:8765 (o en el puerto que configures en Pterodactyl)
 */
public class EnruHy extends JavaPlugin {

    public static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();

    // Puerto del panel web — configurable por variable de entorno MONITOR_PORT
    public static final int WEB_PORT = resolvePort();

    private ServerStats   serverStats;
    private ErrorTracker  errorTracker;
    private AutoOptimizer autoOptimizer;
    private WebServer     webServer;


    public EnruHy(@Nonnull JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        LOGGER.atInfo().log("[ServerMonitor] Iniciando v1.0.0 — panel en puerto %d", WEB_PORT);

        // 1. Métricas (RAM, CPU, TPS, historial)
        serverStats = new ServerStats();
        serverStats.startTracking();

        // 2. Captura de errores del logger de Hytale
        errorTracker = new ErrorTracker();
        errorTracker.attach();

        // 3. Eventos de jugador — usando la API real:
        var events = new PlayerEvents(serverStats);
        getEventRegistry().registerGlobal(PlayerReadyEvent.class,      events::onPlayerReady);
        getEventRegistry().registerGlobal(PlayerDisconnectEvent.class, events::onPlayerDisconnect);

        // 4. Auto-optimizador (GC automático, alertas)
        autoOptimizer = new AutoOptimizer(serverStats);
        autoOptimizer.start();

        // 5. Servidor web
        webServer = new WebServer(WEB_PORT, serverStats, errorTracker, autoOptimizer);
        webServer.start();

        LOGGER.atInfo().log("[ServerMonitor] Activo — http://0.0.0.0:%d", WEB_PORT);
    }

    @Override
    protected void shutdown() {
        super.shutdown();
        teardown();
    }

    protected void teardown() {
        LOGGER.atInfo().log("[ServerMonitor] Deteniendo...");
        if (webServer     != null) webServer.stop();
        if (autoOptimizer != null) autoOptimizer.stop();
        if (serverStats   != null) serverStats.stopTracking();
        if (errorTracker  != null) errorTracker.detach();
        LOGGER.atInfo().log("[ServerMonitor] Detenido correctamente.");
    }

    // ─── Puerto configurable (Pterodactyl usa variables de entorno) ───────────

    private static int resolvePort() {
        String env = System.getenv("MONITOR_PORT");
        if (env != null && !env.isBlank()) {
            try {
                int port = Integer.parseInt(env.trim());
                if (port > 0 && port < 65536) return port;
            } catch (NumberFormatException ignored) {}
        }
        return 8765; // puerto por defecto
    }
}
