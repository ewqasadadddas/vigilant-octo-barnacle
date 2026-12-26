package one.lunarix.core;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** A sound line: NAME [CATEGORY] [volume] [pitch or low-high] [at=x,y,z]. "NONE" and an empty line are silent. */
public record Cue(Sound sound, SoundCategory category, float volume, float low, float high, Vector at) {
    private static final Cue SILENT = new Cue(null, SoundCategory.MASTER, 0, 1, 1, new Vector());

    @SuppressWarnings("removal")
    public static Cue of(String line) {
        if (line == null || line.isBlank() || line.equalsIgnoreCase("NONE")) return SILENT;
        String[] parts = line.trim().split("\\s+");
        Sound sound;
        try {
            sound = parts[0].indexOf('.') < 0 ? Sound.valueOf(parts[0].toUpperCase(Locale.ROOT)) : Registry.SOUNDS.get(NamespacedKey.fromString(parts[0].toLowerCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            sound = null; // renamed or removed in this version
        }
        SoundCategory category = SoundCategory.MASTER;
        float[] numbers = {1, 1, 1};
        Vector at = new Vector();
        int n = 0;
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].startsWith("at=")) at = parts[i].contains(",") ? vector(parts[i].substring(3)) : new Vector();
            else if (Character.isLetter(parts[i].charAt(0))) category = SoundCategory.valueOf(parts[i]);
            else if (n++ == 0) numbers[0] = Float.parseFloat(parts[i]);
            else {
                String[] range = parts[i].split("-");
                numbers[1] = Float.parseFloat(range[0]);
                numbers[2] = Float.parseFloat(range[range.length - 1]);
            }
        }
        return new Cue(sound, category, numbers[0], numbers[1], numbers[2], at);
    }

    static Vector vector(String text) {
        String[] v = text.split(",");
        return new Vector(Double.parseDouble(v[0]), Double.parseDouble(v[1]), Double.parseDouble(v[2]));
    }

    private float pitch() {
        return high > low ? ThreadLocalRandom.current().nextFloat(low, high) : low;
    }

    public void play(Location where) {
        if (sound != null) where.getWorld().playSound(where.clone().add(at), sound, category, volume, pitch());
    }

    /** Only this player hears it. */
    public void play(Player player) {
        if (sound != null) player.playSound(player.getLocation(), sound, category, volume, pitch());
    }
}
