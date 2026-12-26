package one.lunarix.clans;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;
import one.lunarix.core.Items;
import one.lunarix.core.LunarixCore;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * The shared chest of a clan. Players with and without the resource pack need different titles, so there are two boxes with the same
 * things: before a click is handled, whatever was changed last in the other box is written down and copied here.
 */
final class Storage implements Listener {
    private final class Box implements InventoryHolder {
        final Clan clan;
        final ConfigurationSection look;
        final Inventory inventory;

        Box(Clan clan, ConfigurationSection look) {
            this.clan = clan;
            this.look = look;
            inventory = Bukkit.createInventory(this, 54, Menus.title(look, "storage"));
            ItemStack filler = Items.of(look.getConfigurationSection("common.filler"), null);
            for (int i = 0; i < 54; i++) if (!cells.contains(i)) inventory.setItem(i, filler);
            ConfigurationSection back = look.getConfigurationSection("common.back");
            inventory.setItem(back.getInt("slot"), Items.of(back, null));
            fill();
        }

        void fill() {
            for (int i = 0; i < cells.size(); i++) {
                ItemStack item = clan.data.getItemStack("storage." + i);
                if (item == null && !open(clan, i)) item = Items.of(look.getConfigurationSection(rent.contains(cells.get(i)) ? "storage.rent" : "storage.locked"), null,
                    "price", plugin.getConfig().getInt("rent.price"), "hours", plugin.getConfig().getInt("rent.hours"));
                inventory.setItem(cells.get(i), item);
            }
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final LunarixClans plugin;
    private final List<Integer> cells, rent;
    private final Map<Clan, Map<Boolean, Box>> boxes = new HashMap<>();
    private final Map<Clan, Box> touched = new HashMap<>();

    Storage(LunarixClans plugin) {
        this.plugin = plugin;
        cells = Items.slots(plugin.getConfig().getString("slots.storage", ""));
        rent = Items.slots(plugin.getConfig().getString("slots.rent", ""));
    }

    void open(Player p, Clan c) {
        settle(c);
        boolean pack = LunarixCore.pack(p);
        p.openInventory(boxes.computeIfAbsent(c, k -> new HashMap<>()).computeIfAbsent(pack, k -> new Box(c, plugin.look(p))).inventory);
    }

    private boolean open(Clan c, int cell) {
        return cell < plugin.level(c).cells() || c.data.getLong("rent." + cell) > System.currentTimeMillis();
    }

    /** Writes down what was changed last and shows it in the other box. */
    private void settle(Clan c) {
        Box last = touched.remove(c);
        if (last == null) return;
        for (int i = 0; i < cells.size(); i++) {
            ItemStack item = last.inventory.getItem(cells.get(i));
            if (open(c, i) || c.data.contains("storage." + i)) c.set("storage." + i, item == null || item.isEmpty() ? null : item.clone());
        }
        refresh(c);
    }

    /** After a new level or rent, too. */
    void refresh(Clan c) {
        boxes.getOrDefault(c, Map.of()).values().forEach(Box::fill);
    }

    /** Closes the chest for everyone and writes it down. */
    void close(Clan c) {
        settle(c);
        for (Box box : List.copyOf(boxes.getOrDefault(c, Map.of()).values())) List.copyOf(box.inventory.getViewers()).forEach(HumanEntity::closeInventory);
        boxes.remove(c);
    }

    /** Takes everything out: the clan is no more. */
    List<ItemStack> empty(Clan c) {
        close(c);
        List<ItemStack> items = IntStream.range(0, cells.size()).mapToObj(i -> c.data.getItemStack("storage." + i)).filter(Objects::nonNull).toList();
        c.set("storage", null);
        return items;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Box box) || !(e.getWhoClicked() instanceof Player p)) return;
        settle(box.clan);
        boolean top = e.getClickedInventory() == box.inventory;
        int cell = top ? cells.indexOf(e.getSlot()) : -1;
        ItemStack in = !top ? e.isShiftClick() ? e.getCurrentItem() : null : e.getClick() == ClickType.NUMBER_KEY ? p.getInventory().getItem(e.getHotbarButton())
            : e.getClick() == ClickType.SWAP_OFFHAND ? p.getInventory().getItemInOffHand() : e.getCursor();
        boolean puts = in != null && !in.isEmpty(), open = cell >= 0 && open(box.clan, cell), takes = cell >= 0 && box.clan.data.contains("storage." + cell);
        if (top && !open && !(takes && !puts)) { // an icon, or something that may only be taken after the rent is over
            e.setCancelled(true);
            if (e.getSlot() == box.look.getInt("common.back.slot")) plugin.menus.main(p, box.clan);
            else if (cell >= 0 && !takes && rent.contains(e.getSlot())) plugin.rent(p, box.clan, cell);
            return;
        }
        if (puts && banned(in)) {
            e.setCancelled(true);
            plugin.say(p, "storage.banned");
            return;
        }
        touch(box);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Box box)) return;
        settle(box.clan);
        if (e.getRawSlots().stream().anyMatch(s -> s < 54) && banned(e.getOldCursor())) e.setCancelled(true);
        else touch(box);
    }

    private boolean banned(ItemStack item) {
        return plugin.getConfig().getStringList("banned-in-storage").stream().anyMatch(item.getType().name()::contains);
    }

    private void touch(Box box) {
        touched.put(box.clan, box);
        plugin.getServer().getScheduler().runTask(plugin, () -> settle(box.clan));
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Box box)) return;
        settle(box.clan);
        plugin.save(box.clan);
        if (box.inventory.getViewers().size() <= 1 && boxes.containsKey(box.clan)) boxes.get(box.clan).values().remove(box);
    }
}
