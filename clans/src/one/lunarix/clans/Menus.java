package one.lunarix.clans;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import one.lunarix.clans.Clan.Level;
import one.lunarix.clans.Clan.Right;
import one.lunarix.clans.Quests.Quest;
import one.lunarix.core.Cue;
import one.lunarix.core.Gui;
import one.lunarix.core.Items;
import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

/** The clan menus. How they look with and without the resource pack is in gui/rp.yml and gui/plain.yml. */
final class Menus {
    private static final Pattern SHOWN = Pattern.compile("<font:minecraft:title>([^<]*)");
    private final LunarixClans plugin;

    Menus(LunarixClans plugin) {
        this.plugin = plugin;
    }

    /** {shift} moves back from the end of the frame picture so that the text after it lands in the middle. */
    static Component title(ConfigurationSection look, String key, Object... args) {
        String text = Text.fill(null, look.getString("titles." + key, key), args);
        Matcher shown = SHOWN.matcher(text);
        int back = look.getInt("title-shift." + key, look.getInt("title-shift.base")) + (shown.find() ? shown.group(1).length() : 0) * look.getInt("title-shift.per-char");
        return Text.of(text.replace("{shift}", Character.toString(0xD0000 - back)));
    }

    private final class Page {
        final Player p;
        final ConfigurationSection look;
        final Gui gui;

        Page(Player p, int size, String title, Object... args) {
            this.p = p;
            look = plugin.look(p);
            gui = new Gui(size, title(look, title, args));
            if (size == 54) Items.slots(look.getString("frame", "")).forEach(slot -> set(slot, "common.filler", null));
        }

        ConfigurationSection at(String path) {
            return look.getConfigurationSection(path);
        }

        void put(String path, Runnable click, Object... args) {
            set(at(path).getInt("slot"), path, click, args);
        }

        void set(int slot, String path, Runnable click, Object... args) {
            set(slot, Items.of(at(path), p, args), click);
        }

        void set(int slot, ItemStack item, Runnable click) {
            gui.set(slot, item, click == null ? null : e -> {
                Cue.of(plugin.getConfig().getString("sounds.click")).play(p);
                click.run();
            });
        }

        void head(int slot, String path, UUID who, Runnable click, Object... args) {
            ItemStack head = Items.of(at(path), p, args);
            head.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(Bukkit.getOfflinePlayer(who).getPlayerProfile()));
            set(slot, head, click);
        }

        /** Arrows for the pages before and after this one. */
        void turn(String prev, String next, int page, int pages, Consumer<Integer> open) {
            if (page > 0) put(prev, () -> open.accept(page - 1), "page", page, "pages", pages);
            if (page < pages - 1) put(next, () -> open.accept(page + 1), "page", page + 2, "pages", pages);
        }

        void back(Runnable to) {
            put("common.back", to);
        }

