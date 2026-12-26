package one.lunarix.events;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import one.lunarix.core.Cue;
import one.lunarix.core.Gui;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** The chest of an event: everybody sees only disguised things and finds out what it was after taking it. */
final class Hoard {
    private final ConfigurationSection c;
    private final Gui gui;
    private final Map<Integer, ItemStack> hidden = new HashMap<>();
    private final Map<UUID, Integer> tookAt = new HashMap<>();
    private final Deque<Integer> free = new ArrayDeque<>();

    Hoard(LunarixEvents plugin, Component title) {
        c = plugin.getConfig().getConfigurationSection("chest");
        int size = c.getInt("size", 54);
        gui = new Gui(size, title);
        List<Integer> slots = new ArrayList<>(IntStream.range(0, size).boxed().toList());
        Collections.shuffle(slots);
        free.addAll(slots);
    }

    /** Lets the things appear a few every tick. */
    void fill(LunarixEvents plugin, List<ItemStack> items) {
        Deque<ItemStack> left = new ArrayDeque<>(items);
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            for (int i = 0; i < c.getInt("fill-per-tick", 2) && !left.isEmpty(); i++) hide(left.poll());
            if (left.isEmpty()) task.cancel();
        }, 0, 1);
    }

    private void hide(ItemStack item) {
        List<String> types = c.getStringList("mask.types"), names = c.getStringList("mask.names");
        ItemStack mask = ItemStack.of(Material.valueOf(types.get(ThreadLocalRandom.current().nextInt(types.size()))));
        String name = c.getString("mask.style", "") + names.get(ThreadLocalRandom.current().nextInt(names.size()));
        mask.editMeta(meta -> meta.itemName(Text.of(name)));
        put(mask, item);
    }

    /** Shows one thing and gives another. Returns the slot, or -1 if the chest is full. */
    int put(ItemStack shown, ItemStack real) {
        Integer slot = free.poll();
        if (slot == null) return -1;
        show(slot, shown, real);
        return slot;
    }

    /** real is null while it cannot be taken yet. */
    void show(int slot, ItemStack shown, ItemStack real) {
        if (real != null) hidden.put(slot, real);
        gui.set(slot, shown, e -> take((Player) e.getWhoClicked(), slot));
    }

    private void take(Player p, int slot) {
        ItemStack item = hidden.get(slot);
        int now = Bukkit.getCurrentTick();
        if (item == null || now - tookAt.getOrDefault(p.getUniqueId(), -1000) < c.getInt("take-delay-ticks")) {
            Cue.of(c.getString("sounds.locked")).play(p);
            return;
        }
        ItemStack rest = p.getInventory().addItem(item.clone()).values().stream().findFirst().orElse(null);
        if (rest != null) { // no room: what did not fit stays here
            hidden.put(slot, rest);
            Cue.of(c.getString("sounds.locked")).play(p);
            return;
        }
        tookAt.put(p.getUniqueId(), now);
        hidden.remove(slot);
        gui.set(slot, null, null);
        free.add(slot);
        Cue.of(c.getString("sounds.take")).play(p);
    }

    void open(Player p) {
        Cue.of(c.getString("sounds.open")).play(p);
        gui.open(p);
    }

    void close() {
        List.copyOf(gui.getInventory().getViewers()).forEach(HumanEntity::closeInventory);
    }
}
