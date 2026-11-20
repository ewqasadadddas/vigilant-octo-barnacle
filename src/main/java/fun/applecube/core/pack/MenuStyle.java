package fun.applecube.core.pack;

import fun.applecube.core.AppleCorePlugin;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import org.jetbrains.annotations.Nullable;

/**
 * Menu artwork variant of the resource pack ({@code resource-pack.menu-style}).
 * A menu background is a glyph in the window title, so its width decides how far the title is shifted.
 */
public enum MenuStyle {
    /** 176 px backgrounds: U+EB40 (-8) puts the image on the left edge of the window. */
    CLASSIC,
    /** 240 px backgrounds with a flag on each side: the image starts 32 px left of the window. */
    FLAGS;

    // Offsets of the pack (font/include/space.json): U+EB40 = -8, U+EB47 = -40, U+EB48 = -32.
    private static final Pattern CLASSIC_OFFSET = Pattern.compile("\uEB40([\uE000-\uF8FF]?)");
    private static final TextReplacementConfig TO_FLAGS = TextReplacementConfig.builder()
        .match(CLASSIC_OFFSET)
        .replacement((match, text) -> text.content(flagsOffset(match.group(1))))
        .build();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    /** Style set in config.yml; an unknown value is reported once and treated as classic. */
    public static MenuStyle of(AppleCorePlugin plugin) {
        String raw = plugin.getConfig().getString("resource-pack.menu-style", "classic");
        MenuStyle style = parse(raw);
        if (style != null) {
            return style;
        }

        if (REPORTED.add(String.valueOf(raw))) {
            plugin.getLogger().warning("resource-pack.menu-style '" + raw + "' is unknown (use classic or flags), using classic");
        }

        return CLASSIC;
    }

    @Nullable
    static MenuStyle parse(@Nullable String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty() || value.equals("classic")) {
            return CLASSIC;
        }

        return value.equals("flags") ? FLAGS : null;
    }

    /** Re-aligns a menu title that was written for the classic backgrounds. */
    public Component title(Component title) {
        return this == FLAGS ? title.replaceText(TO_FLAGS) : title;
    }

    private static String flagsOffset(String background) {
        // The trailing -32 leaves the cursor where classic does, so text after the image keeps its place.
        return background.isEmpty() ? "\uEB47" : "\uEB47" + background + "\uEB48";
    }
}