        void open() {
            gui.open(p);
        }
    }

    private List<Integer> slots(String key) {
        return Items.slots(plugin.getConfig().getString("slots." + key, ""));
    }

    // ------------------------------------------------------------ main, top

    void main(Player p, Clan c) {
        Page page = new Page(p, 54, "main", "name", Clan.bare(c.name()));
        Level level = plugin.level(c), next = plugin.level(c.level() + 1);
        List<Clan> top = plugin.top();
        int place = top.indexOf(c);
        Object[] args = {"clan", c.name(), "leader", c.memberName(c.owner()), "members", c.members().size(), "maxmembers", level.members(), "level", c.level(), "exp", Text.money(c.exp()), "need", next == null ? "—" : Text.money(next.exp()),
            "balance", c.can(p.getUniqueId(), Right.CHECK_BALANCE) ? Text.money(c.balance()) : "?", "limit", Text.money(level.limit()), "place", place < 0 ? "—" : place + 1,
            "next-place", place > 0 ? Text.fill(null, page.look.getString("main.next-place", ""), "gap", Text.money(top.get(place - 1).balance() - c.balance() + 1)) : ""};
        page.put("main.info", null, args);
        page.put("main.members", () -> members(p, c, 0, false), args);
        page.put("main.levels", () -> levels(p, c, Math.min(c.level() / slots("levels").size(), 2)), args);
        page.put("main.top", () -> top(p), args);
        page.put("main.homes", () -> homes(p, c), args);
        page.put("main.errands", () -> quests(p, c, true), args);
        page.put("main.challenges", () -> quests(p, c, false), args);
        page.put("main.storage", () -> p.performCommand("clan storage"), args);
        ItemStack armour = Armour.dye(Items.of(page.at(level.glow() ? "main.armor-open" : "main.armor-locked"), p), "00FF00");
        page.set(page.at("main.armor-open").getInt("slot"), armour, () -> p.performCommand("clan glow"));
        page.open();
    }

    void top(Player p) {
        Page page = new Page(p, 54, "top");
        List<Clan> top = plugin.top();
        List<Integer> slots = slots("top");
        for (int i = 0; i < Math.min(slots.size(), top.size()); i++) {
            Clan c = top.get(i);
            page.set(slots.get(i), "top.entry-" + Math.min(i + 1, 4), null, "clan", c.name(), "place", i + 1, "leader", c.memberName(c.owner()), "members", c.members().size(), "level", c.level(), "balance", Text.money(c.balance()));
        }
        Clan own = plugin.of(p.getUniqueId());
        if (own != null) {
            boolean hidden = own.data.getBoolean("hidden");
            page.put(hidden ? "top.hidden" : "top.shown", () -> {
                if (!p.getUniqueId().equals(own.owner())) {
                    plugin.say(p, "messages.top-no-perm");
                    return;
                }
                own.set("hidden", !hidden);
                plugin.say(p, hidden ? "messages.top-shown" : "messages.top-hidden");
                plugin.log(own, hidden ? "show" : "hide", "player", p.getName());
                top(p);
            });
            page.back(() -> main(p, own));
        }
        page.open();
    }

    // ------------------------------------------------------------ members

    /** pick: choosing whose armour to colour. */
    private void members(Player p, Clan c, int from, boolean pick) {
        Page page = new Page(p, 54, pick ? "pick" : "members");
        List<Integer> slots = slots("members");
        List<UUID> members = new ArrayList<>(c.members());
        if (pick) members.remove(p.getUniqueId());
        members.sort(Comparator.comparing((UUID m) -> !m.equals(c.owner())).thenComparing(m -> Bukkit.getPlayer(m) == null).thenComparing(c::memberName));
        for (int i = 0; i < slots.size() && from * slots.size() + i < members.size(); i++) {
            UUID who = members.get(from * slots.size() + i);
            page.head(slots.get(i), pick ? "pick.head" : "members.head", who, () -> {
                if (pick) glow(p, c, who);
                else member(p, c, who);
            }, "role", role(c, who), "player", c.memberName(who), "owner", who.equals(c.owner()) ? page.look.getString("members.owner-line") : "");
        }
        page.turn("members.prev", "members.next", from, Math.max(1, Math.ceilDiv(members.size(), slots.size())), to -> members(p, c, to, pick));
        page.back(() -> {
            if (pick) glow(p, c, null);
            else main(p, c);
        });
        page.open();
    }

    String role(Clan c, UUID who) {
        return c.member(who).getString("prefix", plugin.getConfig().getString(who.equals(c.owner()) ? "roles.leader" : "roles.member"));
    }

    private void member(Player p, Clan c, UUID who) {
        ConfigurationSection m = c.member(who);
        if (m == null) {
            members(p, c, 0, false);
            return;
        }
        Page page = new Page(p, 54, "member", "name", c.memberName(who));
        UUID me = p.getUniqueId();
        String rights = Arrays.stream(Right.values()).filter(r -> c.can(who, r)).map(r -> Text.fill(null, page.look.getString("member.right-line", ""), "right", page.look.getString("member.rights." + r))).collect(Collectors.joining("\n"));
        page.head(page.at("member.head").getInt("slot"), "member.head", who, null, "role", role(c, who), "player", c.memberName(who), "played", Text.time(Duration.ofMillis(System.currentTimeMillis() - m.getLong("joined"))),
            "kills", m.getInt("kills"), "deaths", m.getInt("deaths"), "invested", Text.money(m.getLong("invested")), "withdrawn", Text.money(m.getLong("withdrawn")), "rights", rights);
        boolean other = !who.equals(me) && !who.equals(c.owner()), glow = plugin.level(c).glow();
        if (!who.equals(me)) {
            ItemStack armour = Armour.dye(Items.of(page.at(glow ? "member.color-open" : "member.color-locked"), p), glow ? plugin.armour.colour(c, me, who) : "00FF00");
            page.set(page.at("member.color-open").getInt("slot"), armour, glow ? () -> glow(p, c, who) : null);
        }
        if (other && c.can(me, Right.TOGGLE_MEMBER_PERMISSION)) page.put("member.perms", () -> rights(p, c, who, 0));
        if (other && c.can(me, Right.KICK_MEMBERS)) page.put("member.kick", () -> confirm(p, "kick-confirm", () -> {
            p.closeInventory();
            plugin.kick(p, c, who);
        }, () -> member(p, c, who), "player", c.memberName(who)));
        page.back(() -> members(p, c, 0, false));
        page.open();
    }

    private void rights(Player p, Clan c, UUID who, int from) {
        ConfigurationSection m = c.member(who);
        if (m == null || !c.can(p.getUniqueId(), Right.TOGGLE_MEMBER_PERMISSION)) return;
        Page page = new Page(p, 54, "perms-" + (from + 1), "name", c.memberName(who));
        List<Integer> slots = slots("perms");
        Right[] all = Right.values();
        for (int i = 0; i < slots.size() && from * slots.size() + i < all.length; i++) {
            Right right = all[from * slots.size() + i];
            page.set(slots.get(i), c.can(who, right) ? "perms.enabled" : "perms.disabled", () -> {
                if (c.member(who) == null) return;
                List<String> rights = m.getStringList("rights");
                if (!rights.remove(right.name())) rights.add(right.name());
                c.set("members." + who + ".rights", rights);
                rights(p, c, who, from);
            }, "name", page.look.getString("member.rights." + right));
        }
        page.turn("perms.prev", "perms.next", from, Math.ceilDiv(all.length, slots.size()), to -> rights(p, c, who, to));
        page.back(() -> member(p, c, who));
        page.open();
    }

    void confirm(Player p, String title, Runnable yes, Runnable no, Object... args) {
        Page page = new Page(p, 27, title, args);
        for (int i = 0; i < 27; i++) page.set(i, i % 9 < 3 ? "common.accept" : i % 9 < 6 ? "common.neutral" : "common.deny", i % 9 < 3 ? yes : i % 9 < 6 ? null : no);
        page.open();
    }

    // ------------------------------------------------------------ levels

    void levels(Player p, Clan c, int from) {
        Page page = new Page(p, 54, "levels-" + (from + 1));
        Level now = plugin.level(c), next = plugin.level(c.level() + 1);
        page.put("levels.info", null, "level", c.level(), "exp", Text.money(c.exp()), "need", next == null ? "—" : Text.money(next.exp()), "limit", Text.money(now.limit()), "bar", bar(next == null ? 1 : (double) (c.exp() - now.exp()) / (next.exp() - now.exp())));
        List<Integer> slots = slots("levels");
        for (int i = 0; i < slots.size(); i++) {
            int n = from * slots.size() + i + 1;
            Level level = plugin.level(n);
            if (level == null) break;
            boolean done = n <= c.level(), closest = n == c.level() + 1;
            ItemStack icon = Items.of(page.at(done ? "levels.done" : closest ? "levels.closest" : "levels.locked"), p, "n", n);
            icon.editMeta(meta -> meta.lore(Items.lore(null, gives(page.at("levels.lines"), page.at("levels.color-names"), plugin.level(n - 1), level, c, done, closest))));
            page.set(slots.get(i), icon, !closest ? null : () -> confirm(p, "level-confirm", () -> {
                p.closeInventory();
                plugin.buyLevel(p, c, n);
            }, () -> levels(p, c, from), "level", n));
        }
        page.turn("levels.prev", "levels.next", from, Math.ceilDiv(plugin.levels() - 1, slots.size()), to -> levels(p, c, to));
        page.back(() -> main(p, c));
        page.open();
    }

    /** What the level adds to the one before it. */
    private static List<String> gives(ConfigurationSection lines, ConfigurationSection colours, Level before, Level level, Clan c, boolean done, boolean closest) {
        List<String> lore = new ArrayList<>();
        if (closest) lore.add(lines.getString("buy"));
        lore.add("");
        lore.add(done ? lines.getString("done") : Text.fill(null, lines.getString(closest ? "exp-next" : "exp-future", ""), "exp", Text.money(c.exp()), "need", Text.money(level.exp())));
        lore.add("");
        lore.add(lines.getString("rewards"));
        if (level.limit() > before.limit()) lore.add(Text.fill(null, lines.getString("treasury", ""), "limit", Text.money(level.limit())));
        if (level.cells() > before.cells()) lore.add(lines.getString("storage"));
        if (level.homes() > before.homes()) lore.add(lines.getString("home"));
        if (level.nameLength() > before.nameLength()) lore.add(lines.getString("namechar"));
        if (level.glow() && !before.glow()) lore.add(lines.getString("armor"));
        List<String> fresh = level.colours().stream().filter(x -> !before.colours().contains(x)).toList();
        String names = fresh.stream().filter(x -> !x.equals("RGB")).map(x -> colours.getString(x, x).replace("&", "&\u200C")).collect(Collectors.joining(" "));
        if (!names.isEmpty()) lore.add(Text.fill(null, lines.getString("colors", ""), "colors", names));
        if (fresh.contains("RGB")) lore.add(lines.getString("anycolor"));
        if (level.boost() > 0) lore.add(Text.fill(null, lines.getString("booster", ""), "mult", level.boost()));
        if (level.snow() > 0) lore.add(Text.fill(null, lines.getString("charges", ""), "n", level.snow()));
        if (closest) lore.addAll(List.of("", Text.fill(null, lines.getString("price", ""), "price", Text.money(level.price()))));
        return lore;
    }

    private String bar(double part) {
        ConfigurationSection bar = plugin.getConfig().getConfigurationSection("bar");
        int length = bar.getInt("length"), filled = (int) (Math.clamp(part, 0, 1) * length);
        return bar.getString("filled") + "|".repeat(filled) + "</b>" + bar.getString("empty") + "|".repeat(length - filled) + "</b> " + Text.fill(null, bar.getString("suffix", ""), "percent", (int) (Math.clamp(part, 0, 1) * 100));
    }

    // ------------------------------------------------------------ homes, quests

    void homes(Player p, Clan c) {
        Page page = new Page(p, 54, "homes");
        List<Integer> slots = slots("homes");
        List<String> homes = c.homes();
        for (int i = 0; i < slots.size(); i++) {
            if (i >= homes.size()) {
                page.set(slots.get(i), i < plugin.level(c).homes() ? "homes.free" : "homes.closed", null);
                continue;
            }
            String name = homes.get(i);
            Location at = c.home(name);
            if (at == null) continue; // its world is not loaded
            page.set(slots.get(i), "homes.home", () -> {
                p.closeInventory();
                p.performCommand("clan home " + name);
            }, "name", name, "anarchy", plugin.getConfig().getString("anarchy-name"), "world", plugin.world(at), "x", at.getBlockX(), "y", at.getBlockY(), "z", at.getBlockZ());
        }
        page.back(() -> main(p, c));
        page.open();
    }

    void quests(Player p, Clan c, boolean errands) {
        String kind = errands ? "errands" : "challenges";
        Page page = new Page(p, 54, kind);
        page.gui.hands();
        UUID me = p.getUniqueId();
        page.put(kind + ".info", null, "hours", plugin.getConfig().getInt("challenges.replace-hours"));
        List<Quest> quests = errands ? plugin.quests.errands(c, me) : plugin.quests.challenges(c);
        List<Integer> slots = Items.slots(plugin.getConfig().getString(kind + ".slots", ""));
        for (int i = 0; i < quests.size(); i++) {
            Quest q = quests.get(i);
            int progress = plugin.quests.progress(c, me, q, errands);
            boolean done = progress >= q.target(), deliver = q.type().equals("DELIVER") && !done;
            String loot = q.loot().stream().map(l -> Text.fill(null, page.look.getString("loot", ""), "item", Quests.item(l), "amount", l.getAmount())).collect(Collectors.joining("\n"));
            if (!errands) loot = Text.fill(null, page.look.getString("snow", ""), "amount", plugin.getConfig().getInt("challenges.snowflakes")) + (loot.isEmpty() ? "" : "\n" + loot);
            long left = c.data.getLong("challenges." + q.key() + ".done") + Duration.ofHours(plugin.getConfig().getLong("challenges.replace-hours")).toMillis() - System.currentTimeMillis();
            page.set(slots.get(i), kind + (done ? ".done" : deliver ? ".deliver" : ".quest"), !deliver ? null : () -> {
                plugin.quests.deliver(c, p, q, errands);
                quests(p, c, errands);
            }, "name", q.name(), "desc", Text.fill(null, q.desc(), "target", q.target()), "progress", progress, "target", q.target(), "exp", plugin.getConfig().getInt(kind + ".exp"), "loot", loot, "left", Text.time(Duration.ofMillis(left)));
        }
        page.back(() -> main(p, c));
        page.open();
    }

    // ------------------------------------------------------------ armour

    /** mate: whose armour to colour, null for everyone's. */
    void glow(Player p, Clan c, UUID mate) {
        UUID me = p.getUniqueId();
        Page page = mate == null ? new Page(p, 54, "glow") : new Page(p, 54, "glow-member", "name", c.memberName(mate));
        String path = "members." + me + ".glow.", chosen = plugin.armour.colour(c, me, mate), key = mate == null ? "colour" : "of." + mate;
        Consumer<String> choose = colour -> {
            c.set(path + key, colour);
            plugin.armour.refresh(c.online().toList());
            glow(p, c, mate);
        };
        if (mate == null) {
            boolean on = c.member(me).getBoolean("glow.enabled");
            page.put(on ? "glow.enabled" : "glow.disabled", () -> {
                p.performCommand("clan glow " + (on ? "off" : "on"));
                glow(p, c, null);
            });
            page.put("glow.members", () -> members(p, c, 0, true));
        }
        page.set(page.at("glow.reset").getInt("slot"), Armour.dye(Items.of(page.at("glow.reset"), p), "A06540"), () -> choose.accept(null));
        List<Integer> slots = slots("glow");
        List<String> colours = plugin.getConfig().getStringList("glow.colours");
        for (int i = 0; i < slots.size(); i++) {
            String colour = colours.get(i);
            boolean mine = colour.equalsIgnoreCase(chosen);
            page.set(slots.get(i), Armour.dye(Items.of(page.at(mine ? "glow.chosen" : "glow.color"), p), colour), mine ? null : () -> choose.accept(colour));
        }
        page.back(() -> {
            if (mate == null) main(p, c);
            else member(p, c, mate);
        });
        page.open();
    }
}
