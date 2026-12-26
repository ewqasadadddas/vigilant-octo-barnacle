package one.lunarix.events;

import java.io.File;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.milkbowl.vault.economy.Economy;
import one.lunarix.core.Items;
import one.lunarix.core.LunarixCore;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPortalEnterEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Events. The big ones ({@link DeathChest death chests}, {@link Meteorite}, {@link KillerBeacon}, {@link Volcano}, {@link Geyser},
 * {@link Massacre}, {@link Cemetery}, {@link Frost Father Frost}) start by the clock, by chance or by {@link Vote}; the small ones ({@link Mystic},
 * {@link MoneyBeacon}, {@link Airdrop}, {@link Altar}) are called by players with an item. Each has its file in main/ or mini/, the
 * structures are in structures/, the things to win in loot.yml. The other plugins ask where the event is through LunarixCore.event.
 */
public final class LunarixEvents extends JavaPlugin implements Listener {
    private final Map<String, YamlConfiguration> main = new LinkedHashMap<>(), mini = new LinkedHashMap<>();
    private final Map<String, Rarity> rarities = new LinkedHashMap<>();
    private final Map<String, Blueprint> blueprints = new HashMap<>();
    private final List<Event> small = new ArrayList<>();
    private Event running;
    private Vote vote;
    private long nextAt; // millis
    private NamespacedKey called, quality;
    private Economy economy;
    private Loot loot;
    private Gps gps;
    private Arena arena;

    @Override
    public void onEnable() {
        called = new NamespacedKey(this, "mini");
        quality = new NamespacedKey(this, "rarity");
        load();
        var service = getServer().getPluginManager().isPluginEnabled("Vault") ? getServer().getServicesManager().getRegistration(Economy.class) : null;
        economy = service == null ? null : service.getProvider();
        gps = new Gps(this);
        arena = new Arena(this, read("arena.yml"));
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(arena, this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) new Placeholders().register();
        LunarixCore.events(() -> running != null && running.stage != Event.Stage.PRESTART && running.c.getBoolean("Settings.EventRtpWork") ? running.centre.clone() : null);
        getServer().getScheduler().runTask(this, () -> {
            Site.recover(this);
            if (guarded()) getServer().getWorlds().forEach(Guard::releaseAll);
            nextAt = nextStart();
        });
        getServer().getScheduler().runTaskTimer(this, this::tick, 20, 1);
    }

    @Override
    public void onDisable() {
        LunarixCore.events(() -> null);
        if (running != null) running.finish(true);
        List.copyOf(small).forEach(e -> e.finish(true));
    }

    private YamlConfiguration read(String name) {
        return YamlConfiguration.loadConfiguration(new File(getDataFolder(), name));
    }

    private void load() {
        reloadConfig();
        for (var kind : Map.of("main", main, "mini", mini).entrySet()) {
            kind.getValue().clear();
            File[] files = new File(getDataFolder(), kind.getKey()).listFiles((d, n) -> n.endsWith(".yml"));
            if (files != null) for (File f : files) kind.getValue().put(f.getName().replace(".yml", ""), YamlConfiguration.loadConfiguration(f));
        }
        rarities.clear();
        ConfigurationSection all = getConfig().getConfigurationSection("rarities");
        if (all != null) for (String id : all.getKeys(false)) rarities.put(id, new Rarity(id, all.getString(id + ".name", id), all.getString(id + ".stars", ""), all.getInt(id + ".weight")));
        blueprints.clear();
        loot = new Loot(this, read("loot.yml"));
    }

    // ------------------------------------------------------------ for the events

    Loot loot() {
        return loot;
    }

    /** Unknown names are the plain rarity. */
    Rarity rarity(String id) {
        return rarities.getOrDefault(id, rarities.get("default"));
    }

    private Rarity anyRarity() {
        int all = rarities.values().stream().mapToInt(Rarity::weight).sum(), n = ThreadLocalRandom.current().nextInt(Math.max(1, all));
        for (Rarity r : rarities.values()) if ((n -= r.weight()) < 0) return r;
        return rarity("default");
    }

