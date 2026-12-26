package one.lunarix.events;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import one.lunarix.core.Items;
import one.lunarix.stash.LunarixStash;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

/** loot.yml: what events give, with a chance for every rarity. */
final class Loot {
    private record Entry(ItemStack item, int[] chances) {}

    private final List<String> rarities;
    private final List<Entry> entries = new ArrayList<>();

    Loot(LunarixEvents plugin, YamlConfiguration yaml) {
        rarities = yaml.getStringList("rarities");
        for (Map<?, ?> m : yaml.getMapList("items")) {
            ItemStack item = parse(plugin, m.get("item").toString());
            if (item != null) entries.add(new Entry(item, Arrays.stream(m.get("chances").toString().split(",")).mapToInt(Integer::parseInt).toArray()));
        }
    }

    /** "type amount", "silver amount", "mini id" or "saved base64 of an item". */
    private static ItemStack parse(LunarixEvents plugin, String text) {
        String[] parts = text.split(" ", 2);
        return switch (parts[0]) {
            case "saved" -> ItemStack.deserializeBytes(Base64.getDecoder().decode(parts[1]));
            case "silver" -> plugin.getServer().getPluginManager().isPluginEnabled("LunarixStash") ? LunarixStash.silver(Integer.parseInt(parts[1])) : null;
            case "mini" -> plugin.mini(parts[1], plugin.rarity("default"));
            default -> Items.parse(parts[0]).asQuantity(Integer.parseInt(parts[1]));
        };
    }

    /** Different items, the likelier ones first in line. */
    List<ItemStack> pick(Rarity rarity, int amount) {
        int column = Math.max(0, rarities.indexOf(rarity.id()));
        ThreadLocalRandom random = ThreadLocalRandom.current();
        // The smallest of -ln(u)/weight are a weighted draw without repeats
        return entries.stream().filter(e -> e.chances[column] > 0).map(e -> Map.entry(-Math.log(1 - random.nextDouble()) / e.chances[column], e.item)).sorted(Map.Entry.comparingByKey()).limit(amount).map(e -> e.getValue().clone()).toList();
    }

    ItemStack one(Rarity rarity) {
        return pick(rarity, 1).getFirst();
    }
}
