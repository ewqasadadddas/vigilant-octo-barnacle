package one.lunarix.regions;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/** All claims: data.yml, an index by chunk, and the WorldGuard regions behind them. */
final class Claims {
    private final LunarixRegions plugin;
    private final File file;
    private final Map<Integer, Claim> byId = new TreeMap<>();
    private final Map<String, Map<Long, List<Claim>>> byChunk = new HashMap<>();
    private int next = 1;

    Claims(LunarixRegions plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "data.yml");
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        next = data.getInt("next", 1);
        var saved = data.getConfigurationSection("claims");
        if (saved != null) for (String id : saved.getKeys(false)) index(new Claim(Integer.parseInt(id), saved.getConfigurationSection(id)));
    }

    Collection<Claim> all() {
        return byId.values();
    }

    Claim get(int id) {
        return byId.get(id);
    }

    List<Claim> of(UUID owner) {
        return byId.values().stream().filter(c -> c.owner.equals(owner)).toList();
    }

    private void index(Claim c) {
        byId.put(c.id, c);
        Map<Long, List<Claim>> chunks = byChunk.computeIfAbsent(c.world, w -> new HashMap<>());
        for (int x = c.x - c.radius >> 4; x <= c.x + c.radius >> 4; x++)
            for (int z = c.z - c.radius >> 4; z <= c.z + c.radius >> 4; z++) chunks.computeIfAbsent(Chunk.getChunkKey(x, z), k -> new ArrayList<>()).add(c);
    }

    private List<Claim> near(Location l) {
        return byChunk.getOrDefault(l.getWorld().getName(), Map.of()).getOrDefault(Chunk.getChunkKey(l), List.of());
    }

    Claim at(Location l) {
        for (Claim c : near(l)) if (c.contains(l)) return c;
        return null;
    }

    /** The claim whose block stands exactly here. */
    Claim byBlock(Location l) {
        for (Claim c : near(l)) if (c.isBlock(l)) return c;
        return null;
    }

    private static RegionManager regions(World world) {
        return WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
    }

    ProtectedRegion region(Claim c) {
        World world = c.world();
        RegionManager regions = world == null ? null : regions(world);
        return regions == null ? null : regions.getRegion(c.regionId());
    }

    boolean belongs(Player p, Claim c) {
        ProtectedRegion region = region(c);
        return c.owner.equals(p.getUniqueId()) || region != null && region.getMembers().contains(p.getUniqueId());
    }

    private static ProtectedCuboidRegion cube(String id, Location at, int radius) {
        BlockVector3 centre = BlockVector3.at(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        return new ProtectedCuboidRegion(id, centre.subtract(radius, radius, radius), centre.add(radius, radius, radius));
    }

    /** Message key of what is in the way of a new region, or null. */
    String obstacle(Player p, Location at, int radius) {
        List<ProtectedRegion> crossed = new ArrayList<>();
        regions(at.getWorld()).getApplicableRegions(cube("probe", at, radius)).forEach(crossed::add);
        if (crossed.stream().anyMatch(r -> !r.getOwners().contains(p.getUniqueId()))) return "regionCrosses";
        return crossed.size() >= plugin.getConfig().getInt("max-overlapping") ? "regionOverlapLimit" : null;
    }

    Claim create(Player p, Location at, Material block, int radius) {
        Claim c = new Claim(next++, at, block, radius, p.getUniqueId(), p.getName());
        ProtectedCuboidRegion region = cube(c.regionId(), at, radius);
        region.setPriority(10);
        region.getOwners().addPlayer(p.getUniqueId());
        for (StateFlag flag : List.of(Flags.TNT, Flags.OTHER_EXPLOSION, Flags.CREEPER_EXPLOSION)) region.setFlag(flag, StateFlag.State.ALLOW); // bases are raided with explosives
        regions(at.getWorld()).addRegion(region);
        index(c);
        save();
        return c;
    }

    void delete(Claim c) {
        byId.remove(c.id);
        byChunk.getOrDefault(c.world, Map.of()).values().forEach(list -> list.remove(c));
        World world = c.world();
        if (world != null) regions(world).removeRegion(c.regionId());
        save();
    }

    void save() {
        YamlConfiguration data = new YamlConfiguration();
        data.set("next", next);
        byId.values().forEach(c -> c.save(data.createSection("claims." + c.id)));
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getSLF4JLogger().warn("Не сохранился {}", file, e);
        }
    }
}
