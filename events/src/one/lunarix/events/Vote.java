package one.lunarix.events;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import one.lunarix.core.Text;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/** Players choose the next event; the more votes, the bigger the chance. */
final class Vote {
    private final LunarixEvents plugin;
    private final ConfigurationSection c;
    private final Map<UUID, String> votes = new HashMap<>();
    final List<String> choice;
    int left; // seconds

    Vote(LunarixEvents plugin) {
        this.plugin = plugin;
        c = plugin.getConfig().getConfigurationSection("vote");
        choice = c.getStringList("order").stream().filter(plugin::available).toList();
        left = c.getInt("seconds", 60);
        tell("messages.started");
    }

    private void tell(String key) {
        for (Player p : plugin.getServer().getOnlinePlayers()) c.getStringList(key).forEach(line -> Text.send(p, line));
    }

    void vote(Player p, String id) {
        if (choice.contains(id)) votes.put(p.getUniqueId(), id);
    }

    boolean chose(Player p, String id) {
        return id.equals(votes.get(p.getUniqueId()));
    }

    long count(String id) {
        return votes.values().stream().filter(id::equals).count();
    }

    /** Tells the result and returns the event. */
    String finish() {
        tell("messages.header");
        List<String> order = choice.stream().sorted((a, b) -> Long.compare(count(b), count(a))).toList();
        for (int i = 0; i < order.size(); i++) {
            long percent = votes.isEmpty() ? Math.round(100.0 / order.size()) : Math.round(100.0 * count(order.get(i)) / votes.size());
            for (Player p : plugin.getServer().getOnlinePlayers()) Text.send(p, c.getString("messages.line"), "Place", i + 1, "Name", plugin.name(order.get(i)), "Percent", percent);
        }
        List<String> all = votes.isEmpty() ? choice : List.copyOf(votes.values());
        return all.isEmpty() ? null : all.get(ThreadLocalRandom.current().nextInt(all.size()));
    }
}
