package one.lunarix.events;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.structure.Structure;
import org.bukkit.structure.StructureManager;
import org.bukkit.util.BlockVector;

/**
 * A structure standing in the world. Before it is built, the land is written to undo/ in columns of 16x16; it goes back when the event is
 * over, when the server stops, or at the next start if the server crashed. Building takes several ticks so that nobody notices.
 */
final class Site {
    private static final int SKY = 20, ROOTS = 8, PER_TICK = 8000;
    private static final Random RANDOM = new Random();
    private final LunarixEvents plugin;
    private final File folder;
    private final World world;
    private final List<Location> columns = new ArrayList<>(); // lowest corners
    private final int height;
    private Blueprint plan;
    private Location corner;
    private boolean ready;

    /** Starts building. centre is the ground the event stands on. */
    Site(LunarixEvents plugin, Blueprint plan, Location centre) {
        this.plugin = plugin;
        this.plan = plan;
        world = centre.getWorld();
        corner = centre.toBlockLocation().add(plan.offset());
        corner.setYaw(0);
        corner.setPitch(0);
        int bottom = Math.max(world.getMinHeight(), corner.getBlockY() - ROOTS), top = Math.min(world.getMaxHeight(), corner.getBlockY() + plan.sizeY() + SKY);
        height = top - bottom;
        folder = new File(plugin.getDataFolder(), "undo/" + UUID.randomUUID());
        for (int x = 0; x < plan.sizeX(); x += 16) for (int z = 0; z < plan.sizeZ(); z += 16) columns.add(new Location(world, corner.getBlockX() + x, bottom, corner.getBlockZ() + z));
        YamlConfiguration index = new YamlConfiguration();
        index.set("world", world.getName());
        index.set("columns", columns.stream().map(c -> c.getBlockX() + " " + c.getBlockY() + " " + c.getBlockZ()).toList());
        try {
            index.save(new File(folder, "site.yml"));
        } catch (IOException e) {
            throw new IllegalStateException("Не сохранился " + folder, e);
        }
        plugin.getServer().getScheduler().runTaskTimer(plugin, new Builder(), 1, 1);
    }

    /** Left over from a crash. */
    private Site(LunarixEvents plugin, File folder, YamlConfiguration index) {
        this.plugin = plugin;
        this.folder = folder;
        world = Bukkit.getWorld(index.getString("world", ""));
        height = 0;
        for (String line : index.getStringList("columns")) {
            String[] at = line.split(" ");
            columns.add(new Location(world, Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2])));
        }
    }

    static void recover(LunarixEvents plugin) {
        File[] left = new File(plugin.getDataFolder(), "undo").listFiles(File::isDirectory);
        if (left == null) return;
        for (File folder : left) {
            Site site = new Site(plugin, folder, YamlConfiguration.loadConfiguration(new File(folder, "site.yml")));
            if (site.world != null) site.restoreNow();
        }
    }

    private final class Builder implements Consumer<BukkitTask> {
        private int saved, placed;

        @Override
        public void accept(BukkitTask task) {
            if (plan == null) { // given up meanwhile
                task.cancel();
                return;
            }
            if (saved < columns.size()) {
                save(saved++);
                return;
            }
            int layer = plan.sizeX() * plan.sizeZ(), all = layer * (plan.sizeY() + SKY);
            for (int end = Math.min(all, placed + PER_TICK); placed < end; placed++) {
                int x = placed % plan.sizeX(), z = placed / plan.sizeX() % plan.sizeZ(), y = placed / layer;
                Block block = world.getBlockAt(corner.getBlockX() + x, corner.getBlockY() + y, corner.getBlockZ() + z);
                if (plan.spares(x, y, z)) continue;
                if (y < plan.sizeY()) block.setBlockData(plan.at(x, y, z), false);
                else if (!block.isEmpty()) block.setType(Material.AIR, false);
                if (y == 0 && plan.at(x, 0, z).getMaterial().isSolid()) root(block);
            }
            if (placed < all) return;
            ready = true;
            task.cancel();
        }
    }

    /** Fills the gap between the structure and a slope under it. */
    private void root(Block foot) {
        for (int i = 1; i <= ROOTS; i++) {
            Block below = foot.getRelative(0, -i, 0);
            if (below.isSolid()) return;
            below.setType(Material.DIRT, false);
        }
    }

    private void save(int n) {
        Location at = columns.get(n);
        at.getChunk().addPluginChunkTicket(plugin);
        world.getChunkAt(at.getBlockX() + 15 >> 4, at.getBlockZ() + 15 >> 4).addPluginChunkTicket(plugin);
        StructureManager structures = plugin.getServer().getStructureManager();
        Structure land = structures.createStructure();
        land.fill(at, new BlockVector(16, height, 16), false);
        try {
            structures.saveStructure(new File(folder, n + ".nbt"), land);
        } catch (IOException e) {
            throw new IllegalStateException("Не сохранилась местность в " + folder, e);
        }
    }

    private void restore(int n) {
        File file = new File(folder, n + ".nbt");
        if (!file.exists()) return; // was not touched yet
        try {
            plugin.getServer().getStructureManager().loadStructure(file).place(columns.get(n), false, StructureRotation.NONE, Mirror.NONE, 0, 1, RANDOM);
        } catch (IOException e) {
            plugin.getSLF4JLogger().warn("Не читается местность {}", file, e);
        }
    }

    boolean ready() {
        return ready;
    }

    /** Middles of the blocks of this type in the structure. */
    List<Location> find(Material type) {
        return plan.find(type).stream().map(v -> corner.clone().add(v).add(0.5, 0.5, 0.5)).toList();
    }

    /** Gives the land back, one column a tick. */
    void restore(Runnable done) {
        plan = null;
        int[] n = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            if (n[0] < columns.size()) {
                restore(n[0]++);
                return;
            }
            task.cancel();
            forget();
            done.run();
        }, 1, 1);
    }

    void restoreNow() {
        plan = null;
        for (int n = 0; n < columns.size(); n++) restore(n);
        forget();
    }

    private void forget() {
        for (Location at : columns) {
            at.getChunk().removePluginChunkTicket(plugin);
            world.getChunkAt(at.getBlockX() + 15 >> 4, at.getBlockZ() + 15 >> 4).removePluginChunkTicket(plugin);
        }
        try (var files = Files.walk(folder.toPath())) {
            files.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
        } catch (IOException e) {
            plugin.getSLF4JLogger().warn("Не удалилась папка {}", folder, e);
        }
    }
}
