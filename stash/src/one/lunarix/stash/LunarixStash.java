package one.lunarix.stash;

import eu.decentsoftware.holograms.api.DHAPI;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import one.lunarix.core.Cue;
import one.lunarix.core.Items;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Stashes at spawn: blocks that give a random item for a key. Keys are bought for silver from the healer's menu. */
public final class LunarixStash extends JavaPlugin implements Listener {
    private final Map<String, Stash> stashes = new LinkedHashMap<>();
    private final Map<UUID, Long> talkedUntil = new HashMap<>();
    private NamespacedKey silverTag;
    private Loot loot;

    @Override
    public void onEnable() {
        silverTag = new NamespacedKey(this, "silver");
        saveDefaultConfig();
        load();
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        stashes.values().forEach(Stash::close);
    }

    private void load() {
        stashes.values().forEach(Stash::close);
        stashes.clear();
        loot = new Loot(this, new File(getDataFolder(), "loot.yml"));
        ConfigurationSection all = getConfig().getConfigurationSection("stashes");
        for (String id : all.getKeys(false)) stashes.put(id, new Stash(this, id, all.getConfigurationSection(id), loot.of(id)));
        getServer().getScheduler().runTask(this, () -> stashes.values().forEach(Stash::hologram));
    }

    void say(CommandSender to, String key, Object... args) {
        Text.send(to, getConfig().getString("messages." + key), args);
    }

