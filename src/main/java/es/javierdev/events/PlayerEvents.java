package es.javierdev.events;

import com.hypixel.hytale.server.core.event.events.player.PlayerDisconnectEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerReadyEvent;
import es.javierdev.EnruHy;
import es.javierdev.monitor.ServerStats;

/**
 * PlayerEvents — Manejadores de eventos de jugador.
 *
 * API real de Hytale (verificada en el JAR):
 *
 *   PlayerReadyEvent     → extiende PlayerEvent → event.getPlayer() devuelve Player
 *                          Player tiene: getDisplayName(), getUuid(), getPlayerRef()
 *
 *   PlayerDisconnectEvent → extiende PlayerRefEvent → event.getPlayerRef() devuelve PlayerRef
 *                           PlayerRef tiene: getUsername(), getUuid()
 *                           También: event.getDisconnectReason()
 *
 * Registrados en ServerMonitorPlugin.setup() con:
 *   getEventRegistry().registerGlobal(EventClass.class, handler)
 */
public class PlayerEvents {

    private final  ServerStats stats;

    public PlayerEvents(ServerStats serverStats) {
        this.stats = serverStats;
    }

    /**
     * Jugador listo para jugar (spawn completado).
     * Equivalente a PlayerJoinEvent en Bukkit, pero en Hytale.
     */
    public void onPlayerReady(PlayerReadyEvent event) {
        var player = event.getPlayer();
        String name = player.getPlayerRef().getUsername();
        String uuid = player.getUuid().toString();

        stats.addPlayer(name, uuid);

        EnruHy.LOGGER.atInfo()
            .log("[Monitor] + %s (%s)", name, uuid);
    }

    /**
     * Jugador desconectado del servidor.
     * PlayerDisconnectEvent usa getPlayerRef(), no getPlayer().
     */
    public void onPlayerDisconnect(PlayerDisconnectEvent event) {
        var ref = event.getPlayerRef();
        String name = ref.getUsername();
        String uuid = ref.getUuid().toString();

        stats.removePlayer(uuid);

        EnruHy.LOGGER.atInfo()
            .log("[Monitor] - %s | razón: %s", name, event.getDisconnectReason());
    }
}
