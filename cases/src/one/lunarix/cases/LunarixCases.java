package one.lunarix.cases;

import eu.decentsoftware.holograms.api.DHAPI;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import one.lunarix.core.Cue;
import one.lunarix.core.Gui;
import one.lunarix.core.Items;
import one.lunarix.core.LunarixCore;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/** Cases at spawn: a menu with the player's cases, keys as items, and an animated opening ({@link Show}). */
public final class LunarixCases extends JavaPlugin implements Listener {
    private final Map<String, Crate> crates = new LinkedHashMap<>();
    private final Map<String, ConfigurationSection> looks = new LinkedHashMap<>();
    private final Map<Location, Show> places = new LinkedHashMap<>(); // case block -> the opening that runs there, or null
    private final Set<String> placed = new LinkedHashSet<>();
    /** Set while a show adds a mob. */
    boolean spawning;
    private NamespacedKey keyTag;
    private Keys keys;

    @Override
    public void onEnable() {
        keyTag = new NamespacedKey(this, "key");
        keys = new Keys(this);
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) new Placeholders().register();
        getServer().getScheduler().runTask(this, () -> { // worlds of Multiverse are there now
            sweep();
            load();
        });
    }

    @Override
    public void onDisable() {
        stopAll();
    }

    private List<Show> running() {
        return places.values().stream().filter(Objects::nonNull).toList();
    }

    private void stopAll() {
        running().forEach(Show::end);
        for (int i = 0; i < places.size(); i++) DHAPI.removeHologram("cases_" + i);
        places.clear();
    }

    private void load() {
        stopAll();
        crates.clear();
        looks.clear();
        for (File f : files("cases")) {
            Crate c = Crate.of(YamlConfiguration.loadConfiguration(f));
            if (!c.prizes().isEmpty()) crates.put(c.id(), c);
        }
        for (File f : files("animations")) {
            YamlConfiguration look = YamlConfiguration.loadConfiguration(f);
            if (Shows.ALL.containsKey(look.getString("type")) && !getConfig().getStringList("disabled-animations").contains(look.getString("type"))) looks.put(look.getString("type"), look.getConfigurationSection("settings"));
        }
        for (String line : getConfig().getStringList("blocks")) {
            String[] v = line.split(" ");
            if (Bukkit.getWorld(v[0]) == null) continue;
            Location at = new Location(Bukkit.getWorld(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]), Integer.parseInt(v[3]));
            at.getBlock().setBlockData(Bukkit.createBlockData(getConfig().getString("block")), false);
            DHAPI.createHologram("cases_" + places.size(), at.clone().add(0.5, getConfig().getDouble("hologram.height"), 0.5), false, getConfig().getStringList("hologram.lines")).setDisplayRange(getConfig().getInt("hologram.range"));
            places.put(at, null);
        }
        getLogger().info("Кейсов: " + crates.size() + ", анимаций: " + looks.size() + ", мест: " + places.size());
    }

    private List<File> files(String folder) {
        File[] files = new File(getDataFolder(), folder).listFiles((d, n) -> n.endsWith(".yml"));
        return files == null ? List.of() : java.util.Arrays.stream(files).sorted().toList();
    }

    private void say(CommandSender to, String key, Object... args) {
        Text.send(to, getConfig().getString("messages." + key), args);
    }

    // ------------------------------------------------------------ blocks of running shows survive a crash only in placed.yml

    void journal(Collection<Block> blocks, boolean add) {
        for (Block b : blocks) {
            String line = b.getWorld().getName() + " " + b.getX() + " " + b.getY() + " " + b.getZ();
            if (add) placed.add(line);
            else placed.remove(line);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("placed", List.copyOf(placed));
        try {
            yaml.save(new File(getDataFolder(), "placed.yml"));
        } catch (IOException e) {
            getSLF4JLogger().warn("Не сохранился placed.yml", e);
        }
    }

    private void sweep() {
        for (String line : YamlConfiguration.loadConfiguration(new File(getDataFolder(), "placed.yml")).getStringList("placed")) {
            String[] v = line.split(" ");
            if (Bukkit.getWorld(v[0]) != null) Bukkit.getWorld(v[0]).getBlockAt(Integer.parseInt(v[1]), Integer.parseInt(v[2]), Integer.parseInt(v[3])).setType(Material.AIR, false);
        }
    }

    // ------------------------------------------------------------ menu and opening

    private void menu(Player p, Location block, int page) {
        ConfigurationSection s = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "gui/" + (LunarixCore.pack(p) ? "rp" : "plain") + ".yml"));
        List<Integer> slots = Items.slots(s.getString("crate-slots", ""));
        List<Keys.Key> mine = keys.of(p.getUniqueId()).stream().filter(k -> crates.containsKey(k.crate())).toList();
        int pages = Math.max(1, (mine.size() + slots.size() - 1) / slots.size()), at = Math.clamp(page, 0, pages - 1);
        Gui gui = new Gui(s.getInt("size"), Text.of(p, s.getString("title", "")));
        ConfigurationSection items = s.getConfigurationSection("items");
        if (items != null) for (String id : items.getKeys(false)) {
            ConfigurationSection i = items.getConfigurationSection(id);
            ItemStack look = Items.of(i, p);
            List<String> does = i.getStringList("on_left_click");
            for (int slot : Items.slots(i.getString("slots", i.getString("slot", "")))) gui.set(slot, look, does.isEmpty() ? null : e -> run(p, does));
        }
        if (at > 0) turn(gui, s, p, block, "prev", at - 1);
        if (at < pages - 1) turn(gui, s, p, block, "next", at + 1);
        ConfigurationSection template = s.getConfigurationSection("crate-template");
        for (int i = 0; i < slots.size() && at * slots.size() + i < mine.size(); i++) {
            Keys.Key key = mine.get(at * slots.size() + i);
            Crate crate = crates.get(key.crate());
            Object[] args = {"case_name", crate.name(), "case_icon", crate.icon(), "issue_date", Text.time(Duration.ofMillis(System.currentTimeMillis() - key.issued())) + " назад", "removal_date", Text.time(Duration.ofMillis(key.until() - System.currentTimeMillis()))};
            gui.set(slots.get(i), Items.of(template, p, args), e -> {
                if (!e.isRightClick()) open(p, block, key);
                else if (keys.take(p.getUniqueId(), key)) {
                    Items.give(p, keyItem(crate));
                    Cue.of("ITEM_ARMOR_EQUIP_CHAIN PLAYERS 1 1").play(p);
                    menu(p, block, at);
                }
            });
        }
        gui.open(p);
    }

    private void turn(Gui gui, ConfigurationSection s, Player p, Location block, String which, int page) {
        ConfigurationSection button = s.getConfigurationSection("pages." + which);
        gui.set(button.getInt("slot"), Items.of(button, p), e -> menu(p, block, page));
    }

    private void open(Player p, Location block, Keys.Key key) {
        if (places.get(block) != null) say(p, "busy");
        else if (p.getInventory().firstEmpty() < 0) say(p, "no-space");
        else if (keys.take(p.getUniqueId(), key)) play(p, block, crates.get(key.crate()), null);
        else return;
        p.closeInventory();
    }

    private void play(Player p, Location block, Crate crate, String look) {
        String type = look != null ? look : List.copyOf(looks.keySet()).get(ThreadLocalRandom.current().nextInt(looks.size()));
        ConfigurationSection bars = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "bossbar.yml")).getConfigurationSection("presets.default");
        List<Map<?, ?>> frames = bars == null ? List.of() : bars.getMapList("frames");
        BossBar bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
        int[] frame = {0};
        BukkitTask flicker = frames.isEmpty() ? null : getServer().getScheduler().runTaskTimer(this, () -> {
            Map<?, ?> f = frames.get(frame[0]++ % frames.size());
            bar.name(Text.of(String.valueOf(f.get("text"))));
            if (f.get("color") != null) bar.color(BossBar.Color.valueOf(String.valueOf(f.get("color"))));
        }, 0, Math.max(5, bars.getInt("time") / 2));
        if (flicker != null) p.showBossBar(bar);
        Show show = Shows.ALL.get(type).make(this, p, crate, looks.get(type), block, () -> {
            if (flicker != null) flicker.cancel();
            p.hideBossBar(bar);
            if (places.containsKey(block)) places.put(block, null);
        });
        places.put(block, show);
        show.start();
    }

    void reward(Player p, Crate.Prize prize) {
        run(p, prize.commands());
    }

    /** "[MESSAGE] text" for the player, "[CONSOLE] command" for the server. */
    private void run(Player p, List<String> lines) {
        for (String line : lines) {
            String[] parts = line.split("] ", 2);
            String rest = parts.length < 2 ? "" : parts[1].replace("%player_name%", p.getName());
            switch (parts[0].toUpperCase(Locale.ROOT)) {
                case "[MESSAGE" -> p.sendMessage(Text.of(p, rest));
                case "[CONSOLE" -> getServer().dispatchCommand(getServer().getConsoleSender(), rest);
                case "[SOUND" -> Cue.of(rest).play(p);
                default -> getLogger().warning("Непонятное действие: " + line);
            }
        }
    }

    private ItemStack keyItem(Crate crate) {
        ItemStack item = Items.of(crate.key(), null);
        item.editPersistentDataContainer(data -> data.set(keyTag, PersistentDataType.STRING, crate.id()));
        return item;
    }

    // ------------------------------------------------------------ events: LOWEST, because the spawn region forbids everything

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent e) {
        Block block = e.getClickedBlock();
        if (block == null || e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        boolean ours = running().stream().anyMatch(s -> s.hit(p, block));
        Location at = block.getLocation();
        if (ours || places.containsKey(at)) {
            e.setUseInteractedBlock(Event.Result.DENY);
            e.setUseItemInHand(Event.Result.DENY);
        }
        if (ours || !places.containsKey(at)) return;
        ItemStack held = p.getInventory().getItemInMainHand();
        String crate = held.isEmpty() ? null : held.getPersistentDataContainer().get(keyTag, PersistentDataType.STRING);
        if (crate != null && crates.containsKey(crate)) {
            held.subtract();
            keys.add(p.getUniqueId(), crate, 1, life(null));
            say(p, "given", "case", crates.get(crate).name());
        } else if (places.get(at) != null) say(p, "busy");
        else menu(p, at, 0);
    }

    private boolean hit(Player p, Entity e) {
        return running().stream().anyMatch(s -> s.hit(p, e));
    }

    private boolean owned(Entity e) {
        return running().stream().anyMatch(s -> s.owns(e));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttack(PrePlayerAttackEntityEvent e) {
        if (hit(e.getPlayer(), e.getAttacked())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEntityEvent e) {
        if (e.getHand() == EquipmentSlot.HAND && hit(e.getPlayer(), e.getRightClicked())) e.setCancelled(true);
    }

    /** WorldGuard forbids mobs at spawn; the ones of a show are allowed back. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawn(CreatureSpawnEvent e) {
        if (spawning) e.setCancelled(false);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        if (owned(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onBurn(EntityCombustEvent e) {
        if (owned(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onPrime(ExplosionPrimeEvent e) {
        if (owned(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!owned(e.getEntity())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (places.containsKey(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        running().stream().filter(s -> s.player == e.getPlayer()).forEach(Show::end);
        keys.unload(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------ commands

    private long life(String days) {
        return Duration.ofDays(days == null ? getConfig().getInt("days") : Integer.parseInt(days)).toMillis();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        Crate crate = args.length > (action.equals("play") ? 1 : 2) ? crates.get(args[action.equals("play") ? 1 : 2]) : null;
        int amount = args.length > 3 && args[3].matches("\\d{1,4}") ? Integer.parseInt(args[3]) : 1;
        switch (action) {
            case "give", "take" -> {
                OfflinePlayer target = args.length > 1 ? Bukkit.getOfflinePlayerIfCached(args[1]) : null;
                if (target == null || crate == null) {
                    say(sender, target == null ? "no-player" : "no-case", "cases", String.join(", ", crates.keySet()));
                    return true;
                }
                if (action.equals("give")) keys.add(target.getUniqueId(), crate.id(), amount, life(args.length > 4 ? args[4] : null));
                else amount = keys.take(target.getUniqueId(), crate.id(), amount);
                if (target.getPlayer() != null) say(target.getPlayer(), action.equals("give") ? "given" : "taken", "case", crate.name());
                else keys.unload(target.getUniqueId());
                say(sender, "changed", "player", target.getName(), "case", crate.name(), "amount", (action.equals("give") ? "+" : "-") + amount);
            }
            case "givekey" -> {
                Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
                if (target == null || crate == null) {
                    say(sender, target == null ? "no-player" : "no-case", "cases", String.join(", ", crates.keySet()));
                    return true;
                }
                for (int i = 0; i < amount; i++) Items.give(target, keyItem(crate));
                say(target, "given-as-item", "case", crate.name());
            }
            case "play" -> {
                Location free = sender instanceof Player ? places.entrySet().stream().filter(e -> e.getValue() == null).map(Map.Entry::getKey).findFirst().orElse(null) : null;
                if (free == null || crate == null || args.length > 2 && !looks.containsKey(args[2])) return false;
                play((Player) sender, free, crate, args.length > 2 ? args[2] : null);
            }
            case "reload" -> {
                long start = System.currentTimeMillis();
                reloadConfig();
                load();
                say(sender, "reloaded", "time", System.currentTimeMillis() - start);
            }
            default -> { return false; }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) return List.of("give", "givekey", "take", "play", "reload").stream().filter(a -> a.startsWith(args[0])).toList();
        if (args.length == 2) return args[0].equals("play") ? List.copyOf(crates.keySet()) : null;
        return args.length == 3 ? List.copyOf(args[0].equals("play") ? looks.keySet() : crates.keySet()) : List.of();
    }

    private final class Placeholders extends PlaceholderExpansion {
        @Override public String getIdentifier() { return "lunarixcases"; }
        @Override public String getAuthor() { return "LunarixWorld"; }
        @Override public String getVersion() { return getPluginMeta().getVersion(); }
        @Override public boolean persist() { return true; }

        @Override
        public String onRequest(OfflinePlayer who, String key) {
            if (!(who instanceof Player p)) return "0";
            List<Keys.Key> mine = keys.of(p.getUniqueId());
            long n = key.equals("keys") || key.equals("text") ? mine.size() : mine.stream().filter(k -> k.crate().equals(key)).count();
            return key.equals("text") ? n + " " + Text.plural(n, "кейс", "кейса", "кейсов") : String.valueOf(n);
        }
    }
}
