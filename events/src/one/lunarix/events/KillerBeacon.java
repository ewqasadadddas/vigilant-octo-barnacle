package one.lunarix.events;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import one.lunarix.core.Cue;
import one.lunarix.core.Puff;
import one.lunarix.core.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Pays those who stand near it and burns them with rings of fire; at the end its chest opens. */
final class KillerBeacon extends SiteEvent {
    private final ConfigurationSection money, dust;
    private final Map<String, Long> earned = new HashMap<>();
    private Location heart;

    KillerBeacon(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
        money = c.getConfigurationSection("money");
        dust = c.getConfigurationSection("Dust");
    }

    @Override
    void settle() {
        List<Location> marks = site.find(Material.valueOf(dust.getString("block", "BEDROCK")));
        heart = marks.isEmpty() ? centre.clone().add(0, 1, 0) : marks.getFirst();
    }

    @Override
    void run() {
        if (stage == Stage.STARTED && age % (money.getInt("period", 3) * 20) == 0) for (Player p : fighters(centre, money.getDouble("range", 15))) {
            long sum = money.getLong("count");
            if (!plugin.pay(p, sum)) continue;
            earned.merge(p.getName(), sum, Long::sum);
            Text.send(p, money.getString("message"), "money", Text.money(sum));
        }
        if (stage != Stage.STARTED) return;
        // Every period a ring of fire starts at the heart and runs outwards
        int period = dust.getInt("period", 21), n = age % period;
        double radius = dust.getDouble("circle-radius", 1) + n * dust.getDouble("speed", 0.8), high = heart.getY() + dust.getDouble("high");
        if (n == 0 && dust.getBoolean("sound.toggle")) Cue.of(dust.getString("sound.sound")).play(heart);
        if (radius > dust.getDouble("radius", 15)) return;
        Puff flame = Puff.of(dust.getString("particle", "FLAME") + " " + dust.getInt("amount", 1));
        int points = (int) (radius * 5 * dust.getDouble("circle-density", 1));
        for (int i = 0; i < points; i++) {
            double turn = 2 * Math.PI * i / points;
            flame.show(new Location(heart.getWorld(), heart.getX() + Math.cos(turn) * radius, high, heart.getZ() + Math.sin(turn) * radius));
        }
        ConfigurationSection effects = dust.getConfigurationSection("potion-effects");
        for (Player p : fighters(heart, radius + 2)) {
            double away = Math.hypot(p.getX() - heart.getX(), p.getZ() - heart.getZ());
            if (Math.abs(away - radius) > 1 || Math.abs(p.getY() - high) > 4 || effects == null) continue;
            for (String name : effects.getKeys(false)) p.addPotionEffect(new PotionEffect(PotionEffectType.getByName(name), effects.getInt(name + ".duration") * 20, effects.getInt(name + ".amplifier") - 1, false, true));
        }
    }

    @Override
    void open() {
        for (String p : List.of("explosion", "end-rod")) puff("settings.particles.tnt." + p).show(heart);
        Cue.of("ENTITY_GENERIC_EXPLODE 4 0.8").play(heart);
        unlockAll();
        if (earned.isEmpty() || !money.getBoolean("top.enabled")) return;
        List<Map.Entry<String, Long>> top = earned.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(money.getInt("top.limit", 5)).toList();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Text.send(p, money.getString("top.header"));
            for (int i = 0; i < top.size(); i++) Text.send(p, money.getString("top.line"), "place", i + 1, "player", top.get(i).getKey(), "money", Text.money(top.get(i).getValue()));
        }
    }
}
