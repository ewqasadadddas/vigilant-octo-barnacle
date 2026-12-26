package one.lunarix.core;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

/** Items described in configs. */
public final class Items {
    private Items() {}

    /** "stone", "basehead-<texture>" or a full item string such as "diamond_sword[enchantments={sharpness:5}]". */
    public static ItemStack parse(String text) {
        try {
            if (text.startsWith("basehead-")) return head(text.substring(9));
            Material plain = Material.matchMaterial(text);
            return plain != null && plain.isItem() ? ItemStack.of(plain) : Bukkit.getItemFactory().createItemStack(text);
        } catch (IllegalArgumentException e) {
            Bukkit.getLogger().warning("[Lunarix] Не могу разобрать предмет: " + text + " (" + e.getMessage() + ")");
            return ItemStack.of(Material.BARRIER);
        }
    }

    public static ItemStack head(String texture) {
        ItemStack head = ItemStack.of(Material.PLAYER_HEAD);
        PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(texture.getBytes(StandardCharsets.UTF_8)));
        profile.setProperty(new ProfileProperty("textures", texture));
        head.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(profile));
        return head;
    }

    /** Keys: material, amount, name or display_name, lore, model_data (number or {floats}), glow, all_flags. */
    public static ItemStack of(ConfigurationSection s, Player viewer, Object... args) {
        ItemStack item = parse(Text.fill(viewer, s.getString("material", "stone"), args));
        item.setAmount(Math.clamp(s.getInt("amount", 1), 1, 99));
        item.editMeta(meta -> {
            String name = s.getString("name", s.getString("display_name"));
            if (name != null) meta.itemName(Text.item(viewer, name, args));
            if (name != null && meta instanceof SkullMeta) meta.displayName(Text.item(viewer, name, args));
            List<String> lore = lines(s, "lore");
            if (!lore.isEmpty()) meta.lore(lore(viewer, lore, args));
            float model = (float) (s.isConfigurationSection("model_data") ? s.getDouble("model_data.floats") : s.getDouble("model_data"));
            if (model != 0) model(meta, model);
            if (s.getBoolean("glow") || s.getBoolean("enchanted")) meta.setEnchantmentGlintOverride(true);
            if (s.getBoolean("all_flags")) meta.addItemFlags(ItemFlag.values());
        });
        return item;
    }

    /** A value may hold several lines ("\n"); a line that is nothing but an empty value is left out. */
    public static List<Component> lore(Player viewer, List<String> lines, Object... args) {
        List<Component> lore = new ArrayList<>();
        for (String line : lines) {
            String filled = Text.fill(viewer, line, args);
            if (filled.isEmpty() && !line.isEmpty()) continue;
            for (String part : filled.split("\n", -1)) lore.add(Text.upright(Text.of(part)));
        }
        return lore;
    }

    public static void model(ItemMeta meta, float value) {
        var data = meta.getCustomModelDataComponent();
        data.setFloats(List.of(value));
        meta.setCustomModelDataComponent(data);
    }

    /** A list, or a single line where a list is expected. */
    public static List<String> lines(ConfigurationSection s, String key) {
        return s.isString(key) ? List.of(s.getString(key, "").split("\n")) : s.getStringList(key);
    }

    /** "0-9,17,18" to slot numbers. */
    public static List<Integer> slots(String text) {
        List<Integer> slots = new ArrayList<>();
        for (String part : text.split("\\s*,\\s*")) {
            if (part.isEmpty()) continue;
            String[] ends = part.split("-");
            for (int i = Integer.parseInt(ends[0]); i <= Integer.parseInt(ends[ends.length - 1]); i++) slots.add(i);
        }
        return slots;
    }

    /** Gives the item, dropping at the feet what does not fit. */
    public static void give(Player player, ItemStack item) {
        player.getInventory().addItem(item).values().forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
    }
}
