package one.lunarix.stash;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;

/**
 * What lies in every stash (loot.yml). The items came from a build as serialized Java objects ("contents"): they are read once with
 * everything but plain maps, strings and numbers forbidden, and rewritten in Paper's own format ("items").
 */
final class Loot {
    private static final ObjectInputFilter PLAIN = ObjectInputFilter.Config.createFilter("org.bukkit.util.io.Wrapper;org.bukkit.inventory.ItemStack;org.bukkit.craftbukkit.inventory.CraftItemStack;com.google.common.collect.ImmutableMap*;com.google.common.collect.RegularImmutableMap;java.util.LinkedHashMap;java.util.HashMap;java.util.Map*;java.util.ArrayList;"
        + "java.lang.Number;java.lang.Integer;java.lang.Boolean;java.lang.String;java.lang.Object;!*");
    private final LunarixStash plugin;
    private final File file;
    private final YamlConfiguration yaml;

    Loot(LunarixStash plugin, File file) {
        this.plugin = plugin;
        this.file = file;
        if (!file.exists() && plugin.getResource("loot.yml") != null) plugin.saveResource("loot.yml", false);
        yaml = YamlConfiguration.loadConfiguration(file);
        boolean changed = false;
        for (String id : yaml.getKeys(false)) {
            String old = yaml.getString(id + ".contents");
            if (old == null) continue;
            try {
                yaml.set(id + ".items", encode(decode(old)));
                yaml.set(id + ".contents", null);
                changed = true;
            } catch (IOException | ClassNotFoundException e) {
                plugin.getSLF4JLogger().warn("Содержимое тайника {} не читается", id, e);
            }
        }
        if (changed) plugin.save(yaml, file);
    }

    private static List<ItemStack> decode(String base64) throws IOException, ClassNotFoundException {
        List<ItemStack> items = new ArrayList<>();
        try (BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(Base64.getMimeDecoder().decode(base64)))) {
            in.setObjectInputFilter(PLAIN);
            for (int left = in.readInt(); left > 0; left--) if (in.readObject() instanceof ItemStack item && !item.isEmpty()) items.add(item);
        }
        return items;
    }

    private static String encode(Collection<ItemStack> items) {
        return Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(items));
    }

    List<ItemStack> of(String id) {
        String items = yaml.getString(id + ".items");
        return items == null ? List.of() : List.of(ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(items)));
    }

    List<String> description(String id) {
        return yaml.getStringList(id + ".description");
    }

    void set(String id, Collection<ItemStack> items) {
        yaml.set(id + ".items", encode(items));
        plugin.save(yaml, file);
    }
}
