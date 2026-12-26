package one.lunarix.clans;

import com.destroystokyo.paper.MaterialTags;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerStatisticIncrementEvent;
import org.bukkit.inventory.ItemStack;

/** Errands (each member's own, new every week) and challenges (one set for the whole clan, replaced some time after they are done). */
final class Quests implements Listener {
    /** of: names of entities, blocks or items, empty for any. */
    record Quest(String key, String name, String desc, String type, int target, Set<String> of, String weapon, int sharpness, boolean fortune, boolean oneHit, boolean ores, List<ItemStack> loot) {
        static Quest of(Map<?, ?> m) {
            Set<String> of = new HashSet<>();
            for (String k : List.of("entities", "blocks", "items")) if (m.get(k) instanceof List<?> names) names.forEach(n -> of.add(n.toString()));
            List<ItemStack> loot = m.get("loot") instanceof List<?> l ? l.stream().map(x -> x.toString().split(":")).map(x -> ItemStack.of(Material.valueOf(x[0]), Integer.parseInt(x[1]))).toList() : List.of();
            String weapon = m.get("weapon") == null ? "" : m.get("weapon").toString();
            return new Quest(m.get("key").toString(), m.get("name").toString(), m.get("desc").toString(), m.get("type").toString(), (int) m.get("target"), of, weapon,
                m.get("min-sharpness") instanceof Integer i ? i : 0, Boolean.TRUE.equals(m.get("fortune")), Boolean.TRUE.equals(m.get("one-hit")), "ORES".equals(m.get("block-tag")), loot);
        }

        boolean wants(Material type) {
            return of.isEmpty() ? !ores || MaterialTags.ORES.isTagged(type) : of.contains(type.name());
        }
    }

    private static final ZoneId MOSCOW = ZoneId.of("Europe/Moscow");
    private final LunarixClans plugin;
    private final List<Quest> errands, challenges;

    Quests(LunarixClans plugin) {
        this.plugin = plugin;
        errands = plugin.getConfig().getMapList("errands.pool").stream().map(Quest::of).toList();
        challenges = plugin.getConfig().getMapList("challenges.pool").stream().map(Quest::of).toList();
    }

    // ------------------------------------------------------------ what is on

    /** The member's errands of this week: the same week and player always give the same set. */
    List<Quest> errands(Clan c, UUID who) {
        long week = (LocalDate.now(MOSCOW).toEpochDay() + 3) / 7; // weeks start on Monday
        String path = "members." + who + ".errands";
        if (c.data.getLong(path + ".week") != week) {
            c.set(path, null);
            c.set(path + ".week", week);
        }
        List<Quest> pool = new ArrayList<>(errands);
        Collections.shuffle(pool, new Random(who.getLeastSignificantBits() ^ week * 0x9E3779B97F4A7C15L));
        return pool.subList(0, Math.min(plugin.getConfig().getInt("errands.count"), pool.size()));
    }

    /** The clan's challenges; the ones done long enough ago make room for others. */
    List<Quest> challenges(Clan c) {
        long rest = Duration.ofHours(plugin.getConfig().getLong("challenges.replace-hours")).toMillis();
        ConfigurationSection on = c.data.getConfigurationSection("challenges");
        if (on == null) on = c.data.createSection("challenges");
        for (String key : on.getKeys(false)) if (on.contains(key + ".done") && System.currentTimeMillis() > on.getLong(key + ".done") + rest || challenge(key) == null) c.set("challenges." + key, null);
        Set<String> taken = on.getKeys(false);
        int need = plugin.getConfig().getInt("challenges.count") - taken.size();
        if (need > 0) {
            List<Quest> free = new ArrayList<>(challenges);
            free.removeIf(q -> taken.contains(q.key));
            Collections.shuffle(free);
            free.stream().limit(need).forEach(q -> c.set("challenges." + q.key + ".progress", 0));
        }
        return on.getKeys(false).stream().map(this::challenge).filter(Objects::nonNull).toList();
    }

    private Quest challenge(String key) {
        return challenges.stream().filter(q -> q.key.equals(key)).findFirst().orElse(null);
    }

    int progress(Clan c, UUID who, Quest q, boolean errand) {
        return c.data.getInt(errand ? "members." + who + ".errands." + q.key : "challenges." + q.key + ".progress");
    }

    // ------------------------------------------------------------ progress

    private void count(Player p, String type, Predicate<Quest> fits, int amount) {
        Clan c = plugin.of(p.getUniqueId());
        if (c == null || amount <= 0) return;
        for (Quest q : errands(c, p.getUniqueId())) if (q.type.equals(type) && fits.test(q)) add(c, p, q, true, amount);
        for (Quest q : challenges(c)) if (q.type.equals(type) && fits.test(q)) add(c, p, q, false, amount);
    }

    private void add(Clan c, Player p, Quest q, boolean errand, int amount) {
        UUID id = p.getUniqueId();
        int before = progress(c, id, q, errand), now = Math.min(before + amount, q.target);
        if (now == before) return;
        String path = "challenges." + q.key;
        c.set(errand ? "members." + id + ".errands." + q.key : path + ".progress", now);
        if (!errand) c.add(path + ".by." + id, now - before);
        if (now < q.target) return;
        String kind = errand ? "errand" : "challenge";
        int exp = plugin.getConfig().getInt(kind + "s.exp");
        plugin.tell(c, "messages." + kind + "-done", "name", q.name, "exp", exp);
        plugin.log(c, kind, "player", p.getName(), "name", q.name);
        if (errand) plugin.reward(c, id, 0, q.loot);
        else {
            c.set(path + ".done", System.currentTimeMillis());
            share(c, q);
        }
        plugin.addExp(c, exp);
    }

