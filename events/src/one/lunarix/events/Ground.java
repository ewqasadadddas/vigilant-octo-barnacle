package one.lunarix.events;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

/** Looks for an even, dry and unclaimed place in the wilds. */
final class Ground {
    private static final int ATTEMPTS = 80, FROM_SPAWN = 300;
    private final LunarixEvents plugin;
    private final World world;
    private final ConfigurationSection place, limits;
    private final int radius, half;

    /** width is the longer side of what will stand there. */
    Ground(LunarixEvents plugin, ConfigurationSection event, int width) {
        this.plugin = plugin;
        place = event.getConfigurationSection("Generation");
        limits = event.getConfigurationSection("Generator");
        world = Bukkit.getWorld(place.getString("Random.World", "world"));
        radius = place.getInt("Random.Radius", 2500);
        half = (width + 1) / 2;
    }

    /** Null if nothing was found. The answer comes on the main thread. */
    CompletableFuture<Location> find() {
        return find(0);
    }

    private CompletableFuture<Location> find(int attempt) {
        if (attempt == ATTEMPTS || world == null) return CompletableFuture.completedFuture(null);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int x = random.nextInt(-radius, radius), z = random.nextInt(-radius, radius);
        if (Math.max(Math.abs(x), Math.abs(z)) < Math.min(FROM_SPAWN, radius / 2)) return find(attempt + 1);
        CompletableFuture<Void> chunks = new CompletableFuture<>();
        world.getChunksAtAsync(x - half >> 4, z - half >> 4, x + half >> 4, z + half >> 4, false, () -> chunks.complete(null));
        return chunks.thenCompose(loaded -> {
            Location spot = check(x, z, 3 + attempt / 8);
            return spot != null ? CompletableFuture.completedFuture(spot) : find(attempt + 1);
        });
    }

    private Location check(int x, int z, int slope) {
        int top = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        String biome = world.getBiome(x, top, z).getKey().getKey().toUpperCase(Locale.ROOT);
        List<String> allowed = place.getStringList("allowed-biomes"), banned = limits == null ? List.of() : limits.getStringList("banned-biomes");
        if (!allowed.isEmpty() && allowed.stream().noneMatch(biome::contains) || banned.stream().anyMatch(biome::contains)) return null;
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, sum = 0, n = 0;
        for (int dx = -half; dx <= half; dx += 4) for (int dz = -half; dz <= half; dz += 4) {
            int y = world.getHighestBlockYAt(x + dx, z + dz, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            if (world.getBlockAt(x + dx, y, z + dz).isLiquid()) return null;
            low = Math.min(low, y);
            high = Math.max(high, y);
            sum += y;
            n++;
        }
        int y = Math.round((float) sum / n);
        Location spot = new Location(world, x, y + 1, z);
        if (high - low > slope || y < place.getInt("Random.MinY", 30) || y > place.getInt("Random.MaxY", 120) || !world.getWorldBorder().isInside(spot)) return null;
        return plugin.guarded() && !Guard.free(spot, half + 8) ? null : spot;
    }
}
