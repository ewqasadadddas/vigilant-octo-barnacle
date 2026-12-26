package one.lunarix.events;

import java.util.Locale;
import one.lunarix.core.Cue;
import one.lunarix.core.Items;
import one.lunarix.core.Puff;
import one.lunarix.core.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A signal torch calls a barrel from the sky; things appear in it hot and may be taken when they have cooled down. */
final class Airdrop extends Event {
    private BlockData before;
    private BlockDisplay barrel;
    private Sign sign;

    Airdrop(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
    }

    @Override
    int seconds(Stage stage) {
        return switch (stage) { case PRESTART -> 0; case STARTED -> c.getInt("Time.Called-2-Stage"); case ACTIVATED -> c.getInt("Time.Open"); case DESTROY -> 1; };
    }

    @Override
    String barText() {
        return c.getString("Bossbar.stroke." + kind(), "");
    }

    private String kind() {
        return stage == Stage.STARTED ? "Called" : "Open";
    }

    @Override
    boolean appear() {
        centre.getChunk().addPluginChunkTicket(plugin);
        before = centre.getBlock().getBlockData();
        centre.getBlock().setType(Material.REDSTONE_TORCH, false);
        sign = new Sign(centre.toBlockLocation().add(c.getDouble("Hologram.offset.x"), c.getDouble("Hologram.offset.y"), c.getDouble("Hologram.offset.z")));
        cue("Sound.Called").play(centre);
        return true;
    }

    @Override
    void run() {
        if (left % 20 == 0) sign.write(c.getStringList("Hologram.lines." + kind()), args());
        if (stage == Stage.STARTED) {
            int fall = c.getInt("Time.BarrelFallTicks", 105);
            double high = c.getDouble("Time.BarrelHeight", 39);
            if (left > fall) { // red smoke up to the sky
                Puff.of("DUST 4 offset=0.15,0.4,0.15 color=FF2020 size=2 y=0.8").show(centre);
                if (age % 3 == 0) centre.getWorld().spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, centre.clone().add(0, 0.8, 0), 0, 0, 1, 0, 0.12);
                if (age % 40 == 0) cue("Sound.Called").play(centre);
                return;
            }
            Location where = centre.clone().add(0, high * left / fall, 0);
            if (barrel == null) barrel = centre.getWorld().spawn(where, BlockDisplay.class, d -> {
                d.setPersistent(false);
                d.setBlock(Material.BARREL.createBlockData("[facing=up]"));
                d.setTeleportDuration(1);
                d.setTransformation(new Transformation(new Vector3f(-0.5f, 0, -0.5f), new Quaternionf(), new Vector3f(1), new Quaternionf()));
            });
            barrel.teleport(where);
            Puff.of("CLOUD 2 offset=0.3,0.1,0.3 y=1.2").show(where);
            return;
        }
        int every = c.getInt("Time.ItemAdd", 10) * 20;
        Hoard hoard = hoards.get(centre.toBlockLocation());
        if (age % every != 0 || hoard == null || left <= c.getInt("Time.OstilTimer", 20) * 20) return;
        ItemStack hot = Items.parse(c.getString("Gui.NeOstil.Material", "blaze_powder")), real = plugin.loot().one(rarity);
        hot.editMeta(meta -> meta.itemName(Text.of(c.getString("Gui.NeOstil.Name", ""))));
        int slot = hoard.put(hot, null);
        cue("Sound.ItemAdd").play(centre);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!over() && slot >= 0) hoard.show(slot, real, real);
        }, c.getInt("Time.OstilTimer", 20) * 20L);
    }

    @Override
    void open() {
        if (barrel != null) barrel.remove();
        centre.getBlock().setBlockData(Material.BARREL.createBlockData("[facing=up]"), false);
        Puff.of("BLOCK 80 offset=0.8,0.3,0.8 speed=0.3 block=" + c.getString("Animation.Material", "PODZOL").toLowerCase(Locale.ROOT)).show(centre);
        Cue.of("ENTITY_GENERIC_EXPLODE 1 1.4").play(centre);
        hoards.put(centre.toBlockLocation(), new Hoard(plugin, Text.of(c.getString("Gui.Name", name()))));
    }

    @Override
    void clean(boolean now) {
        if (barrel != null) barrel.remove();
        if (sign != null) sign.remove();
        if (before != null) centre.getBlock().setBlockData(before);
        Puff.of("LARGE_SMOKE 30 offset=0.4,0.4,0.4 speed=0.05 y=0.5").show(centre);
        centre.getChunk().removePluginChunkTicket(plugin);
    }
}