    /** Splits the snowflakes and the loot of a challenge by what everyone has done for it. */
    private void share(Clan c, Quest q) {
        ConfigurationSection by = c.data.getConfigurationSection("challenges." + q.key + ".by");
        for (String member : by.getKeys(false)) {
            UUID id = UUID.fromString(member);
            if (c.member(id) == null) continue; // has left
            double part = (double) by.getInt(member) / q.target;
            int snow = (int) Math.round(part * plugin.getConfig().getInt("challenges.snowflakes"));
            List<ItemStack> loot = q.loot.stream().map(i -> i.asQuantity((int) Math.round(i.getAmount() * part))).filter(i -> !i.isEmpty()).toList();
            plugin.reward(c, id, snow, loot);
            Player p = plugin.getServer().getPlayer(id);
            if (p != null && snow > 0) plugin.say(p, "messages.challenge-charges", "charges", snow);
        }
    }

    /** Hands in the items the quest asks for: the ones on the cursor or, if it is empty, all from the inventory. */
    void deliver(Clan c, Player p, Quest q, boolean errand) {
        int left = q.target - progress(c, p.getUniqueId(), q, errand), given = 0;
        ItemStack held = p.getItemOnCursor();
        List<ItemStack> from = held.isEmpty() ? Arrays.stream(p.getInventory().getStorageContents()).filter(Objects::nonNull).toList() : List.of(held);
        for (ItemStack item : from) {
            if (!q.wants(item.getType()) || given == left) continue;
            int part = Math.min(left - given, item.getAmount());
            item.subtract(part);
            given += part;
        }
        if (!held.isEmpty()) p.setItemOnCursor(held);
        if (given == 0) {
            plugin.say(p, "messages.errands-no-items");
            return;
        }
        plugin.say(p, "messages.delivered", "amount", given);
        add(c, p, q, errand, given);
    }

    // ------------------------------------------------------------ what players do

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null || p == e.getEntity()) return;
        EntityDamageByEntityEvent hit = e.getEntity().getLastDamageCause() instanceof EntityDamageByEntityEvent d ? d : null;
        ItemStack hand = p.getInventory().getItemInMainHand();
        boolean shot = hit != null && hit.getDamager() instanceof AbstractArrow, melee = hit != null && hit.getDamager() == p;
        ItemStack used = hit != null && hit.getDamager() instanceof AbstractArrow arrow && arrow.getWeapon() != null ? arrow.getWeapon() : hand;
        var health = e.getEntity().getAttribute(Attribute.MAX_HEALTH);
        boolean oneHit = hit != null && health != null && hit.getFinalDamage() >= health.getValue();
        count(p, "KILL", q -> (q.of.isEmpty() || q.of.contains(e.getEntityType().name())) && (!q.oneHit || oneHit) && switch (q.weapon) {
            case "BOW" -> shot && used.getType() == Material.BOW;
            case "BOW_OR_CROSSBOW" -> shot && (used.getType() == Material.BOW || used.getType() == Material.CROSSBOW);
            case "TRIDENT" -> hit != null && hit.getDamager() instanceof Trident || melee && hand.getType() == Material.TRIDENT;
            case "SWORD" -> melee && Tag.ITEMS_SWORDS.isTagged(hand.getType()) && hand.getEnchantmentLevel(Enchantment.SHARPNESS) >= q.sharpness;
            default -> true;
        }, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Material type = e.getBlock().getType();
        boolean fortune = e.getPlayer().getInventory().getItemInMainHand().getEnchantmentLevel(Enchantment.FORTUNE) > 0;
        count(e.getPlayer(), "BREAK", q -> q.wants(type) && (!q.fortune || fortune), 1);
        if (e.getBlock().getBlockData() instanceof Ageable crop && crop.getAge() == crop.getMaximumAge()) count(e.getPlayer(), "HARVEST", q -> q.wants(type), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent e) {
        if (e.getPlayer() != null) count(e.getPlayer(), "BONEMEAL", q -> true, 1);
    }

    /** Statistics know the exact amounts, for example of a shift-click craft. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStatistic(PlayerStatisticIncrementEvent e) {
        int amount = e.getNewValue() - e.getPreviousValue();
        switch (e.getStatistic()) {
            case CRAFT_ITEM -> count(e.getPlayer(), "CRAFT", q -> q.wants(e.getMaterial()), amount);
            case USE_ITEM -> {
                count(e.getPlayer(), "CONSUME", q -> q.wants(e.getMaterial()), amount);
                count(e.getPlayer(), "PLACE", q -> q.wants(e.getMaterial()), amount);
            }
            case FISH_CAUGHT -> count(e.getPlayer(), "FISH", q -> true, amount);
            case ANIMALS_BRED -> count(e.getPlayer(), "BREED", q -> true, amount);
            default -> { }
        }
    }

    static String item(ItemStack loot) {
        return loot.getType().name().toLowerCase(Locale.ROOT);
    }
}
