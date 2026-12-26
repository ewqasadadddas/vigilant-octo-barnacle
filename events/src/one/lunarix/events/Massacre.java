package one.lunarix.events;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.kyori.adventure.title.Title;
import one.lunarix.core.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

/** The hell massacre: a world behind the portal at spawn where waves of piglins and skeletons have to be killed. */
final class Massacre extends Event {
    private final ConfigurationSection control;
    private final World world;
    private int kills;

    Massacre(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
        control = c.getConfigurationSection("Mobs.spawn-control");
        world = plugin.getServer().getWorld(c.getString("Generator.world-event", "event"));
    }

    private Location point(World world, String key) {
        String[] at = c.getString("Generator." + key, "0 65 0").split(" ");
        return new Location(world, Double.parseDouble(at[0]) + 0.5, Double.parseDouble(at[1]), Double.parseDouble(at[2]) + 0.5);
    }

    private Location exit() {
        return point(plugin.getServer().getWorld(c.getString("Generator.world-spawn", "spawn")), "spawn_coords");
    }

    private List<Location> spots(String kind) {
        return c.getStringList("MobLocations." + kind).stream().map(line -> line.split(";")).map(at -> new Location(world, Double.parseDouble(at[1]), Double.parseDouble(at[2]), Double.parseDouble(at[3]))).toList();
    }

    @Override
    boolean appear() {
        if (centre == null) {
            centre = point(world, "adrez_cords");
            Stream.concat(spots("EASY").stream(), spots("HARD").stream()).forEach(at -> at.getChunk().addPluginChunkTicket(plugin));
        }
        return true;
    }

    boolean isOpen() {
        return stage == Stage.ACTIVATED && !over();
    }

    World world() {
        return world;
    }

    /** True if the player may not use this command in the massacre. */
    boolean blocks(Player p, String command) {
        return p.getWorld() == world && c.getStringList("Blocked-commands").contains(command);
    }

    @Override
    void run() {
        if (stage == Stage.ACTIVATED && age % (control.getInt("time-for-spawn-mob", 15) * 20) == 0 && !world.getPlayers().isEmpty()) wave();
    }

    private void wave() {
        List<String> kinds = control.getStringList("mob");
        for (int n = random(control.getInt("spawn-mob.min", 10), control.getInt("spawn-mob.max", 20)); n > 0 && kills + foes.size() < control.getInt("need-kills"); n--) {
            String[] kind = kinds.get(random(0, kinds.size() - 1)).split(";"), health = kind[2].split("-");
            List<Location> spots = spots(kind[3]);
            if (spots.isEmpty()) continue;
            LivingEntity mob = foe(spots.get(random(0, spots.size() - 1)), EntityType.valueOf(kind[0]), random(Integer.parseInt(health[0]), Integer.parseInt(health[1])), 0, control.getString("holo"));
            mob.addScoreboardTag("lunarix_" + kind[3].toLowerCase(Locale.ROOT));
            EntityEquipment gear = mob.getEquipment();
            gear.setItemInMainHand(ItemStack.of(Material.valueOf(kind[1])));
            gear.setItemInMainHandDropChance(0);
        }
    }

    @Override
    void died(LivingEntity mob, Player killer) {
        if (killer != null) {
            kills++;
            ConfigurationSection target = c.getConfigurationSection("Reward-targets." + (mob.getScoreboardTags().contains("lunarix_hard") ? "hard" : "easy"));
            if (random(0, 99) < target.getInt("Chance")) mob.getWorld().dropItem(mob.getLocation().add(0, 1, 0), plugin.loot().one(plugin.rarity(target.getString("Loot"))));
        }
        if (kills >= control.getInt("need-kills")) left = 1;
    }

    @Override
    Object[] args() {
        return Stream.concat(Stream.of(super.args()), Stream.of("mobs", Math.max(0, control.getInt("need-kills") - kills))).toArray();
    }

    @Override
    String barText() {
        return stage == Stage.ACTIVATED ? c.getString("Bossbar.text", "") : "";
    }

    @Override
    Collection<Player> viewers() {
        return world.getPlayers();
    }

    void enter(Player p) {
        p.teleportAsync(centre);
    }

    @Override
    void clean(boolean now) {
        Title title = Title.title(Text.of(c.getString("Title", "")), Text.of(c.getString("Subtitle", "")), Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofMillis(700)));
        for (Player p : world.getPlayers()) {
            p.showTitle(title);
            if (now) p.teleport(exit());
            else plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (p.getWorld() == world) p.teleportAsync(exit());
            }, 200); // time to pick up what lies around
        }
        world.removePluginChunkTickets(plugin);
    }

    /** Whoever logged out here comes back to spawn if the massacre is over. */
    static void evict(LunarixEvents plugin, Player p, ConfigurationSection c) {
        if (p.getWorld().getName().equals(c.getString("Generator.world-event"))) p.teleportAsync(plugin.getServer().getWorld(c.getString("Generator.world-spawn", "spawn")).getSpawnLocation());
    }
}
