package one.lunarix.events;

import java.util.List;
import one.lunarix.core.Cue;
import one.lunarix.core.Items;
import one.lunarix.core.Puff;
import one.lunarix.core.Text;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

/** Father Frost hangs over the snow in his sleigh and throws things and presents down. */
final class Frost extends SiteEvent {
    /** On a present: how good the thing inside is. */
    static final NamespacedKey PRESENT = new NamespacedKey("lunarixevents", "present");
    private final ConfigurationSection s;
    private Location sack;
    private Sign sign;

    Frost(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
        s = c.getConfigurationSection("settings");
    }

    @Override
    void settle() {
        sack = hoards.isEmpty() ? centre.clone().add(0, 10, 0) : hoards.keySet().iterator().next().clone().add(0.5, 1, 0.5);
        hoards.clear(); // nothing to open here: he gives everything away himself
        sign = new Sign(sack.clone().add(0, c.getDouble("Hologram.offset.y"), 0));
    }

    @Override
    void run() {
        if (left % 20 == 0) sign.write(c.getStringList("Hologram.lines." + stage.bar), args());
        if (age % 5 == 0) Puff.of("SNOWFLAKE 12 offset=8,3,5 speed=0.02").show(sack);
        if (stage != Stage.ACTIVATED || age % Math.max(1, (int) (s.getDouble("item.period", 1) * 20)) != 0) return;
        double spread = s.getDouble("item.dispersion", 0.5);
        cue("settings.sound.item").play(sack);
        toss(sack, new Vector(random(-spread, spread), 0.35, random(-spread, spread)), random(0, 99) < c.getInt("Present.chance") ? present() : plugin.loot().one(rarity));
    }

    private ItemStack present() {
        List<String> textures = c.getStringList("Present.textures");
        ItemStack item = Items.head(textures.get(random(0, textures.size() - 1)));
        item.editMeta(meta -> {
            meta.displayName(Text.item(null, c.getString("Present.item.Name", "")));
            meta.lore(Items.lore(null, c.getStringList("Present.item.Lore")));
            meta.getPersistentDataContainer().set(PRESENT, PersistentDataType.STRING, rarity.id());
        });
        return item;
    }

    static void unwrap(LunarixEvents plugin, Player p, ItemStack present) {
        Rarity inside = plugin.rarity(present.getPersistentDataContainer().get(PRESENT, PersistentDataType.STRING));
        present.subtract();
        Items.give(p, plugin.loot().one(inside));
        Cue.of("ENTITY_FIREWORK_ROCKET_TWINKLE 0.8 1.2").play(p.getLocation());
        Puff.of("ITEM 20 offset=0.2,0.2,0.2 speed=0.1 item=red_wool y=1.2").show(p.getLocation());
    }

    @Override
    void clean(boolean now) {
        if (sign != null) sign.remove();
        super.clean(now);
    }
}
