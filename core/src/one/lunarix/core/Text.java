package one.lunarix.core;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Config lines to components. MiniMessage, & and § codes, {args} and PlaceholderAPI placeholders may be mixed in one line. */
public final class Text {
    private static final Pattern CODE = Pattern.compile("[&§](?:#([0-9a-fA-F]{6})|x((?:[&§][0-9a-fA-F]){6})|([0-9a-fk-orA-FK-OR]))");
    private static final String[] COLOURS = "black dark_blue dark_green dark_aqua dark_red dark_purple gold gray dark_gray blue green aqua red light_purple yellow white".split(" ");
    private static final Map<Character, String> STYLES = Map.of('k', "obf", 'l', "b", 'm', "st", 'n', "u", 'o', "i");
    private static final boolean PAPI = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;

    private Text() {}

    public static Component of(String line) {
        return MiniMessage.miniMessage().deserialize(mini(line));
    }

    /** Args are pairs: "price", 100 fills {price} and %price%. */
    public static Component of(Player viewer, String line, Object... args) {
        return of(fill(viewer, line, args));
    }

    /** For names and lore: not italic unless the line asks for it. */
    public static Component item(Player viewer, String line, Object... args) {
        return upright(of(viewer, line, args));
    }

    static Component upright(Component line) {
        return line.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Without colours and tags. */
    public static String plain(String line) {
        return PlainTextComponentSerializer.plainText().serialize(of(line));
    }

    public static void send(CommandSender to, String line, Object... args) {
        if (line != null && !line.isBlank()) to.sendMessage(of(to instanceof Player p ? p : null, line, args));
    }

    public static String fill(Player viewer, String line, Object... args) {
        for (int i = 0; i < args.length; i += 2) {
            String value = String.valueOf(args[i + 1]);
            line = line.replace("{" + args[i] + "}", value).replace("%" + args[i] + "%", value);
        }
        return PAPI && line.indexOf('%') >= 0 ? PlaceholderAPI.setPlaceholders(viewer, line) : line;
    }

    static String mini(String line) {
        if (line.indexOf('&') < 0 && line.indexOf('§') < 0) return line;
        boolean[] styled = {false};
        return CODE.matcher(line).replaceAll(m -> {
            String hex = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2).replaceAll("[&§]", "") : null;
            char code = hex != null ? '#' : Character.toLowerCase(m.group(3).charAt(0));
            if (STYLES.containsKey(code)) {
                styled[0] = true;
                return "<" + STYLES.get(code) + ">";
            }
            String off = styled[0] ? "<!b><!i><!u><!st><!obf>" : ""; // a legacy colour also ends the styles before it
            styled[0] = false;
            return off + "<" + (hex != null ? "#" + hex : code == 'r' ? "white" : COLOURS[Character.digit(code, 16)]) + ">";
        });
    }

    public static String money(double amount) {
        return String.format(Locale.US, "%,.0f", amount);
    }

    /** plural(2, "секунду", "секунды", "секунд") is "секунды". */
    public static String plural(long n, String one, String few, String many) {
        long tens = n % 100, units = n % 10;
        return tens > 10 && tens < 20 ? many : units == 1 ? one : units > 1 && units < 5 ? few : many;
    }

    /** The two largest units: "2 ч. 5 мин.". */
    public static String time(Duration left) {
        long s = Math.max(0, left.toSeconds()), d = s / 86400, h = s / 3600 % 24, m = s / 60 % 60;
        return d > 0 ? d + " дн. " + h + " ч." : h > 0 ? h + " ч. " + m + " мин." : m > 0 ? m + " мин. " + s % 60 + " сек." : s + " сек.";
    }
}
