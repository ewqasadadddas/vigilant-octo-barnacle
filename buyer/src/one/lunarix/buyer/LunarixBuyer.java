package one.lunarix.buyer;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.milkbowl.vault.economy.Economy;
import one.lunarix.core.Cue;
import one.lunarix.core.LunarixCore;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Tag;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The buyer: players sell farmed items, sales raise the level of a category and with it the price. A few "hot" items cost more for a
 * while. The menus are BMenu files (buyer:…); they call /buyer act … and show the %lunarixbuyer_…% placeholders.
 */
public final class LunarixBuyer extends JavaPlugin implements Listener {
    /** price is for one item, amounts are what a click may sell (0 = everything). */
    private record Good(String id, String category, String name, double price, int points, List<Integer> amounts, Predicate<ItemStack> match) {}

    private record Hot(Good good, double usual, int limit) {}

    private final Map<String, Good> goods = new LinkedHashMap<>();
    private final List<Hot> hotPool = new ArrayList<>();
    private List<Hot> hot = List.of();
    private long hotUntil;
    private final Map<UUID, YamlConfiguration> players = new HashMap<>();
    private final Map<String, YamlConfiguration> clans = new HashMap<>();
    private YamlConfiguration prices;
    private Economy economy;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        load();
        var service = getServer().getServicesManager().getRegistration(Economy.class);
        economy = service == null ? null : service.getProvider();
        getServer().getPluginManager().registerEvents(this, this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) new Placeholders().register();
        getServer().getScheduler().runTaskTimer(this, this::autoSell, 100, 100);
        getServer().getScheduler().runTaskTimer(this, () -> {
            if (System.currentTimeMillis() > hotUntil) rotate(true);
        }, 1200, 1200);
        rotate(false);
    }

    @Override
    public void onDisable() {
        players.forEach((id, data) -> save(data, "players/" + id));
        clans.forEach((id, data) -> save(data, "clans/" + id));
    }

    private void load() {
        prices = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "prices.yml"));
        goods.clear();
        hotPool.clear();
        ConfigurationSection categories = prices.getConfigurationSection("categories");
        if (categories == null) return;
        for (String category : categories.getKeys(false)) {
            ConfigurationSection items = categories.getConfigurationSection(category + ".items");
            if (category.equals("hot-items")) items = categories.getConfigurationSection(category);
            for (String id : items.getKeys(false)) {
                ConfigurationSection s = items.getConfigurationSection(id);
                List<Integer> amounts = Arrays.stream(s.getString("sell-types", "ALL").split("\\s*,\\s*")).map(a -> a.equals("ALL") ? 0 : Integer.parseInt(a.substring(1))).toList();
                boolean isHot = category.equals("hot-items");
                Good good = new Good(id, category, s.getString("name", id), s.getDouble(isHot ? "hot-price" : "price"), s.getInt("points"), amounts, match(Material.valueOf(id)));
                if (isHot) hotPool.add(new Hot(good, s.getDouble("price"), s.getInt("hot-limit")));
                else goods.put(id, good);
            }
        }
    }

    /** Any log is "wood" and any disc is a disc; renamed or enchanted things are never bought. */
    private static Predicate<ItemStack> match(Material type) {
        Predicate<Material> kind = Tag.LOGS.isTagged(type) ? Tag.LOGS::isTagged : type.name().startsWith("MUSIC_DISC") ? m -> m.name().startsWith("MUSIC_DISC") : m -> m == type;
        return item -> item != null && kind.test(item.getType()) && !item.hasItemMeta();
    }

    private void rotate(boolean tell) {
        List<Hot> pool = new ArrayList<>(hotPool);
        Collections.shuffle(pool);
        hot = List.copyOf(pool.subList(0, Math.min(getConfig().getInt("hot.count"), pool.size())));
        hotUntil = System.currentTimeMillis() + Duration.ofMinutes(getConfig().getLong("hot.minutes")).toMillis();
        if (tell) for (String line : getConfig().getStringList("messages.hot-update")) Bukkit.broadcast(Text.of(line));
    }

    // ------------------------------------------------------------ data

    private YamlConfiguration data(UUID player) {
        return players.computeIfAbsent(player, id -> YamlConfiguration.loadConfiguration(new File(getDataFolder(), "players/" + id + ".yml")));
    }

    /** Whose level counts: the player's own or, in clan mode, the clan's. */
    private YamlConfiguration progress(Player p) {
        String clan = data(p.getUniqueId()).getBoolean("clan-mode") ? LunarixCore.clan(p.getUniqueId()) : null;
        return clan == null ? data(p.getUniqueId()) : clans.computeIfAbsent(clan, id -> YamlConfiguration.loadConfiguration(new File(getDataFolder(), "clans/" + id + ".yml")));
    }

    private void save(YamlConfiguration data, String name) {
        try {
            data.save(new File(getDataFolder(), name + ".yml"));
        } catch (java.io.IOException e) {
            getSLF4JLogger().warn("Не сохранился {}", name, e);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        YamlConfiguration data = players.remove(e.getPlayer().getUniqueId());
        if (data != null) save(data, "players/" + e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------ levels

    private ConfigurationSection level(String category, int level) {
        ConfigurationSection levels = prices.getConfigurationSection("levels." + category);
        return (levels == null ? prices.getConfigurationSection("levels.default") : levels).getConfigurationSection(String.valueOf(level));
    }

    private boolean upgradable(String category) {
        return prices.getBoolean("categories." + category + ".upgrade");
    }

    private int levelOf(Player p, String category) {
        return progress(p).getInt("level." + category, 1);
    }

    private double boost(Player p, String category) {
        return upgradable(category) ? level(category, levelOf(p, category)).getDouble("boost") : 1;
    }

    /** Stacks of one item that count for the current level. */
    private double stacks(Player p, Good g) {
        return Math.min(progress(p).getDouble("sold." + g.id) * g.points / 64, level(g.category, levelOf(p, g.category)).getInt("max-stacks-for-material"));
    }

    private double stacks(Player p, String category) {
        return goods.values().stream().filter(g -> g.category.equals(category)).mapToDouble(g -> stacks(p, g)).sum();
    }

    private void count(Player p, Good g, int amount) {
        if (!upgradable(g.category) || g.points == 0) return;
        YamlConfiguration data = progress(p);
        data.set("sold." + g.id, data.getDouble("sold." + g.id) + amount);
        int now = levelOf(p, g.category);
        if (level(g.category, now + 1) == null || stacks(p, g.category) < level(g.category, now).getDouble("stacks")) return;
        data.set("level." + g.category, now + 1);
        goods.values().stream().filter(o -> o.category.equals(g.category)).forEach(o -> data.set("sold." + o.id, null));
        say(p, "level-up", "category", getConfig().getString("categories." + g.category, g.category), "level", now + 1, "boost", boost(p, g.category));
        Cue.of(getConfig().getString("sounds.level-up")).play(p);
    }

    // ------------------------------------------------------------ selling

    private void say(CommandSender to, String key, Object... args) {
        Text.send(to, getConfig().getString("messages." + key), args);
    }

    private int chosen(Player p, Good g) {
        return g.amounts.get(Math.floorMod(data(p.getUniqueId()).getInt("amount." + g.id), g.amounts.size()));
    }

    private static int have(Player p, Good g) {
        return Arrays.stream(p.getInventory().getStorageContents()).filter(g.match).mapToInt(ItemStack::getAmount).sum();
    }

    private static void take(Player p, Good g, int amount) {
        for (ItemStack item : p.getInventory().getStorageContents()) {
            if (amount == 0) return;
            if (!g.match.test(item)) continue;
            int part = Math.min(amount, item.getAmount());
            item.subtract(part);
            amount -= part;
        }
    }

    /** Sells the chosen amount, or as much as limit allows. */
    private void sell(Player p, Good g, int limit, double boost, String message) {
        int want = chosen(p, g), have = have(p, g), amount = Math.min(want == 0 ? have : want, limit);
        if (limit <= 0) say(p, "hot-limit");
        else if (amount == 0 || have < amount) say(p, "no-items");
        else if (economy == null) say(p, "no-economy");
        else {
            take(p, g, amount);
            double sum = g.price * amount * boost;
            economy.depositPlayer(p, sum);
            say(p, message, "name", g.name, "items", amount, "price", Text.money(sum));
            Cue.of(getConfig().getString("sounds.sell")).play(p);
            if (g.category.equals("hot-items")) data(p.getUniqueId()).set("hot." + hotUntil + "." + g.id, sold(p, g) + amount);
            else count(p, g, amount);
            return;
        }
        Cue.of(getConfig().getString("sounds.error")).play(p);
    }

    private int sold(Player p, Good g) {
        return data(p.getUniqueId()).getInt("hot." + hotUntil + "." + g.id);
    }

    private void autoSell() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (String id : data(p.getUniqueId()).getStringList("auto")) {
                Good g = goods.get(id);
                int portion = g == null ? 0 : Math.max(1, g.amounts.getFirst()), amount = g == null ? 0 : have(p, g) / portion * portion;
                if (amount == 0 || economy == null) continue;
                take(p, g, amount);
                double sum = g.price * amount * boost(p, g.category);
                economy.depositPlayer(p, sum);
                p.sendActionBar(Text.of(p, getConfig().getString("messages.auto-sold", ""), "name", g.name, "items", amount, "price", Text.money(sum)));
                count(p, g, amount);
            }
        }
    }

    // ------------------------------------------------------------ commands

    private void open(Player p, String menu) {
        getServer().dispatchCommand(getServer().getConsoleSender(), "bmenu open buyer:" + menu + " " + p.getName());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equals("reload") && sender.hasPermission("lunarix.admin")) {
            reloadConfig();
            load();
            rotate(false);
            say(sender, "reloaded");
            return true;
        }
        if (!(sender instanceof Player p)) return false;
        if (args.length < 2 || !args[0].equals("act")) {
            open(p, "main");
            return true;
        }
        String what = args.length > 2 ? args[2] : "";
        Good g = goods.get(what.toUpperCase(Locale.ROOT));
        YamlConfiguration data = data(p.getUniqueId());
        Hot h = args[1].startsWith("hot") && what.matches("\\d") && Integer.parseInt(what) < hot.size() ? hot.get(Integer.parseInt(what)) : null;
        switch (args[1]) {
            case "back" -> open(p, "main");
            case "open" -> open(p, what);
            case "sell" -> { if (g != null) sell(p, g, Integer.MAX_VALUE, boost(p, g.category), "sold"); }
            case "amount" -> { if (g != null) next(p, g); }
            case "hotsell" -> { if (h != null) sell(p, h.good, h.limit - sold(p, h.good), 1, "sold"); }
            case "hotamount" -> { if (h != null) next(p, h.good); }
            case "auto" -> {
                if (g == null) return true;
                List<String> auto = data.getStringList("auto");
                boolean on = !auto.remove(g.id) && auto.add(g.id);
                data.set("auto", auto);
                say(p, on ? "auto-on" : "auto-off", "name", g.name);
            }
            case "mode" -> {
                boolean clan = !data.getBoolean("clan-mode");
                if (clan && LunarixCore.clan(p.getUniqueId()) == null) {
                    say(p, "no-clan");
                    return true;
                }
                data.set("clan-mode", clan);
                say(p, clan ? "mode-clan" : "mode-solo");
            }
            default -> { }
        }
        return true;
    }

    private void next(Player p, Good g) {
        YamlConfiguration data = data(p.getUniqueId());
        data.set("amount." + g.id, (data.getInt("amount." + g.id) + 1) % g.amounts.size());
        Cue.of(getConfig().getString("sounds.click")).play(p);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return args.length == 1 && sender.hasPermission("lunarix.admin") ? List.of("reload") : List.of();
    }

    // ------------------------------------------------------------ what the menus show

    private static String label(int amount) {
        return amount == 0 ? "ВСЁ" : amount + " шт";
    }

    private String option(Player p, Good g, int i) {
        if (i >= g.amounts.size()) return "";
        boolean on = chosen(p, g) == g.amounts.get(i);
        return (on ? "&a ❯❯&7 Продать &a" : "&8 ❯❯&7 Продать &e") + label(g.amounts.get(i));
    }

    private final class Placeholders extends PlaceholderExpansion {
        @Override public String getIdentifier() { return "lunarixbuyer"; }
        @Override public String getAuthor() { return "LunarixWorld"; }
        @Override public String getVersion() { return getPluginMeta().getVersion(); }
        @Override public boolean persist() { return true; }

        @Override
        public String onRequest(OfflinePlayer who, String key) {
            if (!(who instanceof Player p)) return "";
            String[] k = key.split("_", 2);
            String arg = k.length > 1 ? k[1] : "";
            boolean clan = data(p.getUniqueId()).getBoolean("clan-mode") && LunarixCore.clan(p.getUniqueId()) != null;
            switch (k[0]) {
                case "mode" -> { return clan ? "Клановый" : "Одиночный"; }
                case "mode1" -> { return "&fСейчас на прогресс"; }
                case "mode2" -> { return clan ? "&fвлияет весь ваш клан." : "&fвлияете только вы."; }
                case "hotcount" -> { return String.valueOf(hot.size()); }
                case "hottimer" -> { return Text.time(Duration.ofMillis(hotUntil - System.currentTimeMillis())); }
                case "level" -> { return String.valueOf(levelOf(p, arg)); }
                case "stacks" -> { return String.format(Locale.US, "%.1f", stacks(p, arg)); }
                case "maxstacks" -> { return String.valueOf(level(arg, levelOf(p, arg)).getInt("stacks")); }
                case "boost" -> { return String.valueOf(boost(p, arg)); }
                default -> { }
            }
            Hot h = arg.matches("hot\\d") && arg.charAt(3) - '0' < hot.size() ? hot.get(arg.charAt(3) - '0') : null;
            Good g = h != null ? h.good : goods.get(arg);
            if (g == null) return k[0].equals("material") ? "barrier" : "";
            int min = Math.max(1, g.amounts.getFirst());
            return switch (k[0]) {
                case "material" -> g.id.toLowerCase(Locale.ROOT);
                case "name" -> g.name;
                case "min" -> String.valueOf(min);
                case "price" -> "$" + Text.money(g.price * min * (h != null ? 1 : boost(p, g.category)));
                case "usual" -> "$" + Text.money(h == null ? 0 : h.usual * min);
                case "left" -> h == null ? "" : sold(p, g) + "/" + h.limit;
                case "auto" -> data(p.getUniqueId()).getStringList("auto").contains(g.id) ? "&#2EE600включена" : "&#F70000выключена";
                case "opt0", "opt1", "opt2", "opt3" -> option(p, g, k[0].charAt(3) - '0');
                case "tail0" -> g.points == 0 ? "&cЭтот предмет не" : "&fДля прокачки засчитывается";
                case "tail1" -> g.points == 0 ? "&cзасчитывается в прогресс!" : "&fмаксимум &e" + level(g.category, levelOf(p, g.category)).getInt("max-stacks-for-material") + " стаков&f.";
                case "tail2" -> g.points == 0 ? "" : "&fТекущий прогресс:&e " + (int) (100 * stacks(p, g) / level(g.category, levelOf(p, g.category)).getInt("max-stacks-for-material")) + "%";
                default -> null;
            };
        }
    }
}
