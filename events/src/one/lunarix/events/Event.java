package one.lunarix.events;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.util.TriState;
import one.lunarix.core.Cue;
import one.lunarix.core.Puff;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/** An event from the announcement to its end. Its file gives the texts, times, sounds and particles; the subclasses say what goes on. */
abstract class Event {
    /** status: lines for /event delay; bar: text of the boss bar. Both are names in the event's file. */
    enum Stage {
        PRESTART("prestart", ""), STARTED("start", "started"), ACTIVATED("duration", "activated"), DESTROY("end", "destroy");

        final String status, bar;

        Stage(String status, String bar) {
            this.status = status;
            this.bar = bar;
        }
    }

    final LunarixEvents plugin;
    final String id;
    final ConfigurationSection c;
    final Rarity rarity;
    final Map<Location, Hoard> hoards = new HashMap<>(); // block, what is in it; null while the chest is shut
    final Map<UUID, String> foes = new HashMap<>(); // our monsters and the pattern of their names
    Stage stage = Stage.PRESTART;
    Location centre;
    String caller = ""; // the player, if one has called it with an item
    int age, left; // ticks since the stage began and until it ends
    private final BossBar bar;
    private final Map<String, Puff> puffs = new HashMap<>();
    private final Set<Player> watching = new HashSet<>();
    private String region;
    private boolean over;

