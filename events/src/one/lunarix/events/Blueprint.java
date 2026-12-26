package one.lunarix.events;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.zip.GZIPInputStream;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.BlockVector;

/**
 * A structure from structures/: only block states, nothing else. blocks holds palette numbers, x fastest, then z, then y; it is saved as
 * gzipped two-byte numbers. offset is where the lowest corner lies relative to the point the event stands on.
 */
record Blueprint(int sizeX, int sizeY, int sizeZ, BlockVector offset, List<BlockData> palette, int[] blocks) {
    static Blueprint of(YamlConfiguration yaml) {
        String[] size = yaml.getString("size", "0,0,0").split(","), offset = yaml.getString("offset", "0,0,0").split(",");
        int x = Integer.parseInt(size[0]), y = Integer.parseInt(size[1]), z = Integer.parseInt(size[2]);
        List<BlockData> palette = yaml.getStringList("palette").stream().map(Bukkit::createBlockData).toList();
        int[] blocks = new int[x * y * z];
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(yaml.getString("blocks", ""))))) {
            byte[] raw = in.readAllBytes();
            for (int i = 0; i < blocks.length; i++) blocks[i] = (raw[2 * i] & 0xFF) << 8 | raw[2 * i + 1] & 0xFF;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Blueprint(x, y, z, new BlockVector(Integer.parseInt(offset[0]), Integer.parseInt(offset[1]), Integer.parseInt(offset[2])), palette, blocks);
    }

    BlockData at(int x, int y, int z) {
        return palette.get(blocks[(y * sizeZ + z) * sizeX + x]);
    }

    /** True where the structure has nothing in the ground, so the land there stays as it is. */
    boolean spares(int x, int y, int z) {
        int ground = -offset.getBlockY();
        if (y >= ground) return false;
        for (int i = 0; i < ground; i++) if (!at(x, i, z).getMaterial().isAir()) return false;
        return true;
    }

    /** Where blocks of this type are, from the lowest corner. */
    List<BlockVector> find(Material type) {
        List<BlockVector> found = new ArrayList<>();
        for (int i = 0; i < blocks.length; i++) if (palette.get(blocks[i]).getMaterial() == type) found.add(new BlockVector(i % sizeX, i / sizeX / sizeZ, i / sizeX % sizeZ));
        return found;
    }
}
