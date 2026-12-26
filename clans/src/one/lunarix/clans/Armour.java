package one.lunarix.clans;

import io.papermc.paper.event.entity.EntityEquipmentChangedEvent;
import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import one.lunarix.core.Puff;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;

/** Coloured armour: a player is shown leather in the chosen colour instead of what his clan mates really wear. */
final class Armour implements Listener {
    private static final Map<EquipmentSlot, Material> LEATHER = new EnumMap<>(Map.of(EquipmentSlot.HEAD, Material.LEATHER_HELMET, EquipmentSlot.CHEST, Material.LEATHER_CHESTPLATE,
        EquipmentSlot.LEGS, Material.LEATHER_LEGGINGS, EquipmentSlot.FEET, Material.LEATHER_BOOTS));
    private final LunarixClans plugin;

    Armour(LunarixClans plugin) {
        this.plugin = plugin;
    }

    /** RRGGBB the viewer picked for this mate or for everyone (mate is null). */
    String colour(Clan c, UUID viewer, UUID mate) {
        String common = c.member(viewer).getString("glow.colour", plugin.getConfig().getString("glow.default"));
        return mate == null ? common : c.member(viewer).getString("glow.of." + mate, common);
    }

    static ItemStack dye(ItemStack leather, String colour) {
        leather.editMeta(LeatherArmorMeta.class, meta -> {
            meta.setColor(Puff.colour(colour));
            meta.addItemFlags(ItemFlag.HIDE_DYE);
        });
        return leather;
    }

    private boolean painted(Player viewer, Player mate) {
        Clan c = plugin.of(viewer.getUniqueId());
        return c != null && viewer != mate && c == plugin.of(mate.getUniqueId()) && plugin.level(c).glow() && c.member(viewer.getUniqueId()).getBoolean("glow.enabled");
    }

    /** Sends what the viewer should see now, painted or real. */
    private void show(Player viewer, Player mate) {
        boolean painted = painted(viewer, mate);
        String colour = painted ? colour(plugin.of(viewer.getUniqueId()), viewer.getUniqueId(), mate.getUniqueId()) : null;
        Map<EquipmentSlot, ItemStack> look = new EnumMap<>(EquipmentSlot.class);
        LEATHER.forEach((slot, leather) -> {
            ItemStack real = mate.getInventory().getItem(slot);
            String part = leather.name().substring("LEATHER".length());
            look.put(slot, painted && real.getType().name().endsWith(part) ? dye(ItemStack.of(leather), colour) : real);
        });
        viewer.sendEquipmentChange(mate, look);
    }

    /** After the settings, the level or the members have changed. */
    void refresh(List<Player> players) {
        for (Player viewer : players) for (Player mate : players) if (viewer != mate && mate.getTrackedBy().contains(viewer)) show(viewer, mate);
    }

    private void later(Player viewer, Player mate) {
        if (painted(viewer, mate)) plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (viewer.isOnline() && mate.isOnline()) show(viewer, mate);
        });
    }

    @EventHandler
    public void onTrack(PlayerTrackEntityEvent e) {
        if (e.getEntity() instanceof Player mate) later(e.getPlayer(), mate);
    }

    @EventHandler
    public void onChange(EntityEquipmentChangedEvent e) {
        if (e.getEntity() instanceof Player mate && plugin.of(mate.getUniqueId()) != null) mate.getTrackedBy().forEach(viewer -> later(viewer, mate));
    }
}
