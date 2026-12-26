package one.lunarix.events;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import one.lunarix.core.Cue;
import one.lunarix.core.Text;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

/** The death arena at spawn: /darena leads there after a few seconds of standing still, only /leave leads away. */
final class Arena implements Listener {
    private final LunarixEvents plugin;
    private final ConfigurationSection c;
    private final Map<UUID, BukkitTask> waiting = new HashMap<>();

    Arena(LunarixEvents plugin, ConfigurationSection c) {
        this.plugin = plugin;
        this.c = c;
    }

    private Location at(ConfigurationSection s) {
        return new Location(plugin.getServer().getWorld(s.getString("world", "spawn")), s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
    }

    private boolean inside(Location l) {
        ConfigurationSection min = c.getConfigurationSection("arena-boundaries.min"), max = c.getConfigurationSection("arena-boundaries.max");
        return l.getWorld().getName().equals(c.getString("arena-boundaries.world")) && l.getX() >= min.getInt("x") && l.getX() <= max.getInt("x") + 1 && l.getY() >= min.getInt("y") - 2 && l.getY() <= max.getInt("y") + 1 && l.getZ() >= min.getInt("z") && l.getZ() <= max.getInt("z") + 1;
    }

    private void say(Player p, String key, Object... args) {
        Text.send(p, c.getString("messages." + key), args);
    }

    /** open: the death chests can be looted, nobody comes in any more. */
    void go(Player p, String where, boolean open) {
        ConfigurationSection spots = c.getConfigurationSection("arena-locations");
        List<String> names = List.copyOf(spots.getKeys(false));
        switch (where) {
            case "arena" -> {
                if (open) say(p, "chestsOpened");
                else later(p, c.getInt("teleport-timers.onarena"), at(spots.getConfigurationSection(names.get(ThreadLocalRandom.current().nextInt(names.size())))), "successfulTeleport", "arena");
            }
            case "spectate" -> later(p, c.getInt("teleport-timers.onarena"), at(c.getConfigurationSection("spectator-location")), "successfulSpectate", "spectate");
            case "leave" -> {
                if (inside(p.getLocation())) later(p, c.getInt("teleport-timers.leave"), at(c.getConfigurationSection("exit-location")), "successfulLeave", "leave");
            }
            default -> plugin.menu(p, "main:darena");
        }
    }

    private void later(Player p, int seconds, Location to, String done, String effects) {
        stop(p);
        say(p, "teleportStarted", "time", seconds);
        waiting.put(p.getUniqueId(), plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            waiting.remove(p.getUniqueId());
            p.teleportAsync(to).thenAccept(ok -> {
                say(p, done);
                Cue.of("ENTITY_ENDERMAN_TELEPORT 0.8 1").play(p);
                for (String line : c.getStringList("effects." + effects)) {
                    String[] e = line.split(":");
                    p.addPotionEffect(new PotionEffect(PotionEffectType.getByName(e[0]), Integer.parseInt(e[2]) * 20, Integer.parseInt(e[1]), false, false));
                }
            });
        }, seconds * 20L));
    }

    private boolean stop(Player p) {
        BukkitTask task = waiting.remove(p.getUniqueId());
        if (task != null) task.cancel();
        return task != null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.hasChangedBlock() && stop(e.getPlayer())) say(e.getPlayer(), "teleportCancelled");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        stop(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        String command = e.getMessage().split(" ", 2)[0].toLowerCase(java.util.Locale.ROOT);
        if (p.hasPermission("lunarix.admin") || !inside(p.getLocation()) || c.getStringList("allowed-cmds").contains(command)) return;
        e.setCancelled(true);
        say(p, "commandBlocked", "command", command);
    }
}
