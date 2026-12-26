package one.lunarix.stash;

import eu.decentsoftware.holograms.api.DHAPI;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import one.lunarix.core.Cue;
import one.lunarix.core.Items;
import one.lunarix.core.Text;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/** One stash block: its hologram and the opening, where items flicker above it slower and slower until one stays. */
final class Stash {
    final String id;
    final Material key;
    private final LunarixStash plugin;
    private final ConfigurationSection config;
    private final Location at;
    private final List<ItemStack> loot;
    private Opening opening;

    Stash(LunarixStash plugin, String id, ConfigurationSection config, List<ItemStack> loot) {
        this.plugin = plugin;
        this.id = id;
        this.config = config;
        this.loot = loot;
        key = Material.matchMaterial(plugin.getConfig().getString("keys." + config.getString("key") + ".material"));
        at = LunarixStash.parse(config.getString("at"));
    }

    boolean isAt(Block b) {
        return at.getWorld() == b.getWorld() && at.getBlockX() == b.getX() && at.getBlockY() == b.getY() && at.getBlockZ() == b.getZ();
    }

    boolean busy() {
        return opening != null;
    }

    boolean empty() {
        return loot.isEmpty();
    }

    List<ItemStack> loot() {
        return loot;
    }

    private String hologramName() {
        return "stash_" + id;
    }

    void hologram() {
        if (at.getWorld() == null) return;
        List<String> lines = plugin.getConfig().getStringList("hologram.lines").stream().map(l -> l.replace("{name}", config.getString("name", id)).replace("{key}", plugin.getConfig().getString("keys." + config.getString("key") + ".name", ""))).toList();
        DHAPI.removeHologram(hologramName());
        DHAPI.createHologram(hologramName(), at.clone().add(0.5, plugin.getConfig().getDouble("hologram.height"), 0.5), false, lines).setDisplayRange(plugin.getConfig().getInt("hologram.range"));
    }

    void open(Player p) {
        opening = new Opening(p, loot.get(ThreadLocalRandom.current().nextInt(loot.size())).clone());
        opening.runTaskTimer(plugin, 1, 1);
    }

    /** The player quit: the prize must reach the inventory before it is saved. */
    void left(Player p) {
        if (opening != null && opening.player == p) opening.finish();
    }

    void close() {
        if (opening != null) opening.finish();
        LunarixStash.removeHologram(hologramName());
    }

    private final class Opening extends BukkitRunnable {
        final Player player;
        private final ItemStack prize;
        private final ItemDisplay item;
        private final TextDisplay name;
        private int tick, next, pause = 2;
        private boolean given;

        Opening(Player player, ItemStack prize) {
            this.player = player;
            this.prize = prize;
            Location centre = at.clone().add(0.5, 1.55, 0.5);
            item = centre.getWorld().spawn(centre, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.VERTICAL);
                d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.65f), new AxisAngle4f()));
            });
            name = centre.getWorld().spawn(centre.clone().add(0, 0.45, 0), TextDisplay.class, d -> {
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.CENTER);
                d.setBackgroundColor(Color.fromARGB(0));
                d.setShadowed(true);
            });
            Cue.of("BLOCK_VAULT_INSERT_ITEM BLOCKS 1 1").play(centre);
        }

        @Override
        public void run() {
            if (++tick < next) return;
            if (pause < 14) {
                show(loot.get(ThreadLocalRandom.current().nextInt(loot.size())));
                Cue.of("UI_BUTTON_CLICK BLOCKS 0.4 1.6").play(at);
                pause += pause / 4 + (tick % 3 == 0 ? 1 : 0);
                next = tick + pause;
            } else if (!given) {
                show(prize);
                give();
                at.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, item.getLocation(), 40, 0.2, 0.2, 0.2, 0.25);
                Cue.of("BLOCK_VAULT_OPEN_SHUTTER BLOCKS 1 1").play(at);
                Cue.of("ENTITY_PLAYER_LEVELUP BLOCKS 0.7 1.4").play(at);
                next = tick + 50;
            } else finish();
        }

        private void show(ItemStack shown) {
            item.setItemStack(shown);
            name.text(label(shown));
        }

        private Component label(ItemStack shown) {
            return shown.effectiveName().append(Text.of(plugin.getConfig().getString("amount", "").replace("{amount}", String.valueOf(shown.getAmount()))));
        }

        private void give() {
            given = true;
            Items.give(player, prize);
            player.sendMessage(Text.of(plugin.getConfig().getString("messages.prize", "")).append(label(prize)));
        }

        void finish() {
            if (!given) give();
            item.remove();
            name.remove();
            cancel();
            opening = null;
        }
    }
}
