package one.lunarix.teleport;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** WorldGuard regions as the random teleport sees them. Loaded only if WorldGuard is installed. */
final class Claims {
    private Claims() {}

    private static RegionManager in(World world) {
        return WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
    }

    static boolean at(Location l) {
        RegionManager regions = in(l.getWorld());
        return regions != null && regions.getApplicableRegions(BlockVector3.at(l.getBlockX(), l.getBlockY(), l.getBlockZ())).size() > 0;
    }

    /** Centres of player bases (regions of LunarixRegions) the player does not belong to. */
    static List<Location> foreign(Player p, World world) {
        List<Location> bases = new ArrayList<>();
        RegionManager regions = in(world);
        if (regions == null) return bases;
        for (ProtectedRegion r : regions.getRegions().values()) {
            if (!r.getId().startsWith("lr_") || r.getOwners().contains(p.getUniqueId()) || r.getMembers().contains(p.getUniqueId())) continue;
            BlockVector3 centre = r.getMinimumPoint().add(r.getMaximumPoint()).divide(2);
            bases.add(new Location(world, centre.x(), centre.y(), centre.z()));
        }
        return bases;
    }
}
