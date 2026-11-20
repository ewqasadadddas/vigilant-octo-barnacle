package fun.applecube.core.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class MenuStyleTest {
    // menus.warps.title-server from messages.yml as a pack viewer gets it.
    private static final String CLASSIC_TITLE = "<white>\uEB40\uEB98</white>";

    private static String text(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void parsesConfigValues() {
        assertSame(MenuStyle.CLASSIC, MenuStyle.parse(null));
        assertSame(MenuStyle.CLASSIC, MenuStyle.parse(""));
        assertSame(MenuStyle.CLASSIC, MenuStyle.parse(" Classic "));
        assertSame(MenuStyle.FLAGS, MenuStyle.parse("FLAGS"));
        assertNull(MenuStyle.parse("wings"));
    }

    @Test
    void classicKeepsTheTitle() {
        Component title = MiniMessage.miniMessage().deserialize(CLASSIC_TITLE);
        assertSame(title, MenuStyle.CLASSIC.title(title));
    }

    @Test
    void flagsShiftsTheBackgroundAndKeepsItWhite() {
        Component title = MenuStyle.FLAGS.title(MiniMessage.miniMessage().deserialize(CLASSIC_TITLE));
        assertEquals("\uEB47\uEB98\uEB48", text(title));
        assertEquals(NamedTextColor.WHITE, title.color());
    }

    @Test
    void flagsKeepsTextAfterTheBackgroundInPlace() {
        Component title = MenuStyle.FLAGS.title(Component.text("\uEB40\uEB30\uEB41 1/3"));
        assertEquals("\uEB47\uEB30\uEB48\uEB41 1/3", text(title));
    }

    @Test
    void flagsShiftsAnOffsetThatStandsAlone() {
        Component title = Component.text("\uEB40").append(Component.text("\uEB98"));
        assertEquals("\uEB47\uEB98", text(MenuStyle.FLAGS.title(title)));
    }

    @Test
    void flagsLeavesOtherTitlesAlone() {
        assertEquals("Серверные варпы", text(MenuStyle.FLAGS.title(Component.text("Серверные варпы"))));
        assertEquals("\uEB47\uEB98\uEB48", text(MenuStyle.FLAGS.title(Component.text("\uEB47\uEB98\uEB48"))));
    }
}
