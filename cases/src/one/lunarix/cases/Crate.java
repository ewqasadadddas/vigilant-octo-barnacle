package one.lunarix.cases;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import one.lunarix.core.Items;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

/** A kind of case: its look, its key and what may drop. */
record Crate(String id, String name, String icon, ConfigurationSection key, List<Prize> prizes) {
    /** Commands run from the console, "[MESSAGE] …" lines go to the winner. */
    record Prize(double chance, String title, ItemStack icon, List<String> commands) {}

    static Crate of(ConfigurationSection s) {
        List<Prize> prizes = new ArrayList<>();
        for (Object raw : s.getList("prizes", List.of())) {
            ConfigurationSection p = section(raw);
            ItemStack icon = Items.of(p, null);
            icon.setAmount(Math.clamp(p.getInt("amount", 1), 1, 64));
            prizes.add(new Prize(p.getDouble("chance", 1), p.getString("display_name", ""), icon, p.getStringList("give_commands")));
        }
        return new Crate(s.getString("id"), s.getString("name"), s.getString("icon"), s.getConfigurationSection("key"), prizes);
    }

    private static ConfigurationSection section(Object map) {
        return new org.bukkit.configuration.MemoryConfiguration().createSection("prize", (java.util.Map<?, ?>) map);
    }

    Prize roll() {
        double left = ThreadLocalRandom.current().nextDouble(prizes.stream().mapToDouble(Prize::chance).sum());
        for (Prize p : prizes) if ((left -= p.chance) < 0) return p;
        return prizes.getLast();
    }

    /** What the seven other spots pretend to have held. */
    Prize any() {
        return prizes.get(ThreadLocalRandom.current().nextInt(prizes.size()));
    }
}
