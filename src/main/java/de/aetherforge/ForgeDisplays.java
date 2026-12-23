package de.aetherforge;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Covers every placed Aetherforge with a slightly larger item display. The block itself stays a
 * vanilla crafting table, so the resource pack can texture the Aetherforge without changing normal
 * crafting tables. The displays are never saved; missing ones are spawned again.
 */
public final class ForgeDisplays implements Runnable {
    private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.NORTH, BlockFace.EAST,
            BlockFace.SOUTH, BlockFace.WEST, BlockFace.DOWN};
    /** Large enough that the block does not flicker through from far away. */
    private static final float SCALE = 1.01f;

    private final AetherforgePlugin plugin;
    private final Map<Block, ItemDisplay> displays = new HashMap<>();

    public ForgeDisplays(AetherforgePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        Set<Block> wanted = plugin.data().loadedForges();
        wanted.removeIf(block -> block.getType() != Material.CRAFTING_TABLE);
        if (!plugin.cfg().getBoolean("aetherforge.custom-look")) {
            wanted.clear();
        }

        Iterator<Map.Entry<Block, ItemDisplay>> iterator = displays.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Block, ItemDisplay> entry = iterator.next();
            if (entry.getValue().isDead() || !wanted.contains(entry.getKey())) {
                entry.getValue().remove();
                iterator.remove();
            }
        }
        for (Block block : wanted) {
            Display.Brightness brightness = brightness(block);
            ItemDisplay display = displays.computeIfAbsent(block, this::spawn);
            if (!brightness.equals(display.getBrightness())) {
                display.setBrightness(brightness);
            }
        }
    }

    public void removeAll() {
        displays.values().forEach(ItemDisplay::remove);
        displays.clear();
    }

    private ItemDisplay spawn(Block block) {
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        return block.getWorld().spawn(center, ItemDisplay.class, display -> {
            display.setPersistent(false);
            display.setItemStack(plugin.items().forge(1));
            display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f(SCALE), new Quaternionf()));
            display.setViewRange(3f);
        });
    }

    /** The inside of a solid block is dark, so the light is taken from the brightest side. */
    private static Display.Brightness brightness(Block block) {
        int blockLight = 0;
        int skyLight = 0;
        for (BlockFace face : SIDES) {
            int x = block.getX() + face.getModX();
            int z = block.getZ() + face.getModZ();
            if (block.getWorld().isChunkLoaded(x >> 4, z >> 4)) {
                Block side = block.getRelative(face);
                blockLight = Math.max(blockLight, side.getLightFromBlocks());
                skyLight = Math.max(skyLight, side.getLightFromSky());
            }
        }
        return new Display.Brightness(blockLight, skyLight);
    }
}
