package one.lunarix.events;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import one.lunarix.core.Puff;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Meteorites fall on the crater one after another and burst with things; then the chests in the middle open. */
final class Meteorite extends SiteEvent {
    private final ConfigurationSection s;
    private final List<Rock> rocks = new ArrayList<>();
    private List<Location> targets;

    Meteorite(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
        s = c.getConfigurationSection("settings.meteorite");
    }

    @Override
    void settle() {
        targets = site.find(Material.BEDROCK).stream().map(at -> at.add(0, 0.5, 0)).toList();
        if (targets.isEmpty()) targets = List.of(centre.clone());
    }

    @Override
    void run() {
        if (stage == Stage.STARTED && age % (s.getInt("spawn.period", 5) * 20) == 0 && left > 100) rocks.add(new Rock(targets.get(random(0, targets.size() - 1)).clone()));
        rocks.removeIf(Rock::done);
    }

    @Override
    void open() {
        unlockAll();
    }

    @Override
    void clean(boolean now) {
        rocks.forEach(Rock::remove);
        super.clean(now);
    }

    private static Material any(List<String> names) {
        return Material.valueOf(names.get(random(0, names.size() - 1)).toUpperCase(Locale.ROOT));
    }

    /** One meteorite: flies in, lies glowing for a while, bursts. */
    private final class Rock {
        private final Location target, at;
        private final Vector step;
        private final List<BlockDisplay> body = new ArrayList<>();
        private final List<String> steps = s.getStringList("break.sequence");
        private int flight, resting = -1;

        Rock(Location target) {
            this.target = target;
            double high = s.getDouble("spawn.high", 70), slope = random(s.getDouble("spawn.slope.min"), s.getDouble("spawn.slope.max")), turn = random(0, 2 * Math.PI);
            at = target.clone().add(Math.cos(turn) * slope * high, high, Math.sin(turn) * slope * high);
            Vector way = target.toVector().subtract(at.toVector());
            flight = (int) Math.ceil(way.length() / s.getDouble("spawn.speed", 1.8));
            step = way.multiply(1.0 / flight);
            List<String> blocks = s.getStringList("blocks");
            double core = s.getDouble("body.core-radius", 1), edge = s.getDouble("body.edge-radius", 1.5);
            for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                double away = Math.sqrt(x * x + y * y + z * z);
                if (away > edge || away > core && random(0, 99) >= s.getInt("body.edge-chance", 30)) continue;
                body.add(piece(any(blocks).createBlockData(), x - 0.5f, y - 0.5f, z - 0.5f, 1));
            }
        }

        private BlockDisplay piece(BlockData block, float x, float y, float z, float size) {
            return at.getWorld().spawn(at, BlockDisplay.class, d -> {
                d.setPersistent(false);
                d.setBlock(block);
                d.setTeleportDuration(1);
                d.setViewRange(6);
                d.setTransformation(new Transformation(new Vector3f(x, y, z), new Quaternionf(), new Vector3f(size), new Quaternionf()));
            });
        }

        /** Moves on by a tick; true when nothing is left of it. */
        boolean done() {
            if (flight > 0) {
                at.add(step);
                body.forEach(d -> d.teleport(at));
                puff("settings.particles.meteorite.trail.flame").show(at);
                puff("settings.particles.meteorite.trail.smoke").show(at);
                if (--flight == 0) land();
                return false;
            }
            int pause = (int) (s.getDouble("break.step-time", 0.7) * 20), n = resting++ / pause;
            if (resting % pause != 1) return false;
            if (n < steps.size()) {
                body.getFirst().setBlock(Material.valueOf(steps.get(n)).createBlockData());
                cue("settings.sound.meteorite.break.sound").play(target);
                for (String p : List.of("smoke1", "lava")) puff("settings.particles.meteorite.break-step." + p).show(target.clone().subtract(0.5, 0, 0.5));
                return false;
            }
            burst();
            return true;
        }

        private void land() {
            resting = 0;
            remove();
            body.add(piece(Material.valueOf(steps.getFirst()).createBlockData(), -0.75f, 0, -0.75f, 1.5f));
            cue("settings.sound.meteorite.explosion.sound").play(target);
            for (String p : List.of("blast", "smoke", "sparks", "cloud")) puff("settings.particles.meteorite.explosion." + p).show(target);
            Puff.of("BLOCK 145 offset=1,1,1 speed=0.1 block=" + s.getStringList("blocks").getFirst().toLowerCase(Locale.ROOT)).show(target);
            double range = s.getDouble("explosion-range", 5);
            for (Player p : fighters(target, range)) {
                double near = 1 - p.getLocation().distance(target) / range;
                if (near <= 0) continue;
                p.damage(near * s.getDouble("max-damage", 20));
                p.setVelocity(p.getLocation().toVector().subtract(target.toVector()).setY(0.6).normalize().multiply(0.8 * near + 0.2));
            }
        }

        private void burst() {
            remove();
            cue("settings.sound.meteorite.shards.sound").play(target);
            puff("settings.particles.meteorite.explosion.sparks").show(target);
            puff("settings.particles.meteorite.finale-ring").show(target);
            double xz = s.getDouble("drop-velocity.xz", 0.1);
            if (random(0, 99) < s.getInt("drop-chance", 70)) toss(target.clone().add(0, 1, 0), new Vector(random(-xz, xz), s.getDouble("drop-velocity.y", 0.2) * 2, random(-xz, xz)), plugin.loot().one(rarity));
        }

        void remove() {
            body.forEach(BlockDisplay::remove);
            body.clear();
        }
    }
}
