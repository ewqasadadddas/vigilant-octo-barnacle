package one.lunarix.clans;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/** A clan: the contents of clans/&lt;id&gt;.yml. Everything about a member lies under members.&lt;uuid&gt;. */
final class Clan {
    /** What the leader may allow a member, in the order of the rights menu. */
    enum Right { INVITE_MEMBERS, KICK_MEMBERS, USE_INVENTORY, TOGGLE_MEMBER_PERMISSION, CHANGE_PREFIX, CHECK_BALANCE, DEPOSIT_MONEY, WITHDRAW_MONEY, TOGGLE_PVP_MODE, LEVEL_REWARDS, ADD_HOME_POINT, REMOVE_HOME_POINT, CHANGE_CLAN_NAME }

    /** What a level allows. exp is the total it takes, price is in tokens, snow and boost are given once when it is reached. */
    record Level(long exp, long limit, int members, int homes, int cells, int nameLength, List<String> colours, boolean glow, int price, int snow, double boost) {
        static Level of(ConfigurationSection s) {
            return new Level(s.getLong("exp"), s.getLong("balance-limit"), s.getInt("members-count"), s.getInt("homes-count"), s.getInt("storage-size"), s.getInt("rename-name-length"),
                s.getStringList("available-colors"), s.getBoolean("glow"), s.getInt("pass-price"), s.getInt("charges-each"), s.getDouble("xp-boost"));
        }
    }

    final String id;
    final YamlConfiguration data;
    boolean changed;

    Clan(String id, YamlConfiguration data) {
        this.id = id;
        this.data = data;
    }

    /** With colour codes. */
    String name() {
        return data.getString("name", id);
    }

    static String bare(String name) {
        return name.replaceAll("&(#[0-9a-fA-F]{6}|[0-9a-fA-F])", "");
    }

    UUID owner() {
        return UUID.fromString(data.getString("owner", ""));
    }

    List<UUID> members() {
        return data.getConfigurationSection("members").getKeys(false).stream().map(UUID::fromString).toList();
    }

    ConfigurationSection member(UUID who) {
        return data.getConfigurationSection("members." + who);
    }

    String memberName(UUID who) {
        return member(who).getString("name", "?");
    }

    UUID find(String name) {
        return members().stream().filter(m -> memberName(m).equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    boolean can(UUID who, Right right) {
        return who.equals(owner()) || member(who).getStringList("rights").contains(right.name());
    }

    int level() {
        return data.getInt("level");
    }

    long exp() {
        return data.getLong("exp");
    }

    long balance() {
        return data.getLong("balance");
    }

    List<String> homes() {
        ConfigurationSection homes = data.getConfigurationSection("homes");
        return homes == null ? List.of() : List.copyOf(homes.getKeys(false));
    }

    /** Null while its world is not loaded. */
    Location home(String name) {
        String[] at = data.getString("homes." + name, "").split(";");
        World world = Bukkit.getWorld(at[0]);
        return world == null ? null : new Location(world, Double.parseDouble(at[1]), Double.parseDouble(at[2]), Double.parseDouble(at[3]), Float.parseFloat(at[4]), Float.parseFloat(at[5]));
    }

    void setHome(String name, Location l) {
        set("homes." + name, String.join(";", l.getWorld().getName(), "" + l.getX(), "" + l.getY(), "" + l.getZ(), "" + l.getYaw(), "" + l.getPitch()));
    }

    Stream<Player> online() {
        return members().stream().map(Bukkit::getPlayer).filter(Objects::nonNull);
    }

    void set(String path, Object value) {
        data.set(path, value);
        changed = true;
    }

    void add(String path, long amount) {
        set(path, data.getLong(path) + amount);
    }
}
