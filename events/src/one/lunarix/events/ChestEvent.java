package one.lunarix.events;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import one.lunarix.core.Cue;
import one.lunarix.core.Puff;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Ender chests that open after a while: the death chests on the arena and the mystic chest a player calls. */
class ChestEvent extends Event {
    final List<Location> chests = new ArrayList<>(); // blocks
    private final Map<Location, BlockData> before = new HashMap<>();
    private final List<Sign> signs = new ArrayList<>();

    ChestEvent(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
    }

    /** Where the chests stand this time. */
    List<Location> places() {
        List<String> lines = new ArrayList<>(c.getStringList("Locations"));
        Collections.shuffle(lines);
        int amount = Math.clamp(1 + plugin.getServer().getOnlinePlayers().size() / 15, 1, lines.size()); // more people, more chests
        return lines.stream().limit(amount).map(line -> line.split(";")).map(at -> new Location(plugin.getServer().getWorld(at[0]), Double.parseDouble(at[1]), Double.parseDouble(at[2]), Double.parseDouble(at[3]))).toList();
    }

    @Override
    boolean appear() {
        if (!chests.isEmpty()) return true;
        chests.addAll(places());
        for (Location at : chests) {
            at.getChunk().addPluginChunkTicket(plugin);
            before.put(at, at.getBlock().getBlockData());
            if (at.getBlock().getType() != Material.ENDER_CHEST) at.getBlock().setType(Material.ENDER_CHEST);
            hoards.put(at.toBlockLocation(), null);
            signs.add(new Sign(at.clone().add(c.getDouble("Hologram.offset.x"), c.getDouble("Hologram.offset.y"), c.getDouble("Hologram.offset.z"))));
        }
        centre = chests.getFirst().clone().add(0.5, 0, 0.5);
        burst("spawn");
        return true;
    }

    @Override
    void run() {
        if (left % 20 == 0) {
            signs.forEach(s -> s.write(c.getStringList("Hologram.lines." + stage.bar), args()));
            if (c.getBoolean("NearEffect.toggle")) for (Location at : chests) for (Player p : fighters(at, c.getDouble("NearEffect.radius")))
                p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, c.getInt("NearEffect.duration") * 20, c.getInt("NearEffect.amplifier"), false, false));
        }
        ConfigurationSection rings = c.getConfigurationSection("settings.particles.underchest");
        if (rings != null && age % Math.max(1, rings.getInt("circle-speed")) == 0) for (Location at : chests) {
            Location middle = at.clone().add(rings.getDouble("offset.x"), rings.getDouble("offset.y") + 0.1, rings.getDouble("offset.z"));
            String kind = rings.isConfigurationSection(stage.bar) ? stage.bar : "started";
            for (String ring : List.of("first", "second")) ring(middle, rings.getDouble("radius"), rings.getConfigurationSection(kind + "." + ring), age / rings.getInt("circle-speed"));
        }
        if (age % 2 == 0) for (Location at : chests) for (String cloud : List.of("smoke", "soul")) puff("settings.particles.aroundchest." + cloud).show(at);
    }

    private void ring(Location middle, double radius, ConfigurationSection s, int step) {
        if (s == null) return;
        Puff puff = puff(s.getCurrentPath());
        int points = s.getInt("points");
        for (int i = 0; i < points; i++) {
            double turn = Math.toRadians(s.getDouble("rotate") * step) + 2 * Math.PI * i / points;
            puff.show(middle.clone().add(Math.cos(turn) * radius, 0, Math.sin(turn) * radius));
        }
    }

    private void burst(String kind) {
        ConfigurationSection parts = c.getConfigurationSection("settings.particles.burst." + kind);
        for (Location at : chests) {
            if (parts != null) parts.getKeys(false).forEach(k -> puff("settings.particles.burst." + kind + "." + k).show(at));
            c.getStringList("settings.sound." + kind).forEach(s -> Cue.of(s).play(at));
        }
    }

    @Override
    void open() {
        chests.forEach(at -> unlock(at.toBlockLocation()));
        burst("activated");
    }

    @Override
    void clean(boolean now) {
        burst("destroy");
        signs.forEach(Sign::remove);
        before.forEach((at, block) -> {
            if (!block.equals(at.getBlock().getBlockData())) at.getBlock().setBlockData(block);
            at.getChunk().removePluginChunkTicket(plugin);
        });
    }
}
