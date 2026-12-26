package one.lunarix.teleport;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.title.Title;
import net.milkbowl.vault.economy.Economy;
import one.lunarix.core.Cue;
import one.lunarix.core.LunarixCore;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Random teleport. Every kind in the config says where to look for a landing point, what it costs and who may use it. */
final class RandomTeleport {
    private final LunarixTeleport plugin;
    private final Economy economy;
    private final boolean claims;
    private final Set<UUID> busy = new HashSet<>();
    private final Map<UUID, Long> restUntil = new HashMap<>(), softUntil = new HashMap<>(), askedUntil = new HashMap<>();
    private final Map<UUID, String> asked = new HashMap<>();
    private final Map<String, Long> kindUntil = new HashMap<>(); // "<uuid> <kind>"
    private final Deque<Location> ready = new ArrayDeque<>(); // landing points for the pit, chunks kept loaded
    private final Map<String, Location> structures = new HashMap<>();
    private boolean refilling;

    RandomTeleport(LunarixTeleport plugin) {
        this.plugin = plugin;
        var manager = plugin.getServer().getPluginManager();
        var service = manager.isPluginEnabled("Vault") ? plugin.getServer().getServicesManager().getRegistration(Economy.class) : null;
        economy = service == null ? null : service.getProvider();
        claims = manager.isPluginEnabled("WorldGuard");
    }

    private ConfigurationSection config() {
        return plugin.getConfig().getConfigurationSection("rtp");
    }

    Set<String> kinds() {
        return config().getConfigurationSection("kinds").getKeys(false);
    }

    String pitWorld() {
        return config().getString("pit.world");
    }

    double pitY() {
        return config().getDouble("pit.below-y");
    }

    boolean soft(Player p) {
        return softUntil.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    void forget(Player p) {
        for (Map<UUID, ?> map : List.of(softUntil, askedUntil, asked)) map.remove(p.getUniqueId());
        busy.remove(p.getUniqueId());
    }

    /** Finds the structures once (kept in structures.yml) and fills the queue for the pit. */
    void prepare() {
        File file = new File(plugin.getDataFolder(), "structures.yml");
        YamlConfiguration known = YamlConfiguration.loadConfiguration(file);
        for (String kind : kinds()) {
            ConfigurationSection s = config().getConfigurationSection("kinds." + kind);
            World world = Bukkit.getWorld(s.getString("world", ""));
            if (!s.isString("structure") || world == null) continue;
            if (!known.isSet(kind)) {
                var structure = RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE).get(Key.key(s.getString("structure")));
                var found = structure == null ? null : world.locateNearestStructure(new Location(world, 0, 0, 0), structure, s.getInt("search-chunks", 100), false);
                known.set(kind, found == null ? "none" : found.getLocation().getBlockX() + " " + found.getLocation().getBlockZ());
                plugin.getLogger().info("РТП " + kind + ": " + (found == null ? "структура рядом не найдена" : "структура на " + known.getString(kind)));
            }
            String[] at = known.getString(kind).split(" ");
            if (at.length == 2) structures.put(kind, new Location(world, Integer.parseInt(at[0]), 0, Integer.parseInt(at[1])));
        }
        try {
            known.save(file);
        } catch (IOException e) {
            plugin.getSLF4JLogger().warn("Не сохранился {}", file, e);
        }
        refill();
    }

