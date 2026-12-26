package one.lunarix.regions;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import eu.decentsoftware.holograms.api.DHAPI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import one.lunarix.core.Items;
import one.lunarix.core.LunarixCore;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

/** Regions made by placing a block, as on FunTime: /ps, holograms over the blocks, borders, invitations, raid alerts. */
public final class LunarixRegions extends JavaPlugin implements Listener {
    private record Invite(int claim, UUID from, long until) {}

    private final Map<UUID, List<Invite>> invites = new HashMap<>();
    private final Map<UUID, Claim> inside = new HashMap<>();
    private final Map<UUID, Long> showUntil = new HashMap<>(), alertedUntil = new HashMap<>();
    private final Set<UUID> placing = new HashSet<>(), quiet = new HashSet<>(); // off: placing makes no region / no raid alerts
    private Claims claims;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        claims = new Claims(this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTask(this, () -> claims.all().forEach(this::hologram));
        getServer().getScheduler().runTaskTimer(this, this::borders, 20, 10);
    }

    @Override
    public void onDisable() {
        claims.all().forEach(c -> DHAPI.removeHologram(c.regionId()));
    }

    private void say(CommandSender to, String key, Object... args) {
        for (String line : Items.lines(getConfig().getConfigurationSection("messages"), key)) Text.send(to, line, args);
    }

    private Object[] about(Claim c) {
        ProtectedRegion region = claims.region(c);
        String members = region == null ? "" : region.getMembers().getUniqueIds().stream().map(id -> Bukkit.getOfflinePlayer(id).getName()).filter(n -> n != null).sorted().collect(Collectors.joining(", "));
        return new Object[] {"id", c.id, "name", c.name, "owner", c.ownerName, "size", c.size(), "location", c.x + " " + c.y + " " + c.z, "members", members.isEmpty() ? "нет" : members};
    }

    private void hologram(Claim c) {
        if (c.world() == null) return;
        List<String> lines = getConfig().getStringList("hologram.lines").stream().map(l -> Text.fill(null, l, about(c))).toList();
        if (lines.isEmpty()) return;
        DHAPI.removeHologram(c.regionId());
        DHAPI.createHologram(c.regionId(), c.location().add(0.5, getConfig().getDouble("hologram.height"), 0.5), false, lines).setDisplayRange(getConfig().getInt("hologram.range"));
    }

    private void remove(Claim c) {
        claims.delete(c);
        DHAPI.removeHologram(c.regionId());
        inside.values().remove(c);
    }

