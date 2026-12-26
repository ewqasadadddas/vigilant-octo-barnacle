package one.lunarix.events;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;

/** An event with a structure of its own somewhere in the wilds. */
abstract class SiteEvent extends Event {
    Site site;
    private final Blueprint plan;
    private final CompletableFuture<Location> search;

    SiteEvent(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
        plan = plugin.blueprint(id);
        search = new Ground(plugin, c, Math.max(plan.sizeX(), plan.sizeZ())).find();
    }

    /** What the event needs to know about the structure once it stands. */
    abstract void settle();

    @Override
    boolean appear() {
        if (site == null) {
            if (!search.isDone()) return false;
            centre = search.join();
            if (centre == null) {
                plugin.getLogger().warning("Для ивента " + id + " не нашлось места, пробуйте уменьшить застройку или увеличить радиус");
                finish(false);
                return false;
            }
            centre.add(0.5, 0, 0.5);
            site = new Site(plugin, plan, centre);
            guard(Math.max(plan.sizeX(), plan.sizeZ()) / 2 + 8);
        }
        if (!site.ready()) return false;
        if (hoards.isEmpty()) site.find(Material.ENDER_CHEST).forEach(at -> hoards.put(at.toBlockLocation(), null));
        settle();
        return true;
    }

    /** Opens every chest of the structure. */
    final void unlockAll() {
        List.copyOf(hoards.keySet()).forEach(this::unlock);
    }

    @Override
    void clean(boolean now) {
        if (site == null) return;
        if (now) site.restoreNow();
        else {
            centre.getWorld().spawnParticle(Particle.CLOUD, centre.clone().add(0, 2, 0), 80, 6, 2, 6, 0.05);
            site.restore(() -> { });
        }
    }
}
