package one.lunarix.events;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** An arrow above the hotbar that shows the way; the compass points there, too. */
final class Gps {
    private static final String ARROWS = "⬆⬈➡⬊⬇⬋⬅⬉";
    private final LunarixEvents plugin;
    private final Map<UUID, Location> targets = new HashMap<>();

    Gps(LunarixEvents plugin) {
        this.plugin = plugin;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::show, 5, 5);
    }

    void lead(Player p, Location to) {
        targets.put(p.getUniqueId(), to);
        p.setCompassTarget(to);
    }

    boolean stop(Player p) {
        return targets.remove(p.getUniqueId()) != null;
    }

    private void show() {
        targets.entrySet().removeIf(entry -> {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p == null || p.getWorld() != entry.getValue().getWorld()) return p == null;
            double dx = entry.getValue().getX() - p.getX(), dz = entry.getValue().getZ() - p.getZ(), distance = Math.hypot(dx, dz);
            if (distance < 8) {
                p.sendActionBar(Text.of(p, plugin.getConfig().getString("gps.arrived", "")));
                return true;
            }
            double turn = Math.toDegrees(Math.atan2(-dx, dz)) - p.getYaw(); // yaw 0 looks to +z
            int eighth = Math.floorMod((int) Math.round(turn / 45), 8);
            p.sendActionBar(Text.of(p, plugin.getConfig().getString("gps.arrow", ""), "arrow", ARROWS.charAt(eighth), "distance", (int) distance));
            return false;
        });
    }
}
