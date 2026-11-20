package fun.applecube.core.gui;

import fun.applecube.core.AppleCorePlugin;
import fun.applecube.core.pack.MenuStyle;
import java.util.HashMap;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

public abstract class Menu implements InventoryHolder {
    protected final AppleCorePlugin plugin;
    protected final Player viewer;
    private final Map<Integer, Menu.ClickHandler> handlers = new HashMap<>();
    private Inventory inventory;

    protected Menu(AppleCorePlugin plugin, Player viewer) {
        this.plugin = plugin;
        this.viewer = viewer;
    }

    protected abstract Component title();

    protected abstract int rows();

    protected abstract void render();

    protected void onOpen() {
    }

    protected void onClose(InventoryCloseEvent event) {
    }

    public void open() {
        this.inventory = Bukkit.createInventory(this, this.rows() * 9, MenuStyle.of(this.plugin).title(this.title()));
        this.refresh();
        this.viewer.openInventory(this.inventory);
        this.onOpen();
    }

    public void refresh() {
        this.handlers.clear();
        this.inventory.clear();
        this.render();
    }

    protected void set(int slot, ItemStack item) {
        this.set(slot, item, null);
    }

    protected void set(int slot, ItemStack item, Menu.ClickHandler handler) {
        if (slot >= 0 && slot < this.inventory.getSize()) {
            this.inventory.setItem(slot, item);
            if (handler != null) {
                this.handlers.put(slot, handler);
            } else {
                this.handlers.remove(slot);
            }
        }
    }

    void handleClick(InventoryClickEvent event) {
        Menu.ClickHandler handler = this.handlers.get(event.getRawSlot());
        if (handler != null) {
            handler.onClick(new Click(event));
        }
    }

    void handleClose(InventoryCloseEvent event) {
        this.onClose(event);
    }

    public Player viewer() {
        return this.viewer;
    }

    @NotNull
    public Inventory getInventory() {
        return this.inventory;
    }

    @FunctionalInterface
    public interface ClickHandler {
        void onClick(Click var1);
    }
}
