package one.lunarix.core;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * What the Lunarix plugins share: {@link Text}, {@link Items}, {@link Gui}, {@link Cue} and {@link Puff}, the player's rank and
 * menu look. Also keeps the winter currency and gives the %lunarix_…% placeholders.
 */
public final class LunarixCore extends JavaPlugin implements Listener {
    private static NamespacedKey plain, snow;
    private static Function<UUID, String> clans = player -> null;
    private static BiConsumer<Player, Runnable> countdown = (player, teleport) -> teleport.run();
    private static Supplier<Location> event = () -> null;
    private YamlConfiguration special;

    @Override
    public void onEnable() {
        plain = new NamespacedKey(this, "plain_menus");
        snow = new NamespacedKey(this, "snowflakes");
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(new Gui.Clicks(), this);
        getServer().getPluginManager().registerEvents(this, this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) new Placeholders().register();
        getServer().getScheduler().runTaskLater(this, this::setUp, 100);
    }

    /** items.yml: name and item string of everything /lunarix give can give. */
    private YamlConfiguration special() {
        if (special == null) special = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "items.yml"));
        return special;
    }

    /** Runs the console commands from "setup" that have not been run yet; setup.yml remembers how many were. */
    private void setUp() {
        File file = new File(getDataFolder(), "setup.yml");
        YamlConfiguration state = YamlConfiguration.loadConfiguration(file);
        List<String> steps = getConfig().getStringList("setup");
        int done = state.getInt("done");
        if (done >= steps.size()) return;
        for (String step : steps.subList(done, steps.size())) getServer().dispatchCommand(getServer().getConsoleSender(), step);
        state.set("done", steps.size());
        try {
            state.save(file);
        } catch (IOException e) {
            getSLF4JLogger().warn("Не сохранился {}", file, e);
        }
        getLogger().info("Разовая настройка: выполнено команд " + (steps.size() - done));
    }

    /** True if the player loaded the resource pack and has not switched to regular menus with /rp. */
    public static boolean pack(Player player) {
        return player.hasResourcePack() && !player.getPersistentDataContainer().has(plain);
    }

    /** Primary LuckPerms group, "default" if unknown. */
    public static String rank(Player player) {
        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) return "default";
        User user = LuckPermsProvider.get().getUserManager().getUser(player.getUniqueId());
        return user == null ? "default" : user.getPrimaryGroup();
    }

    /** Id of the player's clan or null. LunarixClans puts the real answer here. */
    public static String clan(UUID player) {
        return clans.apply(player);
    }

    public static void clans(Function<UUID, String> source) {
        clans = source;
    }

    /** Runs the teleport after the player's countdown; at once if there is no LunarixTeleport, which puts the wait here. */
    public static void countdown(Player player, Runnable teleport) {
        countdown.accept(player, teleport);
    }

    public static void countdowns(BiConsumer<Player, Runnable> source) {
        countdown = source;
    }

    /** Where the event goes on, or null. LunarixEvents puts the real answer here. */
    public static Location event() {
        return event.get();
    }

    public static void events(Supplier<Location> source) {
        event = source;
    }

    public static long snowflakes(Player player) {
        return player.getPersistentDataContainer().getOrDefault(snow, PersistentDataType.LONG, 0L);
    }

    public static void addSnowflakes(Player player, long amount) {
        player.getPersistentDataContainer().set(snow, PersistentDataType.LONG, Math.max(0, snowflakes(player) + amount));
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (killer == null || !(e.getEntity() instanceof Monster) || random.nextDouble() >= getConfig().getDouble("snowflakes.chance")) return;
        int found = random.nextInt(getConfig().getInt("snowflakes.min", 1), getConfig().getInt("snowflakes.max", 1) + 1);
        addSnowflakes(killer, found);
        killer.sendActionBar(Text.of(killer, getConfig().getString("messages.snow-found", ""), "amount", found, "total", snowflakes(killer)));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String key;
        if (command.getName().equals("rp")) {
            if (!(sender instanceof Player p)) return false;
            var data = p.getPersistentDataContainer();
            boolean toPlain = !data.has(plain);
            if (toPlain) data.set(plain, PersistentDataType.BOOLEAN, true);
            else data.remove(plain);
            key = toPlain ? "menus-plain" : p.hasResourcePack() ? "menus-pack" : "menus-no-pack";
        } else if (command.getName().equals("snowflakes")) {
            Player target = args.length == 3 ? Bukkit.getPlayerExact(args[1]) : null;
            if (target == null || !args[2].matches("\\d{1,9}") || !args[0].matches("give|take")) return false;
            addSnowflakes(target, args[0].equals("give") ? Long.parseLong(args[2]) : -Long.parseLong(args[2]));
            key = "snow-changed";
            Text.send(sender, getConfig().getString("messages." + key), "player", target.getName(), "total", snowflakes(target));
            return true;
        } else if (args.length > 2 && args[0].equals("give")) { // give <item> <player> [amount]
            Player target = Bukkit.getPlayerExact(args[2]);
            String item = special().getString(args[1]);
            if (target == null || item == null) return false;
            Items.give(target, Items.parse(item).asQuantity(args.length > 3 && args[3].matches("\\d{1,3}") ? Integer.parseInt(args[3]) : 1));
            return true;
        } else {
            reloadConfig();
            special = null;
            key = "reloaded";
        }
        Text.send(sender, getConfig().getString("messages." + key));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("snowflakes")) return args.length == 1 ? List.of("give", "take") : args.length == 2 ? null : List.of();
        if (!command.getName().equals("lunarix")) return List.of();
        return args.length == 1 ? List.of("give", "reload") : args.length == 2 ? special().getKeys(false).stream().filter(id -> id.startsWith(args[1])).toList() : args.length == 3 ? null : List.of();
    }

    private final class Placeholders extends PlaceholderExpansion {
        @Override public String getIdentifier() { return "lunarix"; }
        @Override public String getAuthor() { return "LunarixWorld"; }
        @Override public String getVersion() { return getPluginMeta().getVersion(); }
        @Override public boolean persist() { return true; }

        @Override
        public String onRequest(OfflinePlayer who, String key) {
            if (!(who instanceof Player p)) return "0";
            return switch (key) {
                case "rp" -> pack(p) ? "1" : "0";
                case "snowflakes" -> Text.money(snowflakes(p));
                default -> null;
            };
        }
    }
}
