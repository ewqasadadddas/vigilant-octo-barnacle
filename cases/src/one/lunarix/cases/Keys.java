package one.lunarix.cases;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;

/** Cases that belong to players, one file per player. An entry is one case with the time it was given and the time it expires. */
final class Keys {
    record Key(String crate, long issued, long until) {}

    private final LunarixCases plugin;
    private final File folder;
    private final Map<UUID, List<Key>> loaded = new HashMap<>();

    Keys(LunarixCases plugin) {
        this.plugin = plugin;
        folder = new File(plugin.getDataFolder(), "players");
    }

    private File file(UUID player) {
        return new File(folder, player + ".yml");
    }

    /** Live entries, oldest first. The list must not be changed by the caller. */
    List<Key> of(UUID player) {
        List<Key> keys = loaded.computeIfAbsent(player, id -> {
            List<Key> read = new ArrayList<>();
            for (String line : YamlConfiguration.loadConfiguration(file(id)).getStringList("keys")) {
                String[] v = line.split(" ");
                read.add(new Key(v[0], Long.parseLong(v[1]), Long.parseLong(v[2])));
            }
            return read;
        });
        long now = System.currentTimeMillis();
        if (keys.removeIf(k -> k.until < now)) save(player);
        return keys;
    }

    void add(UUID player, String crate, int amount, long life) {
        long now = System.currentTimeMillis();
        for (int i = 0; i < amount; i++) of(player).add(new Key(crate, now, now + life));
        save(player);
    }

    boolean take(UUID player, Key key) {
        boolean had = of(player).remove(key);
        if (had) save(player);
        return had;
    }

    int take(UUID player, String crate, int amount) {
        int left = amount;
        for (Key k : List.copyOf(of(player))) if (left > 0 && k.crate.equals(crate) && of(player).remove(k)) left--;
        save(player);
        return amount - left;
    }

    void unload(UUID player) {
        loaded.remove(player);
    }

    private void save(UUID player) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("keys", loaded.get(player).stream().map(k -> k.crate + " " + k.issued + " " + k.until).toList());
        try {
            yaml.save(file(player));
        } catch (IOException e) {
            plugin.getSLF4JLogger().warn("Не сохранились кейсы {}", player, e);
        }
    }
}
