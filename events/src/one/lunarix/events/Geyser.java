package one.lunarix.events;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import one.lunarix.core.Cue;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.Vector;

/** Vents in the ground heat up one by one and spit things out until the geyser is empty. */
final class Geyser extends SiteEvent {
    private final ConfigurationSection s;
    private final List<Location> idle = new ArrayList<>();
    private int spouts, nextSpout;

    Geyser(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
        s = c.getConfigurationSection("settings.geyser");
        spouts = random(s.getInt("items-min", 14), s.getInt("items-max", 19));
    }

    private Material block(String kind) {
        List<String> names = c.isList("Blocks." + kind) ? c.getStringList("Blocks." + kind) : List.of(c.getString("Blocks." + kind, "STONE"));
        return Material.valueOf(names.get(random(0, names.size() - 1)).toUpperCase(Locale.ROOT));
    }

    @Override
    void settle() {
        idle.addAll(site.find(block("With")));
        if (idle.isEmpty()) idle.add(centre.clone().subtract(0, 0.5, 0));
        idle.forEach(at -> at.getBlock().setType(block("Idle"), false));
    }

    @Override
    void run() {
        if (age % 10 == 0 && !idle.isEmpty() && random(0, 99) < c.getInt("settings.sound.bubble.chance", 25)) cue("settings.sound.bubble.sound").play(idle.get(random(0, idle.size() - 1)));
        if (stage != Stage.ACTIVATED || age < nextSpout || spouts == 0 || idle.isEmpty()) return;
        nextSpout = age + (int) (s.getDouble("spout-delay", 3.2) * random(1, 1 + s.getDouble("vent-gap-jitter")) * 20);
        spout(idle.remove(random(0, idle.size() - 1)));
        if (--spouts == 0 && s.getBoolean("stop-when-drained")) left = Math.min(left, (int) ((s.getDouble("steam-time", 3) + 4) * 20));
    }

    /** The vent glows and steams, throws a few things and cools down. */
    private void spout(Location at) {
        int steam = (int) (s.getDouble("steam-time", 3) * 20), cool = (int) (s.getDouble("cool-time", 6.5) * 20);
        Location top = at.clone().add(0, 0.6, 0);
        at.getBlock().setType(block("Active"), false);
        var scheduler = plugin.getServer().getScheduler();
        int[] t = {0};
        scheduler.runTaskTimer(plugin, task -> {
            if (!site.ready() || t[0]++ >= steam) {
                task.cancel();
                return;
            }
            top.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, top, 0, 0, 0.12, 0, 1);
            if (t[0] % 4 == 0) puff("settings.particles.build.lava").show(top);
        }, 1, 1);
        int delay = steam;
        for (int n = random(c.getInt("Settings.MinReward", 1), c.getInt("Settings.MaxReward", 3)); n > 0; n--) {
            scheduler.runTaskLater(plugin, () -> {
                double xz = c.getDouble("Settings.EjectVelocityXZ", 0.1);
                puff("settings.particles.eject.burst").show(top);
                cue("settings.sound.eject.sound").play(top);
                toss(top, new Vector(random(-xz, xz), random(c.getDouble("Settings.EjectVelocityMinY"), c.getDouble("Settings.EjectVelocityMaxY")) * 1.6, random(-xz, xz)), plugin.loot().one(rarity));
            }, delay);
            delay += random(s.getInt("spout-gap-min", 3), s.getInt("spout-gap-max", 16));
        }
        scheduler.runTaskLater(plugin, () -> {
            if (over()) return;
            at.getBlock().setType(block("Idle"), false);
            idle.add(at);
        }, delay + cool);
    }

    @Override
    void open() {
        nextSpout = (int) (s.getDouble("finale-delay") * 20);
        unlockAll();
    }

    @Override
    void close() {
        if (!c.getBoolean("settings.finale.toggle")) return;
        c.getStringList("settings.finale.sounds").forEach(line -> Cue.of(line).play(centre));
        for (String p : List.of("blast", "smoke", "lava", "flame")) puff("settings.finale.particles." + p).show(centre.clone().add(0, 1, 0));
    }
}
