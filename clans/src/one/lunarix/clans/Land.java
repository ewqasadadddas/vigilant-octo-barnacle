package one.lunarix.clans;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import org.bukkit.entity.Player;

/** Asks WorldGuard. Loaded only if it is installed. */
final class Land {
    private Land() {}

    /** True in the wilds and in regions the player belongs to. */
    static boolean own(Player p) {
        return WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery().testBuild(BukkitAdapter.adapt(p.getLocation()), WorldGuardPlugin.inst().wrapPlayer(p));
    }
}
