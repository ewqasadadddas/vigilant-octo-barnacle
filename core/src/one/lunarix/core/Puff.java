package one.lunarix.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/** A particle line: NAME [count] [offset=x,y,z] [speed=n] [at=x,y,z] [y=n] [color=RRGGBB] [size=n] [block=…] [item=…]. */
public record Puff(Particle particle, int count, Vector offset, double speed, Vector at, Object data) {
    private static final Puff NONE = new Puff(null, 0, new Vector(), 0, new Vector(), null);
    /** Names from before 1.20.5 that the old configs still use. */
    private static final Map<String, String> RENAMED = Map.of("SPELL_WITCH", "WITCH", "BLOCK_CRACK", "BLOCK", "EXPLOSION_HUGE", "EXPLOSION_EMITTER", "ITEM_CRACK", "ITEM", "REDSTONE", "DUST", "SMOKE_LARGE", "LARGE_SMOKE", "WATER_SPLASH", "SPLASH", "SMOKE_NORMAL", "SMOKE", "EXPLOSION_NORMAL", "POOF");

    public static Puff of(String line) {
        if (line == null || line.isBlank() || line.equalsIgnoreCase("NONE")) return NONE;
        String[] parts = line.trim().split("\\s+");
        int count = 1;
        Map<String, String> args = new HashMap<>();
        for (int i = 1; i < parts.length; i++) {
            int eq = parts[i].indexOf('=');
            if (eq > 0) args.put(parts[i].substring(0, eq), parts[i].substring(eq + 1));
            else count = Integer.parseInt(parts[i]);
        }
        String name = parts[0].toUpperCase(Locale.ROOT);
        Particle particle = Particle.valueOf(RENAMED.getOrDefault(name, name));
        Vector at = args.containsKey("at") ? Cue.vector(args.get("at")) : new Vector();
        if (args.containsKey("y")) at.setY(Double.parseDouble(args.get("y").replace("+", "")));
        double spread = args.containsKey("fill") ? Double.parseDouble(args.get("fill")) : 0;
        Vector offset = args.containsKey("offset") ? Cue.vector(args.get("offset")) : new Vector(spread, spread, spread);
        if (args.containsKey("offset-y")) at.setY(Double.parseDouble(args.get("offset-y")));
        Object data = switch (particle) {
            case BLOCK, BLOCK_MARKER, FALLING_DUST, DUST_PILLAR -> Material.matchMaterial(args.getOrDefault("block", "stone")).createBlockData();
            case ITEM -> ItemStack.of(Material.matchMaterial(args.getOrDefault("item", "stone")));
            case DUST -> new Particle.DustOptions(colour(args.getOrDefault("color", "FFFFFF")), Float.parseFloat(args.getOrDefault("size", "1")));
            default -> plain(particle.getDataType());
        };
        return new Puff(particle, count, offset, Double.parseDouble(args.getOrDefault("speed", "0")), at, data);
    }

    /** Some particles insist on extra data since 1.21.9. */
    private static Object plain(Class<?> type) {
        return type == Float.class ? (Object) 1f : type == Color.class ? Color.WHITE : type == Particle.Spell.class ? new Particle.Spell(Color.WHITE, 1) : null;
    }

    public static Color colour(String hex) {
        return Color.fromRGB(Integer.parseInt(hex.replace("#", ""), 16));
    }

    public void show(Location where) {
        if (particle == null) return;
        Location l = where.clone().add(at);
        l.getWorld().spawnParticle(particle, l, count, offset.getX(), offset.getY(), offset.getZ(), speed, data);
    }
}
