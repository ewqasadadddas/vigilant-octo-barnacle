package one.lunarix.cases;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.kyori.adventure.title.Title;
import one.lunarix.core.Cue;
import one.lunarix.core.Puff;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * One opening of a case. Eight spots appear around the block, the player hits one of them, it turns into the prize, then the
 * others show what was missed. {@link Shows} has the thirteen looks; everything they create goes through this class and is
 * taken away at the end, also when the server stops halfway.
 */
abstract class Show {
    static final int SPOTS = 8;
    private static final int[][] RING = {{1, 3}, {-1, 3}, {-3, 1}, {-3, -1}, {-1, -3}, {1, -3}, {3, -1}, {3, 1}};

    final LunarixCases plugin;
    final Player player;
    final ConfigurationSection s;
    /** Middle of the case block at its bottom. */
    final Location centre;
    final ThreadLocalRandom random = ThreadLocalRandom.current();
    private final Crate crate;
    private final Crate.Prize prize;
    private final Runnable done;
    private final List<BukkitTask> tasks = new ArrayList<>();
    private final List<Entity> things = new ArrayList<>();
    private final Map<Block, BlockData> blocks = new LinkedHashMap<>();
    private final Map<Entity, Integer> spotOf = new HashMap<>();
    private final Set<Integer> lost = new HashSet<>();
    private boolean selecting, given, over;
    int chosen = -1;

    Show(LunarixCases plugin, Player player, Crate crate, ConfigurationSection settings, Location corner, Runnable done) {
        this.plugin = plugin;
        this.player = player;
        this.crate = crate;
        this.s = settings;
        this.done = done;
        prize = crate.roll();
        centre = corner.clone().add(0.5, 0, 0.5);
    }

    // ------------------------------------------------------------ what a look has to provide

    /** Makes the spots appear and calls {@link #choose()} when the player may pick. */
    abstract void appear();

    /** Destroys the picked spot and calls {@link #win(int, double)}. */
    abstract void picked(int spot);

    /** Takes one of the other spots away; its fake prize is shown right after. */
    abstract void folded(int spot);

    // ------------------------------------------------------------ course of the show