    Event(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        this.plugin = plugin;
        this.id = id;
        this.c = c;
        this.rarity = rarity;
        left = seconds(Stage.PRESTART) * 20;
        String style = c.getString("Bossbar.style", "SOLID").replace("SEGMENTED", "NOTCHED").replace("SOLID", "PROGRESS");
        bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.valueOf(c.getString("Bossbar.color", "RED")), BossBar.Overlay.valueOf(style));
    }

    /** Makes it begin at once in the middle of this block. */
    final void call(Location block, String player) {
        centre = block.toBlockLocation().add(0.5, 0, 0.5);
        caller = player;
        left = 1;
    }

    /** Nobody builds or breaks within the radius until the event is over. */
    final void guard(int radius) {
        if (!plugin.guarded()) return;
        region = id + "_" + centre.getBlockX() + "_" + centre.getBlockZ();
        Guard.protect(region, centre, radius, plugin.getConfig().getConfigurationSection("flags"));
    }

    // ------------------------------------------------------------ what goes on

    /** Puts everything in place; false if that is not done yet. Called again until it is true. */
    abstract boolean appear();

    /** Every tick after the event has appeared. */
    void run() {}

    void open() {}

    void close() {}

    /** Takes everything away. now: the server is stopping, nothing can be left for later. */
    void clean(boolean now) {}

    // ------------------------------------------------------------ life

    int seconds(Stage stage) {
        return c.getInt("Time." + switch (stage) { case PRESTART -> "prestart"; case STARTED -> "start"; case ACTIVATED -> "activated"; case DESTROY -> "destroy"; });
    }

    final void tick() {
        if (left % 20 == 0) {
            showBar();
            if (stage == Stage.PRESTART && left <= 200) appear();
            if (stage == Stage.PRESTART && left / 20 == c.getInt("Message.prestart-reminders.at", -1)) broadcast("prestart-reminders");
            if (stage == Stage.STARTED && left > 0 && left / 20 <= c.getInt("settings.sound.before-open.countdown-time")) cue("settings.sound.before-open.sound").play(centre);
        }
        if (stage != Stage.PRESTART) run();
        age++;
        if (--left <= 0 && !over) next();
    }

    private void next() {
        switch (stage) {
            case PRESTART -> {
                if (over || !appear()) {
                    left = 20;
                    return;
                }
                enter(Stage.STARTED);
                broadcast("spawn");
                Cue thunder = cue("Spawn-Sound.sound");
                if (c.getBoolean("Spawn-Sound.toggle")) Bukkit.getOnlinePlayers().forEach(thunder::play);
            }
            case STARTED -> {
                enter(Stage.ACTIVATED);
                open();
            }
            case ACTIVATED -> {
                close();
                if (over) return;
                if (c.getBoolean("Time.destroy-toggle")) enter(Stage.DESTROY);
                else finish(false);
            }
            case DESTROY -> finish(false);
        }
    }

    private void enter(Stage next) {
        stage = next;
        age = 0;
        left = Math.max(1, seconds(next) * 20);
    }

    final void finish(boolean now) {
        if (over) return;
        over = true;
        watching.forEach(p -> p.hideBossBar(bar));
        hoards.values().forEach(h -> {
            if (h != null) h.close();
        });
        for (UUID foe : foes.keySet()) if (Bukkit.getEntity(foe) instanceof LivingEntity mob) mob.remove();
        clean(now);
        if (region != null) Guard.release(region, centre.getWorld());
        plugin.finished(this);
    }

    final boolean over() {
        return over;
    }

    // ------------------------------------------------------------ words, sounds, particles

    String name() {
        return c.getString("Settings.name", id);
    }

    Object[] args() {
        int seconds = (left + 19) / 20;
        Location at = centre == null ? new Location(null, 0, 0, 0) : centre;
        int x = at.getBlockX(), y = at.getBlockY(), z = at.getBlockZ();
        return new Object[] {"name", name(), "timer", seconds, "time", seconds, "TimeOpen", seconds, "TimeEvent", seconds, "timer_pretty", Text.time(Duration.ofSeconds(seconds)), "loot", rarity.label(), "cords", x + " " + y + " " + z, "x", x, "y", y, "z", z, "player", caller};
    }

    final void broadcast(String message) {
        List<String> lines = c.getStringList("Message." + message + ".lines");
        for (Player p : Bukkit.getOnlinePlayers()) for (String line : lines) Text.send(p, line, args());
    }

    /** Lines for /event delay. */
    final List<String> status() {
        String path = "Command." + stage.status;
        return c.getStringList(c.contains(path) ? path : "Command.place");
    }

    String barText() {
        return c.getString("Bossbar.stroke." + stage.bar, "");
    }

    /** Who sees the boss bar. */
    Collection<Player> viewers() {
        return centre.getNearbyPlayers(c.getDouble("Settings.radius", 50));
    }

    private void showBar() {
        String text = stage == Stage.PRESTART || !c.getBoolean("Bossbar.toggle") ? "" : barText();
        if (!text.isEmpty()) {
            bar.name(Text.of(null, text, args()));
            bar.progress(Math.clamp((float) left / Math.max(1, seconds(stage) * 20), 0, 1));
        }
        Set<Player> near = text.isEmpty() ? Set.of() : new HashSet<>(viewers());
        for (Player p : Set.copyOf(watching)) if (!near.contains(p)) {
            p.hideBossBar(bar);
            watching.remove(p);
        }
        for (Player p : near) if (watching.add(p)) p.showBossBar(bar);
    }

    final Cue cue(String path) {
        return Cue.of(c.getString(path));
    }

    /** A particle section of the event's file. */
    final Puff puff(String path) {
        return puffs.computeIfAbsent(path, k -> {
            ConfigurationSection s = c.getConfigurationSection(k);
            return s == null ? Puff.of(null) : Puff.of("%s %d offset=%s,%s,%s speed=%s at=%s,%s,%s".formatted(s.getString("particle"), s.getInt("amount"), s.getDouble("v1"), s.getDouble("v2"), s.getDouble("v3"), s.getDouble("speed"),
                s.getDouble("offset.x"), s.getDouble("offset.y"), s.getDouble("offset.z")));
        });
    }

    static double random(double from, double to) {
        return to > from ? ThreadLocalRandom.current().nextDouble(from, to) : from;
    }

    static int random(int from, int to) {
        return to > from ? ThreadLocalRandom.current().nextInt(from, to + 1) : from;
    }

    /** Throws a thing out, with a trail behind it. */
    final void toss(Location from, Vector push, ItemStack thing) {
        ConfigurationSection trail = c.getConfigurationSection("settings.particles.item");
        Item item = from.getWorld().dropItem(from, thing, d -> {
            d.setVelocity(push);
            d.setInvulnerable(true);
            d.setPickupDelay(15);
            d.setVisualFire(trail != null && trail.getBoolean("fire") ? TriState.TRUE : TriState.NOT_SET);
        });
        if (trail == null) return;
        Puff puff = puff("settings.particles.item");
        int[] left = {trail.getInt("time") * 20};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            if (item.isDead() || item.isOnGround() || left[0]-- <= 0) {
                task.cancel();
                if (!item.isDead()) item.setVisualFire(TriState.NOT_SET);
            } else puff.show(item.getLocation());
        }, 1, 1);
    }

    // ------------------------------------------------------------ chests

    /** Fills a chest and lets people in. */
    final void unlock(Location block) {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("chest");
        Hoard hoard = new Hoard(plugin, Text.of(c.getString("Settings.nameGui", name())));
        hoard.fill(plugin, plugin.loot().pick(rarity, random(s.getInt("min"), s.getInt("max"))));
        hoards.put(block, hoard);
    }

    /** Somebody has clicked a block of the structure with the right or the left button. True if it is one of ours. */
    boolean use(Player p, Block block, boolean right) {
        Location at = block.getLocation();
        if (!hoards.containsKey(at)) return false;
        Hoard hoard = hoards.get(at);
        if (!right) return true;
        if (hoard != null) hoard.open(p);
        else Cue.of(plugin.getConfig().getString("chest.sounds.locked")).play(p);
        return true;
    }

    /** Survivors this event has anything to do with: no flying staff and nobody hidden. */
    static List<Player> fighters(Location at, double radius) {
        return at.getNearbyPlayers(radius).stream().filter(p -> p.getGameMode() == GameMode.SURVIVAL && !p.isInvisible() && !p.hasMetadata("vanished")).toList();
    }

    // ------------------------------------------------------------ mobs

    /** A monster of this event with its health over its head. Its death comes to {@link #died}. */
    final LivingEntity foe(Location at, EntityType type, double health, double damage, String format) {
        LivingEntity mob = (LivingEntity) at.getWorld().spawnEntity(at, type, CreatureSpawnEvent.SpawnReason.CUSTOM, e -> {
            LivingEntity m = (LivingEntity) e;
            m.setPersistent(false);
            m.setRemoveWhenFarAway(false);
            m.setCanPickupItems(false);
            m.getAttribute(Attribute.MAX_HEALTH).setBaseValue(health);
            m.setHealth(health);
            if (damage > 0 && m.getAttribute(Attribute.ATTACK_DAMAGE) != null) m.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(damage);
            if (m instanceof PiglinAbstract p) p.setImmuneToZombification(true);
            if (m instanceof Zombie z) {
                z.setShouldBurnInDay(false);
                z.setAdult();
            }
            if (m instanceof AbstractSkeleton s) s.setShouldBurnInDay(false);
            m.setCustomNameVisible(true);
        });
        foes.put(mob.getUniqueId(), format);
        label(mob);
        return mob;
    }

    final void label(LivingEntity mob) {
        String health = Text.money(Math.ceil(mob.getHealth())), max = Text.money(mob.getAttribute(Attribute.MAX_HEALTH).getValue());
        mob.customName(Text.of(null, foes.get(mob.getUniqueId()), "MobHealth", health, "MobMaxHealth", max, "MobHealthMax", max));
    }

    /** killer is null if nobody helped. */
    void died(LivingEntity mob, Player killer) {}
}
