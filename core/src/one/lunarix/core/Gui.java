package one.lunarix.core;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** A chest menu: what lies in the slots and what a click on them does. Nothing can be taken out or put in; a click sees what the player holds. */
public final class Gui implements InventoryHolder {
    private final Inventory inventory;
    private final Map<Integer, Consumer<InventoryClickEvent>> clicks = new HashMap<>();
    private boolean hands;

    public Gui(int size, Component title) {
        inventory = Bukkit.createInventory(this, size, title);
    }

    public void set(int slot, ItemStack item, Consumer<InventoryClickEvent> click) {
        inventory.setItem(slot, item);
        if (click == null) clicks.remove(slot);
        else clicks.put(slot, click);
    }

    /** Lets the player take things of his own into the hand, to click with them on a slot. */
    public void hands() {
        hands = true;
    }

    public void clear() {
        inventory.clear();
        clicks.clear();
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    static final class Clicks implements Listener {
        @EventHandler
        public void onClick(InventoryClickEvent e) {
            if (!(e.getInventory().getHolder(false) instanceof Gui gui)) return;
            boolean top = e.getClickedInventory() == gui.inventory;
            if (gui.hands && !top && !e.isShiftClick() && e.getClick() != ClickType.DOUBLE_CLICK) return;
            e.setCancelled(true);
            Consumer<InventoryClickEvent> click = top ? gui.clicks.get(e.getSlot()) : null;
            if (click != null) click.accept(e);
        }

        @EventHandler
        public void onDrag(InventoryDragEvent e) {
            if (e.getInventory().getHolder(false) instanceof Gui) e.setCancelled(true);
        }
    }
}
