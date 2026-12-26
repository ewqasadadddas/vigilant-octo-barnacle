package one.lunarix.regions;

import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

/** A region made by placing a block: a cube of the given radius around it. Who may build there is kept by WorldGuard. */
final class Claim {
    final int id;
    final String world;
    final int x, y, z, radius;
    final Material block;
    final UUID owner;
    final String ownerName;
    String name;

    Claim(int id, Location at, Material block, int radius, UUID owner, String ownerName) {
        this.id = id;
        world = at.getWorld().getName();
        x = at.getBlockX();
        y = at.getBlockY();
        z = at.getBlockZ();
        this.block = block;
        this.radius = radius;
        this.owner = owner;
        this.ownerName = ownerName;
        name = "Регион";
    }

    Claim(int id, ConfigurationSection s) {
        this.id = id;
        world = s.getString("world");
        x = s.getInt("x");
        y = s.getInt("y");
        z = s.getInt("z");
        block = Material.valueOf(s.getString("block"));
        radius = s.getInt("radius");
        owner = UUID.fromString(s.getString("owner"));
        ownerName = s.getString("owner-name");
        name = s.getString("name");
    }

    void save(ConfigurationSection s) {
        s.set("world", world);
        s.set("x", x);
        s.set("y", y);
        s.set("z", z);
        s.set("block", block.name());
        s.set("radius", radius);
        s.set("owner", owner.toString());
        s.set("owner-name", ownerName);
        s.set("name", name);
    }

    String regionId() {
        return "lr_" + id;
    }

    World world() {
        return Bukkit.getWorld(world);
    }

    Location location() {
        return new Location(world(), x, y, z);
    }

    boolean isBlock(Location l) {
        return l.getBlockX() == x && l.getBlockY() == y && l.getBlockZ() == z && l.getWorld().getName().equals(world);
    }

    boolean contains(Location l) {
        return Math.abs(l.getBlockX() - x) <= radius && Math.abs(l.getBlockY() - y) <= radius && Math.abs(l.getBlockZ() - z) <= radius && l.getWorld().getName().equals(world);
    }

    String size() {
        return radius + "x" + radius;
    }
}
