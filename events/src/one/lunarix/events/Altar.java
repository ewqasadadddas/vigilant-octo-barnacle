package one.lunarix.events;

import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import one.lunarix.core.Puff;
import one.lunarix.core.Text;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

/** The altar of the undead: monsters rise from it one after another; killing them pays money and sometimes gives a thing. */
final class Altar extends Event {
    private Site site;
    private int called, killed, quiet;

    Altar(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
    }

    private int total() {
        return c.getInt("Settings.MobCount", 30);
    }

    @Override
    int seconds(Stage stage) {
        return switch (stage) { case PRESTART -> 0; case STARTED -> c.getInt("Time.Called"); case ACTIVATED -> c.getInt("Time.Open"); case DESTROY -> c.getInt("Time.destroy"); };
    }

    @Override
    Object[] args() {
        return Stream.concat(Stream.of(super.args()), Stream.of("CountMob", total() - killed, "MaxMob", total())).toArray();
    }

    @Override
    String barText() {
        return c.getString("Bossbar.stroke." + (stage == Stage.STARTED ? "Called" : stage == Stage.ACTIVATED ? "Open" : "destroy"), "");
    }

    @Override
    boolean appear() {
        if (site == null) {
            site = new Site(plugin, plugin.blueprint(id), centre);
            cue("Sound.Place").play(centre);
        }
        return site.ready();
    }

    @Override
    void run() {
        if (age % 4 == 0) Puff.of("SOUL 3 offset=1.5,0.3,1.5 speed=0.02 y=1").show(centre);
        if (stage != Stage.ACTIVATED) return;
        if (called < total() && (foes.isEmpty() || age % (c.getInt("Time.MobSpawning", 10) * 20) == 0)) rise();
        quiet = foes.isEmpty() ? quiet + 1 : 0;
        if (killed >= total() || called >= total() && quiet > c.getInt("Time.NoMobsTimeout", 30) * 20) left = 1;
    }

    /** A monster flies out of the altar and comes down beside it. */
    private void rise() {
        called++;
        var kinds = c.getMapList("Mobs");
        Map<?, ?> kind = kinds.get(random(0, kinds.size() - 1));
        LivingEntity mob = foe(centre.clone().add(0, 1, 0), EntityType.valueOf(kind.get("Type").toString()), ((Number) kind.get("Health")).doubleValue(), ((Number) kind.get("Damage")).doubleValue(), kind.get("Name").toString());
        mob.setAI(false);
        mob.setInvulnerable(true);
        int up = c.getInt("Time.MobFlyUp", 15), side = c.getInt("Time.MobFlySide", 20);
        double turn = random(0, 2 * Math.PI), far = random(4.0, 7.0), high = c.getDouble("Settings.MobFlyHeight", 3);
        Location from = mob.getLocation(), to = centre.clone().add(Math.cos(turn) * far, 0, Math.sin(turn) * far);
        to.setY(Math.min(centre.getY() + high, to.getWorld().getHighestBlockYAt(to, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1));
        String[] dark = c.getString("Settings.MobParticleFly", "REDSTONE 0 0 0").split(" "), light = c.getString("Settings.MobParticleFinish", "REDSTONE 255 255 255").split(" ");
        int[] t = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            if (mob.isDead() || t[0]++ >= up + side) {
                task.cancel();
                if (mob.isDead()) return;
                mob.setAI(true);
                mob.setInvulnerable(false);
                dust(light).show(mob.getLocation());
                Player near = mob.getLocation().getNearbyPlayers(24).stream().findAny().orElse(null);
                if (mob instanceof Mob m && near != null) m.setTarget(near);
                return;
            }
            double rise = Math.min(1, (double) t[0] / up), slide = Math.max(0, (double) (t[0] - up) / side);
            Location now = from.clone().add((to.getX() - from.getX()) * slide, high * rise + (to.getY() - from.getY() - high) * slide, (to.getZ() - from.getZ()) * slide);
            mob.teleport(now);
            dust(dark).show(now);
        }, 1, 1);
    }

    private static Puff dust(String[] rgb) {
        return Puff.of("DUST 6 offset=0.3,0.6,0.3 size=1.4 y=1 color=%02X%02X%02X".formatted(Integer.parseInt(rgb[1]), Integer.parseInt(rgb[2]), Integer.parseInt(rgb[3])));
    }

    @Override
    void died(LivingEntity mob, Player killer) {
        killed++;
        if (killer == null) return;
        long sum = random(c.getInt("Money.Min"), c.getInt("Money.Max"));
        if (plugin.pay(killer, sum)) Text.send(killer, c.getString("Money.Text"), "count", Text.money(sum));
        if (random(0, 99) < c.getInt("Settings.ChanceDrop", 50)) mob.getWorld().dropItem(mob.getLocation().add(0, 0.5, 0), plugin.loot().one(rarity));
    }

    @Override
    void clean(boolean now) {
        cue("Sound.Stop").play(centre);
        Puff.of("BLOCK " + c.getInt("Animation.Debris.count", 100) + " offset=2,1,2 speed=0.4 block=" + c.getString("Animation.Debris.block", "stone").toLowerCase(Locale.ROOT)).show(centre);
        if (site == null) return;
        if (now) site.restoreNow();
        else site.restore(() -> { });
    }
}