    Blueprint blueprint(String id) {
        return blueprints.computeIfAbsent(id, k -> Blueprint.of(read("structures/" + k + ".yml")));
    }

    boolean guarded() {
        return getServer().getPluginManager().isPluginEnabled("WorldGuard");
    }

    boolean pay(Player p, double sum) {
        return economy != null && economy.depositPlayer(p, sum).transactionSuccess();
    }

    void menu(Player p, String id) {
        getServer().dispatchCommand(getServer().getConsoleSender(), "bmenu open " + id + " " + p.getName());
    }

    String name(String id) {
        return main.get(id).getString("Settings.name", id);
    }

    void finished(Event e) {
        if (running == e) running = null;
        small.remove(e);
    }

    // ------------------------------------------------------------ the clock

    private long nextStart() {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of(getConfig().getString("auto-start.zone", "Europe/Moscow")));
        return Stream.of(getConfig().getString("auto-start.times", "00:00").split(" ")).map(LocalTime::parse).map(t -> now.with(t).withSecond(0).withNano(0)).map(t -> t.isAfter(now) ? t : t.plusDays(1)).mapToLong(t -> t.toInstant().toEpochMilli()).min().orElse(Long.MAX_VALUE);
    }

    private void tick() {
        if (running != null) running.tick();
        List.copyOf(small).forEach(Event::tick);
        if (Bukkit.getCurrentTick() % 20 != 0) return;
        if (vote != null && --vote.left <= 0) {
            String id = vote.finish();
            vote = null;
            if (id != null) start(id, anyRarity());
        }
        if (System.currentTimeMillis() < nextAt) return;
        nextAt = nextStart();
        if (running != null || vote != null || !getConfig().getBoolean("auto-start.enabled") || Bukkit.getOnlinePlayers().size() < getConfig().getInt("auto-start.min-online")) return;
        List<String> ready = main.keySet().stream().filter(this::available).toList();
        if (ready.isEmpty()) return;
        if (ThreadLocalRandom.current().nextInt(100) < getConfig().getInt("auto-start.vote-chance")) vote = new Vote(this);
        else start(ready.get(ThreadLocalRandom.current().nextInt(ready.size())), anyRarity());
    }

    /** Turned on and has everything it needs. */
    boolean available(String id) {
        YamlConfiguration c = main.get(id);
        return c != null && c.getBoolean("Settings.toggle", true) && switch (id) {
            case "deathchest" -> true;
            case "adrez" -> Bukkit.getWorld(c.getString("Generator.world-event", "event")) != null;
            default -> new File(getDataFolder(), "structures/" + id + ".yml").exists();
        };
    }

    private void start(String id, Rarity rarity) {
        YamlConfiguration c = main.get(id);
        running = switch (id) {
            case "deathchest" -> new ChestEvent(this, id, c, rarity);
            case "meteorite" -> new Meteorite(this, id, c, rarity);
            case "beacon" -> new KillerBeacon(this, id, c, rarity);
            case "volcano" -> new Volcano(this, id, c, rarity);
            case "geyser" -> new Geyser(this, id, c, rarity);
            case "adrez" -> new Massacre(this, id, c, rarity);
            case "cemetery" -> new Cemetery(this, id, c, rarity);
            case "santa" -> new Frost(this, id, c, rarity);
            default -> throw new IllegalArgumentException(id);
        };
        running.broadcast("prestart");
    }

    // ------------------------------------------------------------ events players call

    /** The item that calls a small event. */
    ItemStack mini(String id, Rarity rarity) {
        ConfigurationSection s = mini.containsKey(id) ? mini.get(id).getConfigurationSection("Item") : null;
        if (s == null) return null;
        String material = s.isString("Material") ? s.getString("Material") : s.getString("Material." + rarity.id().substring(0, 1).toUpperCase(Locale.ROOT) + rarity.id().substring(1), s.getString("Material.Default"));
        ItemStack item = Items.parse(material.toLowerCase(Locale.ROOT));
        item.editMeta(meta -> {
            meta.itemName(Text.of(s.getString("Name", id)));
            meta.lore(Items.lore(null, s.getStringList("Lore"), "loot", rarity.label()));
            if (s.getBoolean("Glow")) meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(called, PersistentDataType.STRING, id);
            meta.getPersistentDataContainer().set(quality, PersistentDataType.STRING, rarity.id());
        });
        return item;
    }

    private void call(Player p, ItemStack item, Block at) {
        String id = item.getPersistentDataContainer().get(called, PersistentDataType.STRING);
        YamlConfiguration c = mini.get(id);
        if (c == null) return;
        ConfigurationSection place = c.isConfigurationSection("Generation") ? c.getConfigurationSection("Generation") : c.getConfigurationSection("Generator");
        int low = place.getInt("minY", 30), high = place.getInt("maxY", 120), radius = place.getInt("zone.radius", 25);
        Location spot = at.getLocation();
        String wrong = !at.getWorld().getName().equals(place.getString("world", "world")) ? "world" : at.getY() < low ? "minY" : at.getY() > high ? "maxY" : null;
        if (wrong != null) {
            Text.send(p, c.getString("Message.errors." + wrong), "minY", low, "maxY", high);
            return;
        }
        boolean busy = Stream.concat(small.stream(), Stream.ofNullable(running)).anyMatch(e -> e.centre != null && e.centre.getWorld() == spot.getWorld() && e.centre.distance(spot) < radius);
        if (busy || !at.isEmpty() || !at.getRelative(0, 1, 0).isEmpty() || !at.getRelative(0, -1, 0).isSolid() || guarded() && !Guard.free(spot, radius)) {
            Text.send(p, getConfig().getString("mini.bad-place"));
            return;
        }
        String chosen = item.getPersistentDataContainer().getOrDefault(quality, PersistentDataType.STRING, "default");
        Rarity rarity = chosen.equals("random") ? anyRarity() : rarity(chosen);
        Event e = switch (id) {
            case "mystic" -> new Mystic(this, id, c, rarity);
            case "beacon" -> new MoneyBeacon(this, id, c, rarity);
            case "airdrop" -> new Airdrop(this, id, c, rarity);
            case "altar" -> new Altar(this, id, c, rarity);
            default -> throw new IllegalArgumentException(id);
        };
        item.subtract();
        e.call(spot, p.getName());
        e.guard(6);
        small.add(e);
    }

    // ------------------------------------------------------------ commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Player p = sender instanceof Player player ? player : null;
        String first = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (command.getName()) {
            case "gps" -> {
                if (p == null) return false;
                if (args.length == 3 && Stream.of(args).allMatch(a -> a.matches("-?\\d{1,8}"))) gps.lead(p, new Location(p.getWorld(), Integer.parseInt(args[0]), Integer.parseInt(args[1]), Integer.parseInt(args[2])));
                else if (gps.stop(p)) Text.send(p, getConfig().getString("gps.off"));
                else return false;
            }
            case "darena" -> {
                if (p != null) arena.go(p, first, running != null && running.id.equals("deathchest") && running.stage == Event.Stage.ACTIVATED);
            }
            case "leave" -> {
                if (p != null) arena.go(p, "leave", false);
            }
            default -> {
                return event(sender, p, first, args);
            }
        }
        return true;
    }

    private boolean event(CommandSender sender, Player p, String first, String[] args) {
        boolean admin = sender.hasPermission("lunarix.admin");
        switch (first) {
            case "delay" -> delay(sender);
            case "gps" -> {
                Location at = LunarixCore.event();
                if (p == null) return false;
                if (at == null || at.getWorld() != p.getWorld() || !running.c.getBoolean("Settings.EventGpsWork")) Text.send(p, getConfig().getString("gps.none"));
                else {
                    gps.lead(p, at);
                    Text.send(p, getConfig().getString("gps.selected"), running.args());
                }
            }
            case "vote" -> {
                if (p == null) return false;
                if (vote == null) Text.send(p, getConfig().getString("vote.messages.none"));
                else if (args.length > 1) vote.vote(p, args[1]);
                else menu(p, "event:vote");
            }
            case "give" -> {
                Player to = args.length < 3 || !admin ? null : Bukkit.getPlayerExact(args[2]);
                ItemStack item = to == null ? null : mini(args[1], args.length > 4 ? rarity(args[4]) : rarity("default"));
                if (item == null) return false;
                item.setAmount(args.length > 3 && args[3].matches("\\d{1,2}") ? Math.clamp(Integer.parseInt(args[3]), 1, 64) : 1);
                Items.give(to, item);
            }
            case "start" -> {
                if (!admin || args.length < 2 || !available(args[1])) return false;
                if (running != null) running.finish(false);
                start(args[1], args.length > 2 ? rarity(args[2]) : anyRarity());
            }
            case "startvote" -> {
                if (!admin) return false;
                vote = new Vote(this);
            }
            case "skip" -> { // to the next stage
                if (!admin) return false;
                if (running != null) running.left = 1;
                small.forEach(e -> e.left = 1);
                if (vote != null) vote.left = 1;
            }
            case "stop" -> {
                if (!admin) return false;
                if (running != null) running.finish(false);
                List.copyOf(small).forEach(e -> e.finish(false));
            }
            case "reload" -> {
                if (!admin) return false;
                load();
                nextAt = nextStart();
                Text.send(sender, "<#00FF00>[✔] <#FFFFE6>Настройки перечитаны.");
            }
            default -> {
                getConfig().getStringList("usage").forEach(line -> Text.send(sender, line));
                if (admin) getConfig().getStringList("usage-admin").forEach(line -> Text.send(sender, line));
            }
        }
        return true;
    }

    private void delay(CommandSender to) {
        Text.send(to, getConfig().getString("delay.header"));
        List<Event> on = Stream.concat(Stream.ofNullable(running), small.stream()).toList();
        for (int i = 0; i < on.size(); i++) for (String line : on.get(i).status()) Text.send(to, line, Stream.concat(Stream.of("i", i + 1), Stream.of(on.get(i).args())).toArray());
        if (running == null) getConfig().getStringList("delay.none").forEach(line -> Text.send(to, line, "timer_pretty", untilNext()));
    }

    private String untilNext() {
        return Text.time(Duration.ofMillis(nextAt - System.currentTimeMillis()));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission("lunarix.admin");
        if (command.getName().equals("darena")) return args.length == 1 ? Stream.of("arena", "spectate").filter(x -> x.startsWith(last)).toList() : List.of();
        if (!command.getName().equals("event")) return List.of();
        Stream<String> options = args.length == 1 ? Stream.concat(Stream.of("delay", "gps", "vote"), admin ? Stream.of("give", "start", "startvote", "skip", "stop", "reload") : Stream.empty()) : !admin ? Stream.empty() : switch (args[0] + args.length) {
            case "start2" -> main.keySet().stream().filter(this::available);
            case "give2" -> mini.keySet().stream();
            case "start3", "give5" -> rarities.keySet().stream();
            case "give3" -> Bukkit.getOnlinePlayers().stream().map(Player::getName);
            default -> Stream.empty();
        };
        return options.filter(x -> x.toLowerCase(Locale.ROOT).startsWith(last)).toList();
    }

    // ------------------------------------------------------------ what players do

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent e) {
        Block block = e.getClickedBlock();
        if (block == null || e.getAction() == Action.PHYSICAL) return;
        for (Event on : Stream.concat(Stream.ofNullable(running), small.stream()).toList())
            if (e.getHand() == EquipmentSlot.HAND ? on.use(e.getPlayer(), block, e.getAction() == Action.RIGHT_CLICK_BLOCK) : on.hoards.containsKey(block.getLocation())) {
                e.setCancelled(true);
                return;
            }
    }

    /** Protection has spoken by now: an item that may not be used here does nothing. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCall(PlayerInteractEvent e) {
        ItemStack item = e.getItem();
        if (item != null && e.getAction().isRightClick() && item.getPersistentDataContainer().has(Frost.PRESENT)) {
            e.setCancelled(true);
            Frost.unwrap(this, e.getPlayer(), item);
            return;
        }
        if (item == null || !item.getPersistentDataContainer().has(called)) return;
        boolean may = e.getAction() == Action.RIGHT_CLICK_BLOCK && e.useItemInHand() != org.bukkit.event.Event.Result.DENY;
        e.setCancelled(true);
        if (may && e.getClickedBlock() != null) call(e.getPlayer(), item, e.getClickedBlock().getRelative(e.getBlockFace()));
    }

    private Event of(LivingEntity mob) {
        return Stream.concat(Stream.ofNullable(running), small.stream()).filter(e -> e.foes.containsKey(mob.getUniqueId())).findFirst().orElse(null);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof LivingEntity mob) || mob instanceof Player || of(mob) == null) return;
        getServer().getScheduler().runTask(this, () -> {
            Event on = of(mob);
            if (on != null && !mob.isDead()) on.label(mob);
        });
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        Event on = of(e.getEntity());
        if (on == null) return;
        e.getDrops().clear();
        on.foes.remove(e.getEntity().getUniqueId());
        on.died(e.getEntity(), e.getEntity().getKiller());
    }

    /** Protected land around an event must not keep its own monsters away. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawn(CreatureSpawnEvent e) {
        if (e.isCancelled() && e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.CUSTOM && !e.getEntity().isPersistent()) e.setCancelled(false);
    }

    private boolean isGate(Location at) {
        return main.containsKey("adrez") && at.getWorld().getName().equals(main.get("adrez").getString("Generator.world-spawn"));
    }

    /** The portal at spawn leads only to the massacre, and at once. */
    @EventHandler
    public void onGate(EntityPortalEnterEvent e) {
        if (!(e.getEntity() instanceof Player p) || p.getPortalCooldown() > 0 || !isGate(e.getLocation())) return;
        p.setPortalCooldown(40);
        if (running instanceof Massacre m && m.isOpen()) {
            m.enter(p);
            return;
        }
        YamlConfiguration c = main.get("adrez");
        if (running instanceof Massacre) Text.send(p, c.getString("Cant-tp-message"));
        else c.getStringList("Event-not-active").forEach(line -> Text.send(p, line));
        p.setVelocity(p.getLocation().getDirection().setY(0).normalize().multiply(-0.8).setY(0.3)); // out of the portal
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPortal(PlayerPortalEvent e) {
        if (isGate(e.getFrom())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onLeave(PlayerCommandPreprocessEvent e) {
        if (running instanceof Massacre m && m.blocks(e.getPlayer(), e.getMessage().split(" ", 2)[0].toLowerCase(Locale.ROOT)) && !e.getPlayer().hasPermission("lunarix.admin")) {
            e.setCancelled(true);
            Text.send(e.getPlayer(), getConfig().getString("massacre-no-commands"));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (main.containsKey("adrez") && !(running instanceof Massacre)) Massacre.evict(this, e.getPlayer(), main.get("adrez"));
    }

    /** %lunarixevents_name%, _next%, _status_&lt;event&gt; (active while its chests are open), and what the vote menu shows. */
    private final class Placeholders extends PlaceholderExpansion {
        @Override public String getIdentifier() { return "lunarixevents"; }
        @Override public String getAuthor() { return "LunarixWorld"; }
        @Override public String getVersion() { return getPluginMeta().getVersion(); }
        @Override public boolean persist() { return true; }

        @Override
        public String onRequest(OfflinePlayer who, String key) {
            String[] k = key.split("_", 2);
            String id = k.length > 1 ? k[1] : "";
            Player p = who instanceof Player player ? player : null;
            return switch (k[0]) {
                case "name" -> running == null ? "—" : running.name();
                case "next" -> untilNext();
                case "status" -> running != null && running.id.equals(id) && running.stage == Event.Stage.ACTIVATED ? "active" : "waiting";
                case "votetimer" -> vote == null ? "—" : String.valueOf(vote.left);
                case "votes" -> vote == null ? "0" : String.valueOf(vote.count(id));
                case "votestatus" -> p != null && vote != null && vote.chose(p, id) ? getConfig().getString("vote.voted-yes") : available(id) ? "" : getConfig().getString("vote.closed");
                case "votecolor" -> getConfig().getString(p != null && vote != null && vote.chose(p, id) ? "vote.color-yes" : "vote.color-no");
                default -> null;
            };
        }
    }
}