    void start() {
        ConfigurationSection title = s.getConfigurationSection("title");
        after(title.getLong("delay"), () -> player.showTitle(Title.title(Text.of(title.getString("text", "").isBlank() ? "" : title.getString("text")), Text.of(title.getString("subtitle", "")),
            Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(1500), Duration.ofMillis(1000)))));
        appear();
    }

    void choose() {
        selecting = true;
        long limit = s.getLong("select.timeout", 15000);
        after(limit, () -> pick(random.nextInt(SPOTS)));
    }

    private void pick(int spot) {
        if (!selecting) return;
        selecting = false;
        chosen = spot;
        Cue.of(s.getString("hit-sound")).play(spot(spot));
        picked(spot);
    }

    /** True if the entity or block belongs to this show; the click counts only if it is the owner's. */
    boolean hit(Player by, Entity entity) {
        Integer spot = spotOf.get(entity);
        if (spot != null && by == player) pick(spot);
        return spot != null || things.contains(entity);
    }

    boolean hit(Player by, Block block) {
        if (!blocks.containsKey(block)) return false;
        for (int i = 0; i < SPOTS; i++) if (by == player && spot(i).getBlock().equals(block)) pick(i);
        return true;
    }

    boolean owns(Entity e) {
        return things.contains(e);
    }

    /** The prize over the picked spot, then the losers, then the end. */
    void win(int spot, double y) {
        prize(spot, prize, y);
        outline(spot);
        after(2000, this::give);
        long idle = Math.min(s.getLong("finish.idle", s.getLong("reveal.idle", 2500)), 6000);
        for (int i = 0, n = 0; i < SPOTS; i++) {
            int other = i;
            if (i != spot) after(idle + 120L * n++, () -> lose(other));
        }
        after(idle + Math.clamp(s.getLong("finish.before-end", 3500), 2500, 5000), this::end);
    }

    /** Shows what the spot pretends to have held; safe to call twice. */
    final void lose(int spot) {
        if (!lost.add(spot)) return;
        folded(spot);
        prize(spot, crate.any(), loserHeight());
    }

    double loserHeight() {
        return 0.35;
    }

    void give() {
        if (given) return;
        given = true;
        plugin.reward(player, prize);
    }

    /** Also called when the player leaves or the plugin stops: the prize is never lost. */
    void end() {
        if (over) return;
        over = true;
        give();
        tasks.forEach(BukkitTask::cancel);
        things.forEach(Entity::remove);
        blocks.forEach((block, before) -> block.setBlockData(before, false));
        plugin.journal(blocks.keySet(), false);
        done.run();
    }

    // ------------------------------------------------------------ tools for the looks

    Location spot(int i) {
        return centre.clone().add(RING[i][0], 0, RING[i][1]);
    }

    void after(long ms, Runnable then) {
        tasks.add(Bukkit.getScheduler().runTaskLater(plugin, then, Math.max(1, ms / 50)));
    }

    /** Calls step(0), step(1)… every period ticks, then the last action. */
    void steps(int count, int period, IntConsumer step, Runnable then) {
        for (int i = 0; i < count; i++) {
            int n = i;
            tasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> step.accept(n), 1L + (long) n * period));
        }
        if (then != null) tasks.add(Bukkit.getScheduler().runTaskLater(plugin, then, 1L + (long) count * period));
    }

    BukkitTask every(int period, Runnable step) {
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, step, 1, period);
        tasks.add(task);
        return task;
    }

    /** Spots come one by one, then the player may pick. */
    void oneByOne(long delay, IntConsumer spawn) {
        steps(SPOTS, (int) Math.max(1, delay / 50), spawn, this::choose);
    }

    void sound(String path, Location at) {
        Cue.of(s.getString(path)).play(at);
    }

    void puff(String path, Location at) {
        Puff.of(s.getString(path)).show(at);
    }

    void block(Location at, BlockData data) {
        Block block = at.getBlock();
        if (blocks.putIfAbsent(block, block.getBlockData()) == null) plugin.journal(List.of(block), true);
        block.setBlockData(data, false);
    }

    void clear(int spot) {
        spot(spot).getBlock().setType(Material.AIR, false);
    }

    void crumble(Location at, Material of) {
        at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, 0.5, 0), 60, 0.3, 0.3, 0.3, 0, of.createBlockData());
    }

    <T extends Entity> T thing(Location at, Class<T> type, Consumer<T> setup) {
        T entity = at.getWorld().spawn(at, type, e -> {
            e.setPersistent(false);
            setup.accept(e);
        });
        things.add(entity);
        return entity;
    }

    /** A still mob on the spot, looking at the case; hitting it picks the spot. */
    LivingEntity mob(EntityType type, int spot, Location at, Consumer<LivingEntity> setup) {
        Location l = at.clone();
        l.setDirection(centre.toVector().subtract(l.toVector()).setY(0));
        plugin.spawning = true;
        LivingEntity mob = (LivingEntity) at.getWorld().spawnEntity(l, type, org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM, e -> {
            LivingEntity m = (LivingEntity) e;
            m.setPersistent(false);
            m.setRemoveWhenFarAway(false);
            m.setAI(false);
            m.setInvulnerable(true);
            m.setCollidable(false);
            m.setCanPickupItems(false);
            if (m.getEquipment() != null) m.getEquipment().clear();
            if (m instanceof org.bukkit.entity.Ageable a) a.setAdult();
            setup.accept(m);
        });
        plugin.spawning = false;
        things.add(mob);
        if (spot >= 0) spotOf.put(mob, spot);
        return mob;
    }

    /** Something to hit where the spot is only a picture. */
    void target(int spot, Location at, float size) {
        spotOf.put(thing(at, Interaction.class, i -> {
            i.setInteractionWidth(size);
            i.setInteractionHeight(size);
            i.setResponsive(true);
        }), spot);
    }

    void untarget(int spot) {
        spotOf.entrySet().removeIf(e -> {
            if (e.getValue() != spot) return false;
            if (e.getKey() instanceof Interaction) e.getKey().remove();
            return true;
        });
    }

    /** Plays the death of a mob; what it would drop is taken care of by the plugin. */
    void kill(LivingEntity mob) {
        mob.setInvulnerable(false);
        mob.setHealth(0);
    }

    void shoot(Location from, Location to) {
        Vector way = to.toVector().subtract(from.toVector());
        things.add(from.getWorld().spawnArrow(from, way.normalize(), 1.6f, 0, org.bukkit.entity.Arrow.class));
        Cue.of("ENTITY_SKELETON_SHOOT HOSTILE 1 0.9-1.1").play(from);
    }

    /** The prize hangs in the air as a dropped item with its name. */
    private void prize(int spot, Crate.Prize what, double y) {
        ItemStack icon = what.icon();
        Location at = spot(spot).add(0, y, 0);
        Item item = at.getWorld().dropItem(at, icon, i -> {
            i.setPersistent(false);
            i.setCanPlayerPickup(false);
            i.setCanMobPickup(false);
            i.setGravity(false);
            i.setUnlimitedLifetime(true);
            i.customName(Text.of(player, what.title()));
            i.setCustomNameVisible(true);
        });
        item.setVelocity(new Vector());
        things.add(item);
    }

    private void outline(int spot) {
        Location corner = spot(spot).subtract(0.5, 0, 0.5);
        every(1, () -> {
            for (int i = 0; i < 4; i++) {
                double t = random.nextDouble();
                boolean alongX = random.nextBoolean(), far = random.nextBoolean();
                corner.getWorld().spawnParticle(Particle.FLAME, corner.clone().add(alongX ? t : far ? 1 : 0, 0.05, alongX ? far ? 1 : 0 : t), 1, 0, 0, 0, 0);
            }
        });
    }
}