    // ------------------------------------------------------------ making and losing regions

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        Block block = e.getBlockPlaced();
        int radius = getConfig().getInt("blocks." + block.getType().name());
        if (radius == 0 || placing.contains(p.getUniqueId()) || getConfig().getStringList("blocked-worlds").contains(block.getWorld().getName())) return;
        int limit = getConfig().getInt("limits." + LunarixCore.rank(p), getConfig().getInt("limits.default"));
        int height = getConfig().getInt("heights." + block.getWorld().getName(), 320);
        String problem = claims.of(p.getUniqueId()).size() >= limit ? "regionLimit" : block.getY() > height ? "heightLimit" : claims.obstacle(p, block.getLocation(), radius);
        if (problem != null) {
            e.setCancelled(true);
            say(p, problem, "limit", problem.equals("regionLimit") ? limit : getConfig().getInt("max-overlapping"), "height", height);
            return;
        }
        Claim c = claims.create(p, block.getLocation(), block.getType(), radius);
        hologram(c);
        inside.put(p.getUniqueId(), c);
        showUntil.merge(p.getUniqueId(), System.currentTimeMillis() + 5000, Math::max);
        say(p, "regionCreatedSuccessfully", about(c));
    }

    /** The game does not let ordinary players place or break command blocks, so the biggest region block is handled for them. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        Block clicked = e.getClickedBlock();
        Player p = e.getPlayer();
        if (clicked == null || p.getGameMode() != GameMode.SURVIVAL) return;
        Claim c = claims.byBlock(clicked.getLocation());
        if (e.getAction() == Action.LEFT_CLICK_BLOCK && c != null && c.block == Material.CHAIN_COMMAND_BLOCK && p.isSneaking()) {
            if (new BlockBreakEvent(clicked, p).callEvent()) clicked.setType(Material.AIR);
            return;
        }
        ItemStack item = e.getItem();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || item == null || item.getType() != Material.CHAIN_COMMAND_BLOCK || getConfig().getInt("blocks.CHAIN_COMMAND_BLOCK") == 0) return;
        e.setCancelled(true);
        Block at = clicked.isReplaceable() ? clicked : clicked.getRelative(e.getBlockFace());
        if (!at.isReplaceable() || !at.getWorld().getNearbyEntities(BoundingBox.of(at), LivingEntity.class::isInstance).isEmpty()) return;
        BlockState before = at.getState();
        at.setType(Material.CHAIN_COMMAND_BLOCK, false);
        BlockPlaceEvent place = new BlockPlaceEvent(at, before, clicked, item, p, true, e.getHand());
        if (place.callEvent() && place.canBuild()) item.subtract();
        else before.update(true, false);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Claim c = claims.byBlock(e.getBlock().getLocation());
        if (c == null) return;
        if (!c.owner.equals(e.getPlayer().getUniqueId()) && !e.getPlayer().hasPermission("lunarix.admin")) {
            e.setCancelled(true);
            say(e.getPlayer(), "isNotOwner");
            return;
        }
        remove(c);
        if (e.getBlock().getType().name().endsWith("_ORE") || c.block == Material.CHAIN_COMMAND_BLOCK) { // the block itself comes back, not what it is mined for
            e.setDropItems(false);
            e.setExpToDrop(0);
            e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation(), ItemStack.of(c.block));
        }
        say(e.getPlayer(), "regionDeletedSuccessfullyByBreakingBlock", about(c));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        exploded(e.blockList(), e.getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) {
        exploded(e.blockList(), e.getBlock().getLocation());
    }

    private void exploded(List<Block> blocks, Location centre) {
        Claim raided = claims.at(centre);
        for (Block b : blocks) {
            Claim c = claims.byBlock(b.getLocation());
            if (c != null) {
                remove(c);
                alert(c, "raidDestroyed", 0);
                return;
            }
            if (raided == null) raided = claims.at(b.getLocation());
        }
        if (raided != null) alert(raided, "raidAlert", 30);
    }

    private void alert(Claim c, String key, int pause) {
        Player owner = Bukkit.getPlayer(c.owner);
        long now = System.currentTimeMillis();
        if (owner == null || quiet.contains(c.owner) || pause > 0 && alertedUntil.getOrDefault(c.owner, 0L) > now) return;
        alertedUntil.put(c.owner, now + pause * 1000L);
        say(owner, key, about(c));
    }

    @EventHandler(ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent e) {
        if (e.getBlocks().stream().anyMatch(b -> claims.byBlock(b.getLocation()) != null)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent e) {
        if (e.getBlocks().stream().anyMatch(b -> claims.byBlock(b.getLocation()) != null)) e.setCancelled(true);
    }

    // ------------------------------------------------------------ borders and strangers

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!e.hasChangedBlock()) return;
        Player p = e.getPlayer();
        Claim now = claims.at(e.getTo()), before = now == null ? inside.remove(p.getUniqueId()) : inside.put(p.getUniqueId(), now);
        if (now == before) return;
        if (now != null && !claims.belongs(p, now)) p.sendActionBar(Text.of(p, getConfig().getString("messages.enter", ""), about(now)));
        else if (now == null && !claims.belongs(p, before)) p.sendActionBar(Text.of(p, getConfig().getString("messages.leave", ""), about(before)));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        inside.remove(e.getPlayer().getUniqueId());
        showUntil.remove(e.getPlayer().getUniqueId());
        invites.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler(ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String label = e.getMessage().substring(1).split("\\s+")[0].toLowerCase(Locale.ROOT);
        Claim c = getConfig().getStringList("blocked-commands").contains(label.substring(label.indexOf(':') + 1)) ? claims.at(e.getPlayer().getLocation()) : null;
        if (c == null || claims.belongs(e.getPlayer(), c) || e.getPlayer().hasPermission("lunarix.admin")) return;
        e.setCancelled(true);
        say(e.getPlayer(), "blockedCommand");
    }

    /** Shows the borders to those who asked with /ps show and the outline of a future region to those who hold its block. */
    private void borders() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (showUntil.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis())
                for (Claim c : claims.all())
                    if (c.world.equals(p.getWorld().getName()) && p.getLocation().distanceSquared(c.location()) < Math.pow(c.radius + 32, 2)) edges(p, c.location(), c.radius, claims.belongs(p, c) ? Color.LIME : Color.RED);
            int radius = getConfig().getInt("blocks." + p.getInventory().getItemInMainHand().getType().name());
            if (radius == 0 || placing.contains(p.getUniqueId()) || getConfig().getStringList("blocked-worlds").contains(p.getWorld().getName())) continue;
            Block target = p.getTargetBlockExact(6);
            BlockFace face = target == null ? null : p.getTargetBlockFace(6);
            if (face != null) edges(p, target.getRelative(face).getLocation(), radius, claims.obstacle(p, target.getRelative(face).getLocation(), radius) == null ? Color.LIME : Color.RED);
        }
    }

    private static void edges(Player p, Location centre, int radius, Color colour) {
        double low = -radius, high = radius + 1, step = radius > 8 ? 1 : 0.5;
        Particle.DustOptions dust = new Particle.DustOptions(colour, 1);
        List<double[]> points = new ArrayList<>();
        for (double t = low; t <= high; t += step)
            for (double a : new double[] {low, high})
                for (double b : new double[] {low, high}) {
                    points.add(new double[] {t, a, b});
                    points.add(new double[] {a, t, b});
                    points.add(new double[] {a, b, t});
                }
        for (double[] d : points) p.spawnParticle(Particle.DUST, centre.getX() + d[0], centre.getY() + d[1], centre.getZ() + d[2], 1, dust);
    }

    // ------------------------------------------------------------ /ps

    /** The claim by number, or the one the player stands in or looks at. */
    private Claim pick(Player p, String number) {
        if (number != null && number.matches("#?\\d{1,8}")) return claims.get(Integer.parseInt(number.replace("#", "")));
        Block target = p.getTargetBlockExact(5);
        Claim looked = target == null ? null : claims.byBlock(target.getLocation());
        return looked != null ? looked : claims.at(p.getLocation());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        if (action.equals("reload") && sender.hasPermission("lunarix.admin")) {
            reloadConfig();
            claims.all().forEach(this::hologram);
            say(sender, "reloaded");
            return true;
        }
        if (!(sender instanceof Player p)) return false;
        UUID id = p.getUniqueId();
        String second = args.length > 1 ? args[1] : null, third = args.length > 2 ? args[2] : null;
        switch (action) {
            case "add", "invite" -> owned(p, third, c -> {
                Player other = second == null ? null : Bukkit.getPlayerExact(second);
                ProtectedRegion region = claims.region(c);
                List<Invite> sent = other == null ? List.of() : invites.computeIfAbsent(other.getUniqueId(), k -> new ArrayList<>());
                sent.removeIf(i -> i.until < System.currentTimeMillis());
                if (second == null) say(p, "enterPlayerName");
                else if (other == null) say(p, "playerNotFound");
                else if (other == p) say(p, "memberAddedYourSelf");
                else if (region.getMembers().contains(other.getUniqueId())) say(p, "memberExists");
                else if (region.getMembers().size() >= getConfig().getInt("members-limit")) say(p, "membersLimit", "limit", getConfig().getInt("members-limit"));
                else if (sent.stream().anyMatch(i -> i.claim == c.id)) say(p, "inviteExists");
                else {
                    sent.add(new Invite(c.id, id, System.currentTimeMillis() + getConfig().getLong("invite-seconds") * 1000));
                    say(p, "inviteSent", "player", other.getName());
                    say(other, "inviteReceived", "player", p.getName(), "name", c.name);
                }
            });
            case "rem", "remove", "kick" -> owned(p, third, c -> {
                ProtectedRegion region = claims.region(c);
                UUID other = second == null ? null : region.getMembers().getUniqueIds().stream().filter(m -> second.equalsIgnoreCase(Bukkit.getOfflinePlayer(m).getName())).findFirst().orElse(null);
                if (other == null) {
                    say(p, second == null ? "enterPlayerName" : "memberNotFound");
                    return;
                }
                region.getMembers().removePlayer(other);
                say(p, "memberRemoved", "player", second);
            });
            case "accept", "deny" -> {
                List<Invite> mine = invites.getOrDefault(id, new ArrayList<>());
                Player from = second == null ? null : Bukkit.getPlayerExact(second);
                Invite invite = mine.stream().filter(i -> i.until > System.currentTimeMillis() && (second == null || from != null && i.from.equals(from.getUniqueId()))).findFirst().orElse(null);
                Claim c = invite == null ? null : claims.get(invite.claim);
                if (c == null) {
                    say(p, "inviteNotFound");
                    return true;
                }
                mine.remove(invite);
                boolean yes = action.equals("accept");
                if (yes) claims.region(c).getMembers().addPlayer(id);
                say(p, yes ? "inviteAccepted" : "inviteDenied", "player", c.ownerName);
                Player owner = Bukkit.getPlayer(c.owner);
                if (owner != null) say(owner, yes ? "inviteAcceptedOwner" : "inviteDeniedOwner", "player", p.getName());
            }
            case "info" -> {
                Claim c = pick(p, second);
                if (c == null) say(p, second == null ? "lookAtRegion" : "regionNotFound");
                else say(p, "infoRegion", about(c));
            }
            case "list" -> {
                List<Claim> mine = claims.of(id);
                if (mine.isEmpty()) say(p, "regionsNotFound");
                mine.forEach(c -> say(p, "regionList", about(c)));
            }
            case "delete" -> owned(p, second, c -> {
                Location at = c.location();
                remove(c);
                if (at.getWorld() != null && at.getBlock().getType() == c.block) {
                    at.getBlock().setType(Material.AIR);
                    Items.give(p, ItemStack.of(c.block));
                }
                say(p, "regionDeletedSuccessfully", about(c));
            });
            case "rename" -> owned(p, third == null ? null : second, c -> {
                String name = third == null ? second : String.join(" ", List.of(args).subList(2, args.length));
                int min = getConfig().getInt("name-length.min"), max = getConfig().getInt("name-length.max");
                if (name == null) say(p, "enterRegionName");
                else if (name.length() < min || name.length() > max || !name.matches("[\\p{L}\\d _-]+")) say(p, "renameError", "min", min, "max", max);
                else {
                    c.name = name;
                    claims.save();
                    hologram(c);
                    say(p, "renameSuccessfully", "new-name", name);
                }
            });
            case "show" -> {
                boolean on = showUntil.getOrDefault(id, 0L) <= System.currentTimeMillis();
                showUntil.put(id, on ? System.currentTimeMillis() + 60_000 : 0);
                say(p, on ? "showEnabled" : "showDisabled");
            }
            case "toggle" -> say(p, flip(placing, id) ? "toggleDisabled" : "toggleEnabled");
            case "notify" -> say(p, flip(quiet, id) ? "notifyDisabled" : "notifyEnabled");
            default -> say(p, "helpMessage");
        }
        return true;
    }

    private static boolean flip(Set<UUID> set, UUID id) {
        return set.add(id) || !set.remove(id);
    }

    private void owned(Player p, String number, java.util.function.Consumer<Claim> then) {
        Claim c = pick(p, number);
        if (c == null) say(p, number == null ? "lookAtRegion" : "regionNotFound");
        else if (!c.owner.equals(p.getUniqueId()) && !p.hasPermission("lunarix.admin")) say(p, "isNotOwner");
        else then.accept(c);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) return List.of("add", "rem", "info", "list", "delete", "rename", "show", "accept", "deny", "toggle", "notify").stream().filter(a -> a.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        return args.length == 2 && args[0].matches("add|rem|accept|deny") ? null : List.of();
    }
}
