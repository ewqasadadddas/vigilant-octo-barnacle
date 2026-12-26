package one.lunarix.events;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import one.lunarix.core.Text;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;

/** Lines of text hanging in the air. */
final class Sign {
    private final TextDisplay display;

    Sign(Location at) {
        display = at.getWorld().spawn(at, TextDisplay.class, d -> {
            d.setPersistent(false);
            d.setBillboard(Display.Billboard.CENTER);
            d.setShadowed(true);
            d.setSeeThrough(false);
            d.setLineWidth(400);
        });
    }

    void write(List<String> lines, Object... args) {
        display.text(Component.join(JoinConfiguration.newlines(), lines.stream().map(l -> Text.of(null, l, args)).toList()));
    }

    void remove() {
        display.remove();
    }
}