    // The spawn region forbids interaction, so this must run before WorldGuard and does not care about its answer.
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent e) {
        Block block = e.getClickedBlock();
        Stash stash = block == null || e.getHand() != EquipmentSlot.HAND ? null : stashes.values().stream().filter(s -> s.isAt(block)).findFirst().orElse(null);
        if (stash == null) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        Player p = e.getPlayer();
        Material held = p.getInventory().getItemInMainHand().getType();
        boolean key = getConfig().getConfigurationSection("keys").getKeys(false).stream().anyMatch(k -> held == Material.matchMaterial(getConfig().getString("keys." + k + ".material")));
        if (e.getAction() == Action.LEFT_CLICK_BLOCK || !key) describe(p, stash);
        else if (held != stash.key) refuse(p, "lockpickMismatch");
        else if (stash.busy()) refuse(p, "otherOpening");
        else if (stash.empty()) refuse(p, "stash_empty");
        else {
            p.getInventory().getItemInMainHand().subtract();
            say(p, "openingStash");
            stash.open(p);
        }
    }

    private void describe(Player p, Stash stash) {
        long now = System.currentTimeMillis();
        if (talkedUntil.getOrDefault(p.getUniqueId(), 0L) > now) return;
        talkedUntil.put(p.getUniqueId(), now + 3000);
        List<String> lines = loot.description(stash.id);
        if (lines.isEmpty()) say(p, "clickToUnlock");
        else lines.forEach(l -> Text.send(p, l));
    }

    private void refuse(Player p, String key) {
        say(p, key);
        Cue.of(getConfig().getString("sounds.error")).play(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        talkedUntil.remove(e.getPlayer().getUniqueId());
        stashes.values().forEach(s -> s.left(e.getPlayer()));
    }

    // ------------------------------------------------------------ silver and keys

    /** Other plugins give silver, too. */
    public static ItemStack silver(int amount) {
        LunarixStash plugin = getPlugin(LunarixStash.class);
        ItemStack item = Items.of(plugin.getConfig().getConfigurationSection("silver"), null);
        item.editPersistentDataContainer(data -> data.set(plugin.silverTag, PersistentDataType.BOOLEAN, true));
        item.setAmount(amount);
        return item;
    }

    private boolean isSilver(ItemStack item) {
        return item != null && item.getPersistentDataContainer().has(silverTag);
    }

    private int silver(Player p) {
        int sum = 0;
        for (ItemStack item : p.getInventory().getContents()) if (isSilver(item)) sum += item.getAmount();
        return sum;
    }

    private void takeSilver(Player p, int amount) {
        for (ItemStack item : p.getInventory().getContents()) {
            if (!isSilver(item) || amount == 0) continue;
            int part = Math.min(amount, item.getAmount());
            item.subtract(part);
            amount -= part;
        }
    }

    /** Adds the amount in stacks. */
    private static void give(Player p, ItemStack one, int amount) {
        for (int left = amount, max = one.getMaxStackSize(); left > 0; left -= max) Items.give(p, one.asQuantity(Math.min(left, max)));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (action.equals("gui") && sender instanceof Player p) {
            getServer().dispatchCommand(getServer().getConsoleSender(), "bmenu open stash:znahar " + p.getName());
            return true;
        }
        if (!sender.hasPermission("lunarix.admin")) {
            if (sender instanceof Player p) p.performCommand("warp stash");
            return true;
        }
        Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
        switch (action) {
            case "givekey", "buy" -> {
                ConfigurationSection key = args.length < 3 ? null : getConfig().getConfigurationSection("keys." + args[2]);
                if (target == null || key == null) return false;
                ItemStack one = ItemStack.of(Material.matchMaterial(key.getString("material")));
                if (action.equals("givekey")) {
                    give(target, one, args.length > 3 ? Integer.parseInt(args[3]) : 1);
                    return true;
                }
                int price = key.getInt("price");
                if (silver(target) < price) {
                    refuse(target, "notEnoughSilver");
                    return true;
                }
                takeSilver(target, price);
                give(target, one, 1);
                say(target, "thanksForSilver");
                Cue.of(getConfig().getString("sounds.success")).play(target);
            }
            case "givesilver", "takesilver" -> {
                if (target == null || args.length < 3 || !args[2].matches("\\d{1,6}(\\.0)?")) return false;
                int amount = (int) Double.parseDouble(args[2]);
                if (action.equals("givesilver")) give(target, silver(1), amount);
                else takeSilver(target, amount);
            }
            case "edit" -> {
                Stash stash = args.length < 2 ? null : stashes.get(args[1]);
                if (stash == null || !(sender instanceof Player p)) return false;
                p.openInventory(new Editor(stash).inventory);
            }
            case "reload" -> {
                reloadConfig();
                load();
                say(sender, "reloaded");
            }
            default -> { return false; }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("lunarix.admin")) return List.of();
        if (args.length == 1) return List.of("givekey", "givesilver", "takesilver", "gui", "edit", "reload").stream().filter(a -> a.startsWith(args[0])).toList();
        if (args.length == 2) return args[0].equals("edit") ? List.copyOf(stashes.keySet()) : null;
        return args.length == 3 && args[0].equals("givekey") ? List.copyOf(getConfig().getConfigurationSection("keys").getKeys(false)) : List.of();
    }

    /** /stash edit: the loot as a chest that is saved when closed. */
    private final class Editor implements InventoryHolder {
        final Stash stash;
        final Inventory inventory;

        Editor(Stash stash) {
            this.stash = stash;
            inventory = Bukkit.createInventory(this, 54, Text.of("<#5D48B8>Содержимое: <#9A83EE>" + stash.id));
            stash.loot().stream().limit(54).forEach(inventory::addItem);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Editor editor)) return;
        loot.set(editor.stash.id, java.util.Arrays.stream(editor.inventory.getContents()).filter(i -> i != null && !i.isEmpty()).toList());
        load();
        say(e.getPlayer(), "saved", "stash", editor.stash.id);
    }

    static void removeHologram(String name) {
        DHAPI.removeHologram(name);
    }

    static Location parse(String at) {
        String[] v = at.split(" ");
        return new Location(Bukkit.getWorld(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]), Integer.parseInt(v[3]));
    }

    void save(YamlConfiguration yaml, File file) {
        try {
            yaml.save(file);
        } catch (IOException e) {
            getSLF4JLogger().warn("Не сохранился {}", file, e);
        }
    }
}
