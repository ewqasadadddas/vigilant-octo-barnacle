package one.lunarix.events;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.title.Title;
import one.lunarix.core.Items;
import one.lunarix.core.Puff;
import one.lunarix.core.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** A graveyard: the dead rise from the graves and cursed flowers grow between them, good or bad to pick; in the end the crypt opens. */
final class Cemetery extends SiteEvent {
    private static final List<Material> SOIL = List.of(Material.MYCELIUM, Material.PODZOL, Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.PALE_MOSS_BLOCK);
    private final ConfigurationSection s;
    private final List<Block> beds = new ArrayList<>(), graves = new ArrayList<>(), door = new ArrayList<>();
    private final Set<Block> flowers = new HashSet<>();
    private int grown;

    Cemetery(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
        s = c.getConfigurationSection("Cemetery");
    }

    private List<Block> bare(Material soil) {
        return site.find(soil).stream().map(at -> at.getBlock().getRelative(0, 1, 0)).filter(Block::isEmpty).toList();
    }

    @Override
    void settle() {
        SOIL.forEach(soil -> beds.addAll(bare(soil)));
        Collections.shuffle(beds);
        beds.subList(Math.min(beds.size(), s.getInt("Flowers.Amount", 60)), beds.size()).clear();
        site.find(Material.WITHER_ROSE).forEach(at -> flowers.add(at.getBlock()));
        graves.addAll(bare(Material.SOUL_SOIL));
        // The windows of the crypt look east and west, its door north
        site.find(Material.IRON_BARS).stream().map(Location::getBlock).filter(b -> b.getBlockData() instanceof MultipleFacing f && !f.hasFace(org.bukkit.block.BlockFace.NORTH) && !f.hasFace(org.bukkit.block.BlockFace.SOUTH)).forEach(door::add);
    }

    @Override
    void run() {
        ConfigurationSection f = s.getConfigurationSection("Flowers"), mobs = s.getConfigurationSection("Mobs");
        if (grown < beds.size() && age % Math.max(1, f.getInt("Grow-Step-Ticks")) == 0)
            for (int i = 0; i < f.getInt("Grow-Per-Step") && grown < beds.size(); i++) grow(beds.get(grown++));
        else if (grown == beds.size() && age % s.getInt("Pulse.Period-Ticks", 420) == 0)
            for (Block bed : beds) if (!flowers.contains(bed) && random(0, 99) < s.getInt("Pulse.Regrow-Chance")) grow(bed);
        if (age % mobs.getInt("Period-Ticks", 40) == 0 && foes.size() < mobs.getInt("Max-Alive") && !graves.isEmpty() && !fighters(centre, 40).isEmpty()) rise(mobs);
        if (stage == Stage.ACTIVATED && !door.isEmpty() && age % Math.max(1, s.getInt("Doors.Step-Ticks")) == 0) {
            Block bar = door.removeFirst();
            bar.setType(Material.AIR, false);
            cue("Cemetery.Sound.Door").play(bar.getLocation());
        }
    }

    private void grow(Block bed) {
        if (!bed.isEmpty()) return;
        bed.setType(Material.WITHER_ROSE, false);
        flowers.add(bed);
        Puff.of("SOUL 3 offset=0.2,0.2,0.2 speed=0.01").show(bed.getLocation().add(0.5, 0.3, 0.5));
    }

    private void rise(ConfigurationSection mobs) {
        Location grave = graves.get(random(0, graves.size() - 1)).getLocation().add(0.5, 0, 0.5);
        boolean elite = random(0, 99) < mobs.getInt("Elite-Chance");
        List<String> types = mobs.getStringList("Types");
        String type = elite ? mobs.getString("Elite-Type") : types.get(random(0, types.size() - 1));
        LivingEntity mob = foe(grave, EntityType.valueOf(type), mobs.getDouble(elite ? "Elite-Health" : "Health"), 0, mobs.getString(elite ? "Elite-Name" : "Name"));
        if (elite) mob.getEquipment().setItemInMainHand(ItemStack.of(Material.STONE_SWORD));
        else if (type.equals("SKELETON")) mob.getEquipment().setItemInMainHand(ItemStack.of(Material.BOW));
        cue("Cemetery.Sound.Grave").play(grave);
        cue("Cemetery.Sound.Mob").play(grave);
        Puff.of("BLOCK 40 offset=0.4,0.2,0.4 block=soul_soil").show(grave);
    }

    /** A flower is picked with either button. */
    @Override
    boolean use(Player p, Block block, boolean right) {
        if (!flowers.remove(block)) return super.use(p, block, right);
        block.setType(Material.AIR, false);
        Location at = block.getLocation().add(0.5, 0.3, 0.5);
        if (random(0, 99) < s.getInt("Flowers.Curse-Chance")) {
            for (Map<?, ?> curse : s.getMapList("Flowers.Curses")) p.addPotionEffect(new PotionEffect(PotionEffectType.getByName(curse.get("Effect").toString()), (int) curse.get("Seconds") * 20, (int) curse.get("Level") - 1));
            cue("Cemetery.Sound.Curse").play(p);
            p.showTitle(Title.title(Text.of(s.getString("Flowers.Curse-Title", "")), Text.of(s.getString("Flowers.Curse-Subtitle", ""))));
        } else drop(s.getMapList("Flowers.Drops"), at);
        return true;
    }

    /** Each line of the list has its own chance: REWARD is a thing from the loot of the event, MATERIAL a plain one. */
    private void drop(List<Map<?, ?>> drops, Location at) {
        for (Map<?, ?> d : drops) {
            Object chance = d.containsKey("Chance") ? d.get("Chance") : d.get("Weight");
            if (random(0, 99) >= (int) chance) continue;
            at.getWorld().dropItem(at, d.get("Type").equals("REWARD") ? plugin.loot().one(rarity) : Items.parse(d.get("Material").toString().toLowerCase(Locale.ROOT)).asQuantity(random((int) d.get("Min"), (int) d.get("Max"))));
        }
    }

    @Override
    void died(LivingEntity mob, Player killer) {
        if (killer != null) drop(s.getMapList("Mobs.Drops"), mob.getLocation().add(0, 0.5, 0));
    }

    @Override
    void open() {
        door.sort((a, b) -> Integer.compare(b.getY(), a.getY())); // from above, like a grille going down
        unlockAll();
    }
}
