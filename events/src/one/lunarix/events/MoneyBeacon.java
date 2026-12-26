package one.lunarix.events;

import one.lunarix.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/** The mysterious beacon: whoever stands near it gets money, the nearer the more. */
final class MoneyBeacon extends Event {
    private final ConfigurationSection money;
    private Sign sign;
    private BlockData before;

    MoneyBeacon(LunarixEvents plugin, String id, ConfigurationSection c, Rarity rarity) {
        super(plugin, id, c, rarity);
        money = c.getConfigurationSection("Money");
    }

    @Override
    int seconds(Stage stage) {
        return switch (stage) { case PRESTART -> 0; case STARTED -> c.getInt("Time.Place"); case ACTIVATED -> c.getInt("Time.Active"); case DESTROY -> c.getInt("Time.destroy"); };
    }

    @Override
    boolean appear() {
        centre.getChunk().addPluginChunkTicket(plugin);
        before = centre.getBlock().getBlockData();
        centre.getBlock().setType(Material.BEACON);
        sign = new Sign(centre.clone().add(0, c.getDouble("Hologram.offset.y") - 1.5, 0));
        cue("Sound.Place").play(centre);
        return true;
    }

    @Override
    void run() {
        if (left % 20 == 0) sign.write(c.getStringList("Hologram.lines." + (stage == Stage.STARTED ? "Place" : stage == Stage.ACTIVATED ? "Active" : "Destroy")), args());
        double turn = age * 0.2, r = 2;
        for (int i = 0; i < 3; i++) centre.getWorld().spawnParticle(stage == Stage.ACTIVATED ? Particle.END_ROD : Particle.FLAME, centre.clone().add(Math.cos(turn + i * 2.094) * r, 0.2 + age % 40 / 20.0, Math.sin(turn + i * 2.094) * r), 1, 0, 0, 0, 0);
        if (stage != Stage.ACTIVATED || age % (money.getInt("period", 2) * 20) != 0) return;
        double radius = money.getDouble("radius", 25), online = Bukkit.getOnlinePlayers().size(), base = 0;
        for (String least : money.getConfigurationSection("online").getKeys(false)) if (online >= Integer.parseInt(least)) base = Math.max(base, money.getDouble("online." + least));
        double full = Math.min(base + online * money.getDouble("per-online"), money.getDouble("max"));
        for (Player p : fighters(centre, radius)) {
            double away = Math.min(1, p.getLocation().distance(centre) / radius);
            long sum = Math.round(full * (1 - Math.pow(away, money.getDouble("distance-power", 3))));
            if (sum > 0 && plugin.pay(p, sum)) p.sendActionBar(Text.of(p, money.getString("Text", ""), "money", Text.money(sum)));
        }
    }

    @Override
    void clean(boolean now) {
        cue("Sound.Stop").play(centre);
        centre.getWorld().spawnParticle(Particle.EXPLOSION, centre, 3, 1, 1, 1);
        if (sign != null) sign.remove();
        if (before != null) centre.getBlock().setBlockData(before);
        centre.getChunk().removePluginChunkTicket(plugin);
    }
}
