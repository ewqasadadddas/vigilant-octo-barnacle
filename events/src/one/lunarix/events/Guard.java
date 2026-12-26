package one.lunarix.events;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

/** WorldGuard around an event. Loaded only if it is installed. */
final class Guard {
    private static final String PREFIX = "lunarix_event_";

    private Guard() {}

    private static RegionManager in(World world) {
        return WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
    }

    private static ProtectedRegion box(String id, Location centre, int radius) {
        return new ProtectedCuboidRegion(id, true, BlockVector3.at(centre.getBlockX() - radius, centre.getWorld().getMinHeight(), centre.getBlockZ() - radius), BlockVector3.at(centre.getBlockX() + radius, centre.getWorld().getMaxHeight(), centre.getBlockZ() + radius));
    }

    /** True if nobody has claimed land within the radius. */
    static boolean free(Location centre, int radius) {
        RegionManager regions = in(centre.getWorld());
        return regions == null || regions.getApplicableRegions(box("free", centre, radius)).size() == 0;
    }

    static void protect(String id, Location centre, int radius, ConfigurationSection flags) {
        RegionManager regions = in(centre.getWorld());
        if (regions == null) return;
        ProtectedRegion region = box(PREFIX + id, centre, radius);
        region.setPriority(200);
        if (flags != null) for (String name : flags.getKeys(false)) {
            if (Flags.fuzzyMatchFlag(WorldGuard.getInstance().getFlagRegistry(), name) instanceof StateFlag flag) region.setFlag(flag, flags.getString(name, "").equalsIgnoreCase("allow") ? StateFlag.State.ALLOW : StateFlag.State.DENY);
        }
        regions.addRegion(region);
    }

    static void release(String id, World world) {
        RegionManager regions = in(world);
        if (regions != null) regions.removeRegion(PREFIX + id);
    }

    /** After a crash. */
    static void releaseAll(World world) {
        RegionManager regions = in(world);
        if (regions != null) List.copyOf(regions.getRegions().keySet()).stream().filter(id -> id.startsWith(PREFIX)).forEach(regions::removeRegion);
    }
}
