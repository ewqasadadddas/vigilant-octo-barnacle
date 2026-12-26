package one.lunarix.teleport;

import com.earth2me.essentials.Essentials;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import one.lunarix.core.Cue;
import one.lunarix.core.LunarixCore;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Replaces the plain EssentialsX delay with a boss bar countdown and adds the random teleport ({@link RandomTeleport}). */
public final class LunarixTeleport extends JavaPlugin implements Listener {
    private final Map<UUID, Countdown> running = new HashMap<>();
    private Essentials essentials;
    private RandomTeleport rtp;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        essentials = getServer().getPluginManager().getPlugin("Essentials") instanceof Essentials e ? e : null;
        rtp = new RandomTeleport(this);
        LunarixCore.countdowns(this::countdown);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTask(this, rtp::prepare);
    }

    @Override
    public void onDisable() {
        List.copyOf(running.values()).forEach(Countdown::stop);
    }

    void say(CommandSender to, String key, Object... args) {
        Text.send(to, getConfig().getString("messages." + key), args);
    }

    // Commands of other plugins wait here first; nobody else may have cancelled them.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player player = e.getPlayer();
        String[] words = e.getMessage().substring(1).trim().split("\\s+", 3);
        if (!teleports(player, words)) return;
        e.setCancelled(true);
        String command = e.getMessage().substring(1);
        countdown(player, () -> player.performCommand(command));
    }

    private void countdown(Player player, Runnable teleport) {
        Countdown before = running.get(player.getUniqueId());
        if (before != null) before.stop();
        int seconds = getConfig().getInt("countdown.ranks." + LunarixCore.rank(player), getConfig().getInt("countdown.ranks.default"));
        if (seconds <= 0) {
            teleport.run();
            return;
        }
        running.put(player.getUniqueId(), new Countdown(player, seconds, teleport));
        say(player, "delay-start", "delay", seconds);
    }

    /** False for commands that only show a list or an error, so the player does not wait for nothing. */
    private boolean teleports(Player player, String[] words) {
        String label = words[0].toLowerCase(Locale.ROOT);
        label = label.substring(label.indexOf(':') + 1);
        if (getConfig().getStringList("countdown.commands.always").contains(label)) return true;
        boolean home = getConfig().getStringList("countdown.commands.home").contains(label);
        if (!home && !getConfig().getStringList("countdown.commands.warp").contains(label)) return false;
        if (essentials == null) return words.length > 1;
        Collection<String> known = home ? essentials.getUser(player).getHomes() : essentials.getWarps().getList();
        return words.length > 1 ? known.stream().anyMatch(words[1]::equalsIgnoreCase) : home && known.size() == 1;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Entity from = e.getDamager() instanceof Projectile p && p.getShooter() instanceof Entity shooter ? shooter : e.getDamager();
        Countdown countdown = from instanceof Player && from != e.getEntity() ? running.get(e.getEntity().getUniqueId()) : null;
        if (countdown == null) return;
        countdown.stop();
        say(countdown.player, "delay-damage-stop");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Countdown countdown = running.get(e.getPlayer().getUniqueId());
        if (countdown != null) countdown.stop();
        rtp.forget(e.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Countdown countdown = running.get(e.getPlayer().getUniqueId());
        if (countdown != null) countdown.stop();
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getTo().getY() < rtp.pitY() && e.getTo().getWorld().getName().equals(rtp.pitWorld())) rtp.fall(e.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && e.getEntity() instanceof Player p && rtp.soft(p)) e.setCancelled(true);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName()) {
            case "delay-stop" -> {
                Countdown countdown = sender instanceof Player p ? running.get(p.getUniqueId()) : null;
                if (countdown != null) countdown.stop();
                say(sender, countdown != null ? "delay-stop" : "not-teleporting");
            }
            case "rtp" -> {
                if (args.length == 1 && args[0].equals("reload") && sender.hasPermission("lunarix.admin")) {
                    reloadConfig();
                    say(sender, "reloaded");
                } else if (!(sender instanceof Player p)) say(sender, "usage", "label", "rtpnoaccept <тип> <игрок>");
                else if (args.length == 0) getServer().dispatchCommand(getServer().getConsoleSender(), getConfig().getString("rtp.menu", "").replace("{player}", p.getName()));
                else rtp.request(p, args[0].toLowerCase(Locale.ROOT), false);
            }
            default -> { // rtpnoaccept <kind> <player>: from the menu, where the price was already shown
                Player target = args.length == 2 ? Bukkit.getPlayerExact(args[1]) : null;
                if (target == null) return false;
                rtp.request(target, args[0], true);
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && !command.getName().equals("delay-stop")) return rtp.kinds().stream().filter(k -> k.startsWith(args[0])).toList();
        return args.length == 2 ? null : List.of();
    }

    private final class Countdown extends BukkitRunnable {
        private final Player player;
        private final Runnable teleport;
        private final int total;
        private final BossBar bar;
        private int left;

        Countdown(Player player, int seconds, Runnable teleport) {
            this.player = player;
            this.teleport = teleport;
            total = left = seconds * 20;
            bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.valueOf(getConfig().getString("countdown.colour", "RED")), BossBar.Overlay.PROGRESS);
            player.showBossBar(bar);
            runTaskTimer(LunarixTeleport.this, 0, 2);
        }

        @Override
        public void run() {
            if (left <= 0) {
                stop();
                poof();
                teleport.run();
                getServer().getScheduler().runTaskLater(LunarixTeleport.this, this::poof, 2);
                return;
            }
            int seconds = (left + 19) / 20;
            bar.name(Text.of(player, getConfig().getString("countdown.title", ""), "delay", seconds, "word", Text.plural(seconds, "секунду", "секунды", "секунд")));
            bar.progress((float) left / total);
            left -= 2;
        }

        private void poof() {
            if (!player.isOnline()) return;
            Cue.of(getConfig().getString("countdown.sound")).play(player.getLocation());
            player.getWorld().spawnParticle(Particle.PORTAL, player.getLocation().add(0, 1, 0), 60, 0.3, 0.6, 0.3, 0.4);
        }

        void stop() {
            cancel();
            player.hideBossBar(bar);
            running.remove(player.getUniqueId(), this);
        }
    }

    static Duration seconds(long s) {
        return Duration.ofSeconds(s);
    }
}
