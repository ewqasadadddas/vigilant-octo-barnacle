package one.lunarix.events;

import java.util.List;
import one.lunarix.core.Puff;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Firework;

/** The mystic chest a player has called with a signal fire. */
final class Mystic extends ChestEvent {

    Mystic(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
    }

    @Override
    List<Location> places() {
        return List.of(centre.toBlockLocation());
    }

    @Override
    void open() {
        super.open();
        ConfigurationSection s = c.getConfigurationSection("Firework");
        if (s == null || !s.getBoolean("toggle")) return;
        centre.getWorld().spawn(centre.clone().add(0, s.getDouble("height"), 0), Firework.class, f -> {
            f.setPersistent(false);
            var meta = f.getFireworkMeta();
            meta.setPower(Math.clamp(s.getInt("power"), 0, 4));
            s.getMapList("effects").forEach(e -> meta.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.valueOf(e.get("type").toString())).trail(Boolean.TRUE.equals(e.get("trail"))).flicker(Boolean.TRUE.equals(e.get("flicker")))
                .withColor(colours(e.get("colors"))).withFade(colours(e.get("fade"))).build()));
            f.setFireworkMeta(meta);
        });
    }

    private static List<Color> colours(Object names) {
        return names instanceof List<?> list ? list.stream().map(x -> Puff.colour(x.toString())).toList() : List.of();
    }
}