    /** sure: the player has seen the price in the menu and need not repeat the command. */
    void request(Player p, String kind, boolean sure) {
        ConfigurationSection s = config().getConfigurationSection("kinds." + kind);
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis(), rest = restUntil.getOrDefault(id, 0L) - now, kindRest = kindUntil.getOrDefault(id + " " + kind, 0L) - now;
        double price = s == null ? 0 : s.getDouble("price");
        List<String> ranks = s == null ? List.of() : s.getStringList("permissions");
        if (s == null) plugin.say(p, "unknownKind", "kind", kind);
        else if (busy.contains(id)) plugin.say(p, "busy");
        else if (!ranks.isEmpty() && ranks.stream().noneMatch(p::hasPermission)) plugin.say(p, "noRank", "rank", s.getString("rank"));
        else if (rest > 0) plugin.say(p, "cooldown", "time", (rest + 999) / 1000);
        else if (kindRest > 0) plugin.say(p, "kindCooldown", "time", Text.time(Duration.ofMillis(kindRest)));
        else if (Bukkit.getOnlinePlayers().size() < s.getInt("min-online")) plugin.say(p, "minOnline", "online", s.getInt("min-online"));
        else if (price > 0 && economy == null) plugin.say(p, "economyMissing");
        else if (price > 0 && !economy.has(p, price)) plugin.say(p, "noMoney");
        else if (price > 0 && !sure && !(kind.equals(asked.get(id)) && askedUntil.getOrDefault(id, 0L) > now)) {
            asked.put(id, kind);
            askedUntil.put(id, now + config().getLong("confirm-seconds") * 1000);
            plugin.say(p, "confirm", "price", Text.money(price));
        } else {
            asked.remove(id);
            Centre centre = centre(p, kind, s);
            if (centre.refusal != null) {
                plugin.say(p, centre.refusal);
                return;
            }
            busy.add(id);
            restUntil.put(id, now + config().getLong("cooldown-seconds") * 1000);
            plugin.say(p, "searching");
            search(centre, s, config().getInt("attempts")).whenComplete((ground, error) -> {
                busy.remove(id);
                if (error != null) plugin.getSLF4JLogger().warn("РТП {} для {}", kind, p.getName(), error);
                if (!p.isOnline()) return;
                if (ground == null) plugin.say(p, "notFound");
                else if (price > 0 && !economy.withdrawPlayer(p, price).transactionSuccess()) plugin.say(p, "noMoney");
                else {
                    if (s.isInt("cooldown-seconds")) kindUntil.put(id + " " + kind, System.currentTimeMillis() + s.getLong("cooldown-seconds") * 1000);
                    land(p, ground);
                }
            });
        }
    }

    /** Where to look: a ring around a point, or the reason why there is nowhere to go. */
    private record Centre(Location at, int from, int to, String refusal) {
        static Centre none(String refusal) {
            return new Centre(null, 0, 0, refusal);
        }
    }

    private Centre centre(Player p, String kind, ConfigurationSection s) {
        World world = Bukkit.getWorld(s.getString("world", "world"));
        if (world == null) return Centre.none("notFound");
        int from = s.getInt("from"), to = s.getInt("to");
        return switch (s.getString("mode", "area")) {
            case "area" -> new Centre(new Location(world, s.getInt("x"), 0, s.getInt("z")), from, to, null);
            case "structure" -> structures.containsKey(kind) ? new Centre(structures.get(kind), 0, to, null) : Centre.none("notFound");
            case "near_player" -> {
                List<Player> others = world.getPlayers().stream().filter(o -> o != p && o.getGameMode() == GameMode.SURVIVAL && p.canSee(o)).toList();
                yield others.isEmpty() ? Centre.none("noPlayers") : new Centre(any(others).getLocation(), from, to, null);
            }
            case "near_base" -> {
                List<Location> bases = claims ? Claims.foreign(p, world) : List.of();
                yield bases.isEmpty() ? Centre.none("noBase") : new Centre(any(bases), from, to, null);
            }
            default -> {
                Location event = LunarixCore.event();
                yield event == null ? Centre.none("eventInactive") : new Centre(event, from, to, null);
            }
        };
    }

    private static <T> T any(List<T> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }

    private CompletableFuture<Location> search(Centre centre, ConfigurationSection s, int attempts) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double turn = random.nextDouble(2 * Math.PI), away = centre.from + (centre.to - centre.from) * Math.sqrt(random.nextDouble());
        int x = centre.at.getBlockX() + (int) (Math.cos(turn) * away), z = centre.at.getBlockZ() + (int) (Math.sin(turn) * away);
        World world = centre.at.getWorld();
        return world.getChunkAtAsync(x >> 4, z >> 4).thenCompose(chunk -> {
            Location ground = ground(world, x, z, s);
            if (ground != null && world.getWorldBorder().isInside(ground) && !(claims && Claims.at(ground))) return CompletableFuture.completedFuture(ground);
            return attempts > 1 ? search(centre, s, attempts - 1) : CompletableFuture.completedFuture(null);
        });
    }

    /** A free place to stand in the column, or null. Under the sky only the surface counts, under a roof any floor. */
    private Location ground(World world, int x, int z, ConfigurationSection s) {
        boolean roof = s.getBoolean("roof");
        String floor = s.getString("floor", ".*");
        List<Integer> floors = new ArrayList<>();
        for (int y = Math.min(s.getInt("max-y", 319), roof ? 319 : world.getHighestBlockYAt(x, z)); y >= s.getInt("min-y"); y--) {
            Block block = world.getBlockAt(x, y, z);
            if (block.isPassable() && !block.isLiquid()) continue;
            String type = block.getType().name();
            if (block.isSolid() && type.matches(floor) && !type.matches(config().getString("bad-floor")) && free(block.getRelative(BlockFace.UP)) && free(block.getRelative(BlockFace.UP, 2))) floors.add(y);
            if (!roof) break;
        }
        return floors.isEmpty() ? null : new Location(world, x + 0.5, any(floors) + 1, z + 0.5);
    }

    private static boolean free(Block block) {
        return block.isPassable() && !block.isLiquid() && block.getType() != Material.FIRE && block.getType() != Material.SOUL_FIRE;
    }

    /** Drops the player onto the point slowly and unharmed. */
    private void land(Player p, Location ground) {
        ConfigurationSection landing = config().getConfigurationSection("landing");
        Location to = ground.clone();
        for (int i = 0; i < landing.getInt("drop-height") && free(to.getBlock().getRelative(BlockFace.UP, 2)); i++) to.add(0, 1, 0);
        to.setYaw(p.getYaw());
        softUntil.put(p.getUniqueId(), System.currentTimeMillis() + landing.getLong("fall-protection-seconds") * 1000);
        p.setFallDistance(0);
        p.teleportAsync(to).thenAccept(done -> {
            if (!done) {
                plugin.say(p, "failed");
                return;
            }
            for (String line : landing.getStringList("effects")) {
                String[] e = line.split(";");
                p.addPotionEffect(new PotionEffect(RegistryAccess.registryAccess().getRegistry(RegistryKey.MOB_EFFECT).getOrThrow(Key.key(e[0].toLowerCase(Locale.ROOT))), Integer.parseInt(e[1]) * 20, Integer.parseInt(e[2]) - 1, false, false));
            }
            Object[] args = {"x", ground.getBlockX(), "y", ground.getBlockY(), "z", ground.getBlockZ()};
            p.showTitle(Title.title(Text.of(p, landing.getString("title", ""), args), Text.of(p, landing.getString("subtitle", ""), args),
                Title.Times.times(Duration.ofMillis(500), Duration.ofMillis(2500), Duration.ofMillis(500))));
            Cue.of(landing.getString("sound")).play(p);
        });
    }

    /** The player jumped into the pit at spawn. */
    void fall(Player p) {
        if (!busy.add(p.getUniqueId())) return;
        Location point = ready.poll();
        refill();
        (point != null ? CompletableFuture.completedFuture(point) : searchPit()).whenComplete((ground, error) -> {
            if (ground == null) p.teleportAsync(p.getWorld().getSpawnLocation());
            else land(p, ground);
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                busy.remove(p.getUniqueId());
                if (ground != null) ground.getChunk().removePluginChunkTicket(plugin);
            }, 60);
        });
    }

    private CompletableFuture<Location> searchPit() {
        String kind = config().getString("pit.kind", "small");
        ConfigurationSection s = config().getConfigurationSection("kinds." + kind);
        Centre centre = centre(null, kind, s);
        return centre.at == null ? CompletableFuture.completedFuture(null) : search(centre, s, config().getInt("attempts"));
    }

    private void refill() {
        if (refilling || ready.size() >= config().getInt("pit.ready-points")) return;
        refilling = true;
        searchPit().whenComplete((ground, error) -> {
            refilling = false;
            if (ground == null) return;
            ground.getChunk().addPluginChunkTicket(plugin);
            ready.add(ground);
            refill();
        });
    }
}
