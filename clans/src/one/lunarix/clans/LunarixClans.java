package one.lunarix.clans;

import static java.util.Map.entry;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import one.lunarix.clans.Clan.Level;
import one.lunarix.clans.Clan.Right;
import one.lunarix.core.Cue;
import one.lunarix.core.Items;
import one.lunarix.core.LunarixCore;
import one.lunarix.core.Text;
import org.black_ixx.playerpoints.PlayerPoints;
import org.black_ixx.playerpoints.PlayerPointsAPI;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Clans: treasury, homes, shared {@link Storage}, levels earned with {@link Quests}, coloured {@link Armour} of clan mates, /cc chat and
 * {@link Menus}. The texts are in lang.yml, what the levels give is in levels.yml, the clans are in clans/. The other plugins ask for a
 * player's clan through LunarixCore.clan.
 */
public final class LunarixClans extends JavaPlugin implements Listener {
    private static final Map<String, Right> RIGHTS = Map.ofEntries(entry("invite", Right.INVITE_MEMBERS), entry("kick", Right.KICK_MEMBERS), entry("storage", Right.USE_INVENTORY), entry("prefix", Right.CHANGE_PREFIX),
        entry("money", Right.CHECK_BALANCE), entry("invest", Right.DEPOSIT_MONEY), entry("withdraw", Right.WITHDRAW_MONEY), entry("pvp", Right.TOGGLE_PVP_MODE), entry("sethome", Right.ADD_HOME_POINT),
        entry("delhome", Right.REMOVE_HOME_POINT), entry("rename", Right.CHANGE_CLAN_NAME));
    private static final Set<String> WITH_ARGUMENT = Set.of("invite", "kick", "prefix", "invest", "withdraw", "rename", "sethome", "delhome");
    private static final List<String> COMMANDS = List.of("menu", "info", "top", "errands", "challenges", "levels", "history", "leave", "chat", "money", "invest", "withdraw", "pvp", "storage", "invite", "kick", "prefix", "rename", "glow", "sethome", "delhome", "home", "locate", "disband");
    private static final Map<String, String> KEYS = Map.of("sethome", "set-home", "delhome", "del-home"); // names in lang.yml
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\d_]+"), COLOUR = Pattern.compile("&(#[0-9a-fA-F]{6}|.?)");

    private final Map<String, Clan> clans = new LinkedHashMap<>();
    private final Map<UUID, Clan> byMember = new HashMap<>();
    private final Map<UUID, Map<String, Long>> invites = new HashMap<>(); // player, clan id, until
    private final Map<UUID, Long> lastCommand = new HashMap<>();
    private final Set<UUID> chatting = new HashSet<>();
    private final Map<Integer, Level> levels = new TreeMap<>();
    private YamlConfiguration lang, state, rpLook, plainLook;
    private Economy economy;
    private PlayerPointsAPI tokens;
    private boolean regions;
    Menus menus;
    Storage storage;
    Quests quests;
    Armour armour;

    @Override
    public void onEnable() {
        load();
        for (File file : Objects.requireNonNullElse(new File(getDataFolder(), "clans").listFiles((d, n) -> n.endsWith(".yml")), new File[0])) {
            Clan c = new Clan(file.getName().replace(".yml", ""), YamlConfiguration.loadConfiguration(file));
            clans.put(c.id, c);
            c.members().forEach(m -> byMember.put(m, c));
        }
        var service = getServer().getServicesManager().getRegistration(Economy.class);
        economy = service == null ? null : service.getProvider();
        tokens = getServer().getPluginManager().getPlugin("PlayerPoints") instanceof PlayerPoints p ? p.getAPI() : null;
        regions = getServer().getPluginManager().isPluginEnabled("WorldGuard");
        for (Listener l : List.of(this, storage = new Storage(this), armour = new Armour(this))) getServer().getPluginManager().registerEvents(l, this);
        menus = new Menus(this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) new Placeholders().register();
        LunarixCore.clans(player -> byMember.containsKey(player) ? byMember.get(player).id : null);
        getServer().getScheduler().runTaskTimer(this, () -> clans.values().stream().filter(c -> c.changed).forEach(this::save), 1200, 1200);
    }

    private void load() {
        reloadConfig();
        lang = read("lang.yml");
        rpLook = read("gui/rp.yml");
        plainLook = read("gui/plain.yml");
        state = read("state.yml");
        levels.clear();
        ConfigurationSection all = read("levels.yml").getConfigurationSection("levels");
        for (String n : all.getKeys(false)) levels.put(Integer.parseInt(n), Level.of(all.getConfigurationSection(n)));
        if (quests != null) HandlerList.unregisterAll(quests);
        getServer().getPluginManager().registerEvents(quests = new Quests(this), this);
    }

    private YamlConfiguration read(String name) {
        return YamlConfiguration.loadConfiguration(new File(getDataFolder(), name));
    }

    @Override
    public void onDisable() {
        LunarixCore.clans(player -> null);
        for (Clan c : clans.values()) {
            storage.close(c);
            save(c);
        }
    }

    void save(Clan c) {
        if (!clans.containsKey(c.id)) return; // disbanded meanwhile
        save(c.data, "clans/" + c.id + ".yml");
        c.changed = false;
    }

    private void save(YamlConfiguration data, String name) {
        try {
            data.save(new File(getDataFolder(), name));
        } catch (IOException e) {
            getSLF4JLogger().warn("Не сохранился {}", name, e);
        }
    }

    // ------------------------------------------------------------ for the other classes

    Clan of(UUID player) {
        return byMember.get(player);
    }

    Level level(int n) {
        return levels.get(n);
    }

    Level level(Clan c) {
        return levels.get(c.level());
    }

    int levels() {
        return levels.size();
    }

    ConfigurationSection look(Player p) {
        return LunarixCore.pack(p) ? rpLook : plainLook;
    }

    String world(Location at) {
        return getConfig().getString("world-names." + at.getWorld().getName(), getConfig().getString("world-names.default"));
    }

    /** Richest first, without the hidden ones. */
    List<Clan> top() {
        return clans.values().stream().filter(c -> !c.data.getBoolean("hidden")).sorted(Comparator.comparingLong(Clan::balance).reversed()).toList();
    }

    void say(CommandSender to, String key, Object... args) {
        Text.send(to, lang.getString(key), args);
    }

    void tell(Clan c, String key, Object... args) {
        c.online().forEach(p -> say(p, key, args));
    }

    /** Adds a line to the history, newest first. */
    void log(Clan c, String event, Object... args) {
        List<String> history = c.data.getStringList("history");
        history.addFirst(System.currentTimeMillis() + " " + Text.fill(null, lang.getString("history.texts." + event, event), args));
        c.set("history", history.subList(0, Math.min(history.size(), 100)));
    }

    // ------------------------------------------------------------ levels and rewards

    void addExp(Clan c, int amount) {
        double times = c.data.getLong("boost.until") > System.currentTimeMillis() ? c.data.getDouble("boost.times", 1) : 1;
        c.add("exp", Math.round(amount * times));
        while (level(c.level() + 1) != null && c.exp() >= level(c.level() + 1).exp()) levelUp(c);
        save(c);
    }

    private void levelUp(Clan c) {
        c.add("level", 1);
        Level level = level(c);
        tell(c, "messages.level-reached", "level", c.level());
        log(c, "level", "level", c.level());
        if (level.boost() > 0) {
            c.set("boost.times", level.boost());
            c.set("boost.until", System.currentTimeMillis() + Duration.ofHours(getConfig().getLong("booster-hours")).toMillis());
            tell(c, "messages.level-booster", "mult", level.boost());
        }
        for (UUID member : c.members()) reward(c, member, level.snow(), List.of());
        c.online().forEach(p -> {
            Cue.of(getConfig().getString("sounds.level-up")).play(p);
            if (level.snow() > 0) say(p, "messages.level-charges", "charges", level.snow());
        });
        storage.refresh(c);
        armour.refresh(c.online().toList());
    }

    void buyLevel(Player p, Clan c, int n) {
        if (n != c.level() + 1) return;
        Level level = level(n);
        if (!p.getUniqueId().equals(c.owner())) say(p, "messages.level-leader-only");
        else if (tokens == null || !tokens.take(p.getUniqueId(), level.price())) say(p, "messages.no-tokens");
        else {
            c.set("exp", Math.max(c.exp(), level.exp()));
            say(p, "messages.level-bought", "level", n);
            addExp(c, 0);
        }
    }

    void rent(Player p, Clan c, int cell) {
        int price = getConfig().getInt("rent.price"), hours = getConfig().getInt("rent.hours");
        menus.confirm(p, "rent-confirm", () -> {
            if (c != of(p.getUniqueId()) || !c.can(p.getUniqueId(), Right.USE_INVENTORY)) say(p, "messages.rent-no-perm");
            else if (tokens == null || !tokens.take(p.getUniqueId(), price)) say(p, "messages.rent-tokens");
            else {
                c.set("rent." + cell, System.currentTimeMillis() + Duration.ofHours(hours).toMillis());
                say(p, "messages.rent-ok", "hours", hours);
                log(c, "rent", "player", p.getName());
                save(c);
                storage.refresh(c);
            }
            storage.open(p, c);
        }, () -> storage.open(p, c));
    }

    /** Gives at once or keeps until the member comes. */
    void reward(Clan c, UUID who, int snow, List<ItemStack> items) {
        String path = "members." + who + ".due.";
        if (snow > 0) c.add(path + "snow", snow);
        if (!items.isEmpty()) {
            List<Object> due = new ArrayList<>(c.data.getList(path + "items", List.of()));
            due.addAll(items);
            c.set(path + "items", due);
        }
        Player p = Bukkit.getPlayer(who);
        if (p != null) pay(c, p);
    }

    private void pay(Clan c, Player p) {
        String path = "members." + p.getUniqueId() + ".due";
        if (!c.data.contains(path)) return;
        LunarixCore.addSnowflakes(p, c.data.getInt(path + ".snow"));
        for (Object item : c.data.getList(path + ".items", List.of())) Items.give(p, ((ItemStack) item).clone());
        c.set(path, null);
        save(c);
    }

    // ------------------------------------------------------------ members

    private void join(Clan c, Player p) {
        String path = "members." + p.getUniqueId() + ".";
        c.set(path + "name", p.getName());
        c.set(path + "joined", System.currentTimeMillis());
        c.set(path + "rights", getConfig().getStringList("default-rights"));
        byMember.put(p.getUniqueId(), c);
        save(c);
        armour.refresh(c.online().toList());
    }

    private void part(Clan c, UUID who) {
        List<Player> all = c.online().toList();
        c.set("members." + who, null);
        byMember.remove(who);
        chatting.remove(who);
        save(c);
        armour.refresh(all);
    }

    void kick(Player p, Clan c, UUID who) {
        if (c.member(who) == null) return;
        if (who.equals(c.owner())) {
            say(p, "kick.cant-kick-owner");
            return;
        }
        String name = c.memberName(who);
        part(c, who);
        Player kicked = Bukkit.getPlayer(who);
        if (kicked != null) say(kicked, "kick.message-to-kicked");
        tell(c, "kick.message-to-clan", "player_name", name);
        log(c, "kick", "player", name);
    }

    private void disband(Clan c) {
        List<ItemStack> items = storage.empty(c);
        Player owner = Bukkit.getPlayer(c.owner());
        if (owner != null) items.forEach(item -> Items.give(owner, item));
        if (economy != null && c.balance() > 0) economy.depositPlayer(Bukkit.getOfflinePlayer(c.owner()), c.balance());
        List<Player> all = c.online().toList();
        clans.remove(c.id);
        c.members().forEach(byMember::remove);
        all.forEach(p -> chatting.remove(p.getUniqueId()));
        if (!new File(getDataFolder(), "clans/" + c.id + ".yml").delete()) getLogger().warning("Не удалился файл клана " + c.id);
        armour.refresh(all);
        all.forEach(p -> say(p, "disband.clan-message"));
    }

    // ------------------------------------------------------------ commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("clan-admin")) return admin(sender, args);
        if (!(sender instanceof Player p)) return false;
        UUID id = p.getUniqueId();
        Clan c = of(id);
        if (command.getName().equals("cc")) {
            if (c == null) say(p, "chat.without-clan");
            else if (args.length == 0) say(p, "chat.help");
            else chat(c, p, String.join(" ", args));
            return true;
        }
        long now = System.currentTimeMillis();
        if (now - lastCommand.getOrDefault(id, 0L) < getConfig().getLong("cooldown-ms") && args.length > 0) {
            say(p, "messages.cooldown");
            return true;
        }
        lastCommand.put(id, now);
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        String[] rest = args.length == 0 ? args : Arrays.copyOfRange(args, 1, args.length);
        switch (sub) {
            case "create" -> create(p, rest);
            case "inviteaccept", "invitedeny" -> answer(p, sub.equals("inviteaccept"), rest);
            case "top" -> menus.top(p);
            case "help" -> help(p, c);
            default -> {
                if (!COMMANDS.contains(sub)) help(p, c);
                else if (c == null) say(p, lang.contains(key(sub) + ".without-clan") ? key(sub) + ".without-clan" : "messages.no-clan");
                else run(p, c, sub, rest, false);
            }
        }
        return true;
    }

    private static String key(String sub) {
        return KEYS.getOrDefault(sub, sub);
    }

    private void help(Player p, Clan c) {
        say(p, "help.title");
        for (String line : lang.getStringList(c == null ? "help.no-clan" : "help.clan")) Text.send(p, line, "price", Text.money(getConfig().getDouble("create.price")));
    }

    private boolean admin(CommandSender sender, String[] args) {
        if (args.length == 1 && args[0].equals("reload")) {
            load();
            Text.send(sender, "<#00FF00>[✔] <#FFFFE6>Настройки перечитаны.");
            return true;
        }
        Clan c = args.length < 2 ? null : clans.values().stream().filter(x -> x.id.equals(args[0]) || Clan.bare(x.name()).equalsIgnoreCase(args[0])).findFirst().orElse(null);
        if (c == null) return false;
        if (args[1].equals("exp") && args.length == 3 && args[2].matches("\\d{1,9}")) addExp(c, Integer.parseInt(args[2]));
        else if (args[1].equals("disband")) disband(c);
        else if (sender instanceof Player p && COMMANDS.contains(args[1])) run(p, c, args[1], Arrays.copyOfRange(args, 2, args.length), true);
        else return false;
        return true;
    }

    /** What a member asks for. An admin acts in a clan that need not be his, and nobody asks about his rights. */
    private void run(Player p, Clan c, String sub, String[] args, boolean admin) {
        UUID id = p.getUniqueId();
        String key = key(sub), first = args.length == 0 ? "" : args[0], text = String.join(" ", args);
        if (!admin && RIGHTS.containsKey(sub) && !c.can(id, RIGHTS.get(sub))) {
            say(p, key + ".no-perm");
            return;
        }
        if (args.length == 0 && WITH_ARGUMENT.contains(sub)) {
            say(p, key + ".help");
            return;
        }
        boolean mine = c.member(id) != null;
        switch (sub) {
            case "menu" -> { if (mine) menus.main(p, c); else info(p, c); }
            case "info" -> info(p, c);
            case "top" -> menus.top(p);
            case "errands", "challenges" -> { if (mine) menus.quests(p, c, sub.equals("errands")); }
            case "levels" -> menus.levels(p, c, 0);
            case "history" -> history(p, c, first.matches("\\d{1,3}") ? Integer.parseInt(first) : 1);
            case "storage" -> storage.open(p, c);
            case "money" -> say(p, "money.success", "balance", "$" + Text.money(c.balance()));
            case "chat" -> {
                if (!text.isEmpty()) chat(c, p, text);
                else say(p, chatting.remove(id) ? "messages.chat-off" : chatting.add(id) ? "messages.chat-on" : "");
            }
            case "locate" -> {
                Location l = p.getLocation();
                tell(c, "locate.success", "world", world(l), "x", l.getBlockX(), "y", l.getBlockY(), "z", l.getBlockZ(), "player_name", p.getName());
            }
            case "glow" -> {
                if (!level(c).glow()) say(p, "messages.glow-locked");
                else if (!mine) return;
                else if (first.isEmpty()) menus.glow(p, c, null);
                else {
                    c.set("members." + id + ".glow.enabled", first.equals("on"));
                    say(p, first.equals("on") ? "glow.enabled" : "glow.disabled");
                    armour.refresh(c.online().toList());
                }
            }
            case "pvp" -> {
                c.set("pvp", !c.data.getBoolean("pvp"));
                tell(c, c.data.getBoolean("pvp") ? "pvp.enabled" : "pvp.disabled");
            }
            case "invite" -> invite(p, c, first);
            case "kick" -> {
                UUID who = c.find(first);
                if (who == null) say(p, "kick.player-not-founded");
                else kick(p, c, who);
            }
            case "leave" -> {
                if (id.equals(c.owner())) {
                    say(p, "leave.is-clan-owner");
                    say(p, "leave.is-clan-owner-solution");
                } else if (first.equals("accept")) {
                    part(c, id);
                    say(p, "leave.success");
                    tell(c, "leave.clan-message", "player_name", p.getName());
                    log(c, "leave", "player", p.getName());
                } else if (first.equals("abort")) say(p, "leave.abort");
                else ask(p, "leave", "leave.confirm", "/clan leave accept", "/clan leave abort");
            }
            case "disband" -> {
                if (!id.equals(c.owner())) say(p, "disband.not-owner");
                else if (first.equals("accept")) {
                    disband(c);
                    say(p, "disband.success");
                } else if (first.equals("abort")) say(p, "disband.abort");
                else ask(p, "disband", "disband.confirm", "/clan disband accept", "/clan disband abort");
            }
            case "invest", "withdraw" -> money(p, c, sub, first);
            case "rename" -> rename(p, c, text);
            case "prefix" -> prefix(p, c, args);
            case "sethome" -> {
                if (c.homes().size() >= level(c).homes()) say(p, "set-home.out-of-homes");
                else if (!first.matches("[\\p{L}\\d_-]{1,16}")) say(p, "set-home.help");
                else if (c.homes().contains(first)) say(p, "set-home.already-exists", "home_name", first);
                else if (regions && !Land.own(p)) say(p, "set-home.not-region-member");
                else {
                    c.setHome(first, p.getLocation());
                    tell(c, "set-home.clan-message", "home_name", first);
                    log(c, "sethome", "player", p.getName(), "home", first);
                    save(c);
                }
            }
            case "delhome" -> {
                if (!c.homes().contains(first)) say(p, "del-home.not-exists", "home_name", first);
                else {
                    c.set("homes." + first, null);
                    say(p, "del-home.success", "home_name", first);
                }
            }
            case "home" -> {
                String name = first.isEmpty() && c.homes().size() == 1 ? c.homes().getFirst() : first;
                Location to = c.homes().contains(name) ? c.home(name) : null;
                if (first.isEmpty() && to == null) menus.homes(p, c);
                else if (to == null) say(p, "home.not-exists", "home_name", name);
                else LunarixCore.countdown(p, () -> p.teleportAsync(to).thenAccept(done -> say(p, done ? "home.success" : "home.not-exists", "home_name", name)));
            }
            default -> help(p, c);
        }
    }

    /** Two links under the question. */
    private void ask(Player p, String key, String question, String yes, String no) {
        if (question != null) say(p, question);
        String part = key + ".clickable.";
        Text.send(p, lang.getString(part + "1") + "<click:run_command:'" + yes + "'>" + lang.getString(part + "accept") + "</click>" + lang.getString(part + "2")
            + "<click:run_command:'" + no + "'>" + lang.getString(part + "deny") + "</click>" + lang.getString(part + "3"));
    }

    private void create(Player p, String[] args) {
        int longest = level(0).nameLength(), shortest = getConfig().getInt("create.min-length");
        if (of(p.getUniqueId()) != null) say(p, "create.with-clan");
        else if (args.length != 1 || !NAME.matcher(args[0]).matches()) say(p, "create.help");
        else if (args[0].length() < shortest) say(p, "create.name-is-short", "min_name_length", shortest);
        else if (args[0].length() > longest) say(p, "create.name-is-long", "max_name_length", longest);
        else if (taken(args[0], null)) say(p, "create.already-exists", "clan_name", args[0]);
        else if (economy == null || !economy.withdrawPlayer(p, getConfig().getDouble("create.price")).transactionSuccess()) say(p, "create.not-enough-money");
        else {
            int number = state.getInt("last") + 1;
            state.set("last", number);
            save(state, "state.yml");
            Clan c = new Clan(String.valueOf(number), new YamlConfiguration());
            c.set("name", args[0]);
            c.set("owner", p.getUniqueId().toString());
            c.set("level", 0);
            clans.put(c.id, c);
            join(c, p);
            log(c, "created", "clan", args[0]);
            say(p, "create.success", "clan_name", args[0]);
        }
    }

    private boolean taken(String bare, Clan by) {
        return clans.values().stream().anyMatch(c -> c != by && Clan.bare(c.name()).equalsIgnoreCase(bare));
    }

    private void rename(Player p, Clan c, String name) {
        List<String> allowed = level(c).colours();
        String bare = Clan.bare(name), bad = COLOUR.matcher(name).results().map(m -> m.group()).filter(x -> !allowed.contains(x.startsWith("&#") ? "RGB" : x.toLowerCase(Locale.ROOT))).distinct().map(x -> x.replace("&", "&\u200C")).collect(Collectors.joining(" "));
        if (!bad.isEmpty()) say(p, "rename.unavailable-colors", "unavailable_colors", bad);
        else if (!NAME.matcher(bare).matches()) say(p, "rename.help");
        else if (bare.length() < getConfig().getInt("create.min-length")) say(p, "create.name-is-short", "min_name_length", getConfig().getInt("create.min-length"));
        else if (bare.length() > level(c).nameLength()) say(p, "rename.out-of-rename-length", "rename_length", level(c).nameLength());
        else if (taken(bare, c)) say(p, "rename.already-exists", "clan_name", name);
        else {
            c.set("name", name);
            tell(c, "rename.clan-message", "player_name", p.getName(), "clan_name", name);
            log(c, "rename", "player", p.getName(), "clan", name);
            save(c);
        }
    }

    private void prefix(Player p, Clan c, String[] args) {
        UUID who = c.find(args[0]);
        String prefix = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        if (who == null) say(p, "prefix.player-not-founded", "player_name", args[0]);
        else if (Clan.bare(prefix).isBlank() || Clan.bare(prefix).length() > 16 || !prefix.matches("[^<>\\\\%{}]+")) say(p, "prefix.help");
        else {
            c.set("members." + who + ".prefix", prefix);
            say(p, "prefix.success", "player_name", c.memberName(who), "prefix", prefix);
        }
    }

    private void money(Player p, Clan c, String sub, String text) {
        boolean in = sub.equals("invest");
        if (!text.matches("-?\\d{1,15}")) {
            say(p, sub + ".argument-is-not-number", sub, text.replaceAll("[<>%]", ""));
            return;
        }
        long sum = Long.parseLong(text), limit = level(c).limit();
        if (sum <= 0) say(p, sub + ".argument-mast-be-positive");
        else if (in && c.balance() + sum > limit) {
            say(p, "invest.out-of-balance-limit");
            say(p, "invest.max-balance", "max_balance", "$" + Text.money(limit));
        } else if (!in && c.balance() < sum) say(p, "withdraw.not-enough-money");
        else if (economy == null || !(in ? economy.withdrawPlayer(p, sum) : economy.depositPlayer(p, sum)).transactionSuccess()) say(p, "invest.not-enough-money", "invest", Text.money(sum));
        else {
            c.add("balance", in ? sum : -sum);
            if (c.member(p.getUniqueId()) != null) c.add("members." + p.getUniqueId() + (in ? ".invested" : ".withdrawn"), sum);
            save(c);
            tell(c, sub + ".clan-message", "player_name", p.getName(), sub, Text.money(sum));
            tell(c, sub + ".balance-message", "balance", "$" + Text.money(c.balance()));
        }
    }

    private void invite(Player p, Clan c, String name) {
        Player other = Bukkit.getPlayerExact(name);
        Map<String, Long> pending = other == null ? Map.of() : invites.computeIfAbsent(other.getUniqueId(), k -> new HashMap<>());
        long now = System.currentTimeMillis();
        if (other == null || !p.canSee(other)) say(p, "invite.player-not-founded", "player_name", name.replaceAll("\\W", ""));
        else if (of(other.getUniqueId()) != null) say(p, "invite.player-has-clan");
        else if (pending.getOrDefault(c.id, 0L) > now) say(p, "invitation.already-invited");
        else if (c.members().size() >= level(c).members()) say(p, "invitation.full");
        else {
            pending.put(c.id, now + 300_000);
            say(p, "invite.message-to-inviter", "player_name", other.getName());
            say(other, "invite.message-to-invited", "inviter_name", p.getName(), "clan_name", c.name());
            ask(other, "invite", null, "/clan inviteaccept " + c.id, "/clan invitedeny " + c.id);
        }
    }

    private void answer(Player p, boolean yes, String[] args) {
        Long until = args.length == 0 || !invites.containsKey(p.getUniqueId()) ? null : invites.get(p.getUniqueId()).remove(args[0]);
        Clan c = args.length == 0 ? null : clans.get(args[0]);
        if (until == null || until < System.currentTimeMillis()) say(p, "invitation.not-valid");
        else if (!yes) say(p, "invitation.deny");
        else if (of(p.getUniqueId()) != null) say(p, "invitation.has-clan");
        else if (c == null) say(p, "invitation.clan-is-deleted");
        else if (c.members().size() >= level(c).members()) say(p, "invitation.is-max-members");
        else {
            tell(c, "invitation.accept-clan-message", "player_name", p.getName());
            join(c, p);
            log(c, "join", "player", p.getName());
            say(p, "invitation.accept-player-message", "clan_name", c.name());
        }
    }

    private void info(Player p, Clan c) {
        String members = c.members().stream().map(m -> (m.equals(c.owner()) ? lang.getString("info.leader-tag") : "") + c.memberName(m)).collect(Collectors.joining(lang.getString("info.member-sep", ", ")));
        for (String line : lang.getStringList("info.lines")) Text.send(p, line, "clan", c.name(), "id", c.id, "level", c.level(), "exp", Text.money(c.exp()), "leader", c.memberName(c.owner()),
            "balance", c.member(p.getUniqueId()) != null && !c.can(p.getUniqueId(), Right.CHECK_BALANCE) ? "?" : Text.money(c.balance()), "pvp", look(p).getString(c.data.getBoolean("pvp") ? "pvp.enabled" : "pvp.disabled"), "members", members);
    }

    private void history(Player p, Clan c, int page) {
        List<String> all = c.data.getStringList("history");
        int size = lang.getInt("history.page-size", 7), pages = Math.max(1, Math.ceilDiv(all.size(), size)), at = Math.clamp(page, 1, pages);
        say(p, all.isEmpty() ? "history.empty" : "history.title");
        SimpleDateFormat date = new SimpleDateFormat(getConfig().getString("date-format", "dd.MM.yyyy HH:mm"));
        all.stream().skip((long) (at - 1) * size).limit(size).map(line -> line.split(" ", 2)).forEach(l -> say(p, "history.line", "date", date.format(new Date(Long.parseLong(l[0]))), "text", l[1]));
        if (pages > 1) say(p, "history.footer", "page", at, "pages", pages, "prev", Math.max(1, at - 1), "next", Math.min(pages, at + 1));
    }

    private void chat(Clan c, Player p, String message) {
        Component line = Text.of(p, lang.getString("chat.format", ""), "player", p.getName()).replaceText(b -> b.matchLiteral("%message%").replacement(Component.text(message)));
        c.online().forEach(m -> m.sendMessage(line));
        getServer().getConsoleSender().sendMessage(line);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        Clan c = sender instanceof Player p ? of(p.getUniqueId()) : null;
        if (command.getName().equals("cc")) return List.of();
        if (command.getName().equals("clan-admin")) return args.length == 1 ? Stream.concat(Stream.of("reload"), clans.values().stream().map(x -> Clan.bare(x.name()))).filter(x -> x.toLowerCase(Locale.ROOT).startsWith(last)).toList() : args.length == 2 ? Stream.concat(Stream.of("exp"), COMMANDS.stream()).filter(x -> x.startsWith(last)).toList() : null;
        if (args.length == 1) return (c == null ? Stream.of("create", "top") : COMMANDS.stream()).filter(x -> x.startsWith(last)).toList();
        if (c == null || args.length > 2) return List.of();
        return switch (args[0]) {
            case "invite" -> null;
            case "kick", "prefix" -> c.members().stream().map(c::memberName).filter(x -> x.toLowerCase(Locale.ROOT).startsWith(last)).toList();
            case "home", "delhome" -> c.homes().stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(last)).toList();
            default -> List.of();
        };
    }

    // ------------------------------------------------------------ events

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Clan c = of(p.getUniqueId());
        if (c == null) return;
        c.set("members." + p.getUniqueId() + ".name", p.getName());
        pay(c, p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastCommand.remove(e.getPlayer().getUniqueId());
        chatting.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!chatting.contains(p.getUniqueId())) return;
        e.setCancelled(true);
        String message = PlainTextComponentSerializer.plainText().serialize(e.message());
        getServer().getScheduler().runTask(this, () -> {
            if (of(p.getUniqueId()) != null) chat(of(p.getUniqueId()), p, message);
        });
    }

    /** Clan mates do not hurt each other until the leader allows it. */
    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Entity from = e.getDamager() instanceof Projectile arrow && arrow.getShooter() instanceof Entity shooter ? shooter : e.getDamager();
        if (!(from instanceof Player a) || !(e.getEntity() instanceof Player b) || a == b) return;
        Clan c = of(a.getUniqueId());
        if (c != null && c == of(b.getUniqueId()) && !c.data.getBoolean("pvp")) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player dead = e.getPlayer(), killer = dead.getKiller();
        if (of(dead.getUniqueId()) != null) of(dead.getUniqueId()).add("members." + dead.getUniqueId() + ".deaths", 1);
        if (killer != null && killer != dead && of(killer.getUniqueId()) != null) of(killer.getUniqueId()).add("members." + killer.getUniqueId() + ".kills", 1);
    }

    /** %lunarixclans_name%, _tag ("[NAME] " or nothing), _level, _place, and _top_name_1, _top_balance_1 and so on. */
    private final class Placeholders extends PlaceholderExpansion {
        @Override public String getIdentifier() { return "lunarixclans"; }
        @Override public String getAuthor() { return "LunarixWorld"; }
        @Override public String getVersion() { return getPluginMeta().getVersion(); }
        @Override public boolean persist() { return true; }

        @Override
        public String onRequest(OfflinePlayer who, String key) {
            if (key.matches("top_(name|balance)_\\d{1,2}")) {
                int place = Integer.parseInt(key.substring(key.lastIndexOf('_') + 1));
                Clan c = place > 0 && place <= top().size() ? top().get(place - 1) : null;
                return c == null ? "—" : key.startsWith("top_name") ? c.name() : Text.money(c.balance());
            }
            Clan c = who == null ? null : of(who.getUniqueId());
            return switch (key) {
                case "name" -> c == null ? "Нет клана" : c.name();
                case "tag" -> c == null ? "" : "&7[&f" + c.name() + "&7] ";
                case "level" -> c == null ? "0" : String.valueOf(c.level());
                case "place" -> c == null || c.data.getBoolean("hidden") ? "—" : String.valueOf(top().indexOf(c) + 1);
                default -> null;
            };
        }
    }
}
