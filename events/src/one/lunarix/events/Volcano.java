package one.lunarix.events;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import one.lunarix.core.Cue;
import one.lunarix.core.Puff;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.util.Vector;

/** Smokes, then throws things out of its mouth in waves; the last wave is a charge that blows up high above. */
final class Volcano extends SiteEvent {
    private final ConfigurationSection s;
    private final List<Location> vents = new ArrayList<>();
    private Location mouth;
    private Sign sign;
    private TNTPrimed charge;
    private int nextMood;

    Volcano(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
        s = c.getConfigurationSection("settings");
    }

    @Override
    void settle() {
        List<Location> marks = site.find(Material.BEDROCK);
        mouth = marks.isEmpty() ? centre.clone().add(0, 12, 0) : marks.getFirst();
        ConfigurationSection v = s.getConfigurationSection("particles.build.campfire.vents");
        int r = v.getInt("radius", 16);
        for (int x = -r; x <= r; x++) for (int y = -v.getInt("down", 16); y <= v.getInt("up", 4); y++) for (int z = -r; z <= r; z++) {
            Block b = mouth.getBlock().getRelative(x, y, z);
            if ((b.getType() == Material.LAVA || b.getType() == Material.MAGMA_BLOCK) && b.getRelative(0, 1, 0).isEmpty()) vents.add(b.getLocation().add(0.5, 1, 0.5));
        }
        Collections.shuffle(vents);
        if (c.getBoolean("Hologram.toggle")) sign = new Sign(mouth.clone().add(0, c.getDouble("Hologram.offset.y"), 0));
        for (Player p : plugin.getServer().getOnlinePlayers()) cue("settings.sound.warning.sound").play(p);
    }

    @Override
    void run() {
        if (left % 20 == 0 && sign != null) sign.write(c.getStringList("Hologram.lines." + stage.bar), args());
        if (age % s.getInt("particles.build.period", 2) == 0) {
            Puff smoke = puff("settings.particles.build.campfire");
            for (int i = 0; i < Math.min(vents.size(), 4); i++) smoke.show(vents.get(random(0, vents.size() - 1)));
            if (age % 10 == 0) mouth.getWorld().spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, mouth, 3, 1, 0, 1, 0.02);
            if (age % 20 == 0) puff("settings.particles.build.mycelium").show(mouth);
        }
        if (age % (s.getInt("sound.ambient.repeat", 30) * 20) == 0) cue("settings.sound.ambient.sound").play(mouth);
        if (age >= nextMood) {
            nextMood = age + (int) (random(s.getDouble("sound.mood.period-min"), s.getDouble("sound.mood.period-max")) * 20);
            cue("settings.sound.mood.sound").play(mouth);
        }
        if (stage != Stage.ACTIVATED) return;
        int finale = (int) (s.getDouble("finale.before-end", 16.3) * 20);
        if (left > finale && age % (s.getInt("blast.period", 7) * 20) == s.getInt("blast.first-delay", 1) * 20) wave();
        if (left == finale) blast();
    }

    @Override
    void open() {
        age = nextMood = 0;
        cue("settings.sound.eruption-start.sound").play(mouth);
        unlockAll();
    }

    /** A few things, one after another. */
    private void wave() {
        cue("settings.sound.eruption-start.sound").play(mouth);
        int delay = 0;
        for (int n = random(s.getInt("blast.min-items", 1), s.getInt("blast.max-items", 3)); n > 0; n--) {
            delay += random(s.getInt("blast.gap-min", 3), s.getInt("blast.gap-max", 17));
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                double xz = s.getDouble("item.spread-xz", 1) / 2;
                Puff.of("LAVA 20 offset=0.5,0.2,0.5").show(mouth);
                Cue.of("ENTITY_BLAZE_SHOOT 1.5 0.6").play(mouth);
                toss(mouth.clone().add(0, 1, 0), new Vector(random(-xz, xz), random(s.getDouble("item.up-min"), s.getDouble("item.up-max")) * s.getDouble("item.power", 1) * 0.7, random(-xz, xz)), plugin.loot().one(rarity));
            }, delay);
        }
    }

    private void blast() {
        ConfigurationSection f = s.getConfigurationSection("finale");
        double high = f.getDouble("high", 31);
        charge = mouth.getWorld().spawn(mouth.clone().add(0, 1, 0), TNTPrimed.class, t -> {
            t.setPersistent(false);
            t.setGravity(true);
            t.setFuseTicks(f.getInt("fuse", 5) * 20 + 5);
            t.setVelocity(new Vector(0, Math.sqrt(2 * 0.04 * high) * 1.25, 0)); // enough to get there against gravity and drag
        });
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            if (charge == null || charge.isDead()) {
                task.cancel();
                return;
            }
            Puff.of("FLAME 3 offset=0.1,0.1,0.1 speed=0.02").show(charge.getLocation());
            if (charge.getVelocity().getY() < 0) charge.setGravity(false);
            if (charge.getFuseTicks() > 3) return;
            Location at = charge.getLocation();
            charge.remove();
            task.cancel();
            cue("settings.finale.sound").play(at);
            for (String p : List.of("blast", "sparks", "cloud")) puff("settings.finale.particles.center." + p).show(at);
            for (String m : f.getStringList("debris.materials")) Puff.of("BLOCK 250 offset=2,2,2 speed=0.8 block=" + m.toLowerCase(Locale.ROOT)).show(at);
            for (String p : List.of("lava", "smoke")) puff("settings.finale.particles.ground." + p).show(mouth);
            for (int i = 0; i < f.getInt("sparks.count", 4) * 2; i++) toss(at, new Vector(random(-0.4, 0.4), random(0, 0.4), random(-0.4, 0.4)), plugin.loot().one(rarity));
        }, 1, 1);
    }

    @Override
    void clean(boolean now) {
        if (sign != null) sign.remove();
        if (charge != null) charge.remove();
        super.clean(now);
    }
}
