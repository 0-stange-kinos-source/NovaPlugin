package de.aetherforge;

import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The Aetherforge block and its crafting menu. */
public final class ForgeListener implements Listener {
    private final AetherforgePlugin plugin;
    private final Set<UUID> viewers = new HashSet<>();

    public ForgeListener(AetherforgePlugin plugin) {
        this.plugin = plugin;
    }

    // --- block ----------------------------------------------------------

    private boolean isForge(Block block) {
        return block.getType() == Material.CRAFTING_TABLE && plugin.data().isForge(block);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (plugin.items().isForge(event.getItemInHand())) {
            plugin.data().addForge(event.getBlockPlaced());
            // One tick later, when the light has been updated.
            plugin.getServer().getScheduler().runTask(plugin, plugin.forgeDisplays());
        } else {
            // Clears leftovers of a forge that was removed without a break event, e.g. by /fill.
            plugin.data().removeForge(event.getBlockPlaced());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!isForge(block)) {
            return;
        }
        boolean creative = event.getPlayer().getGameMode() == GameMode.CREATIVE;
        if (!creative && isProtected(block)) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(AetherforgePlugin.text("<red>The Aetherforge cannot be broken."));
            return;
        }
        plugin.data().removeForge(block);
        plugin.forgeDisplays().run();
        event.setDropItems(false);
        if (!creative) {
            block.getWorld().dropItemNaturally(block.getLocation(), plugin.items().forge(1));
        }
    }

    private boolean isProtected(Block block) {
        return plugin.cfg().getBoolean("aetherforge.protect") && isForge(block);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        handleExplosion(event.blockList());
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent event) {
        handleExplosion(event.blockList());
    }

    private void handleExplosion(List<Block> blocks) {
        blocks.removeIf(this::isProtected);
        blocks.stream().filter(this::isForge).toList().forEach(plugin.data()::removeForge);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiston(BlockPistonExtendEvent event) {
        // A moved forge would lose its recorded position, so this ignores the protect setting.
        event.setCancelled(event.getBlocks().stream().anyMatch(this::isForge));
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiston(BlockPistonRetractEvent event) {
        event.setCancelled(event.getBlocks().stream().anyMatch(this::isForge));
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent event) {
        if (isProtected(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    // --- menu -----------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
                || event.useInteractedBlock() == Event.Result.DENY || !isForge(event.getClickedBlock())) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking() && !player.getInventory().getItemInMainHand().isEmpty()) {
            return;
        }
        event.setCancelled(true);
        InventoryView view = MenuType.CRAFTING.builder()
                .title(AetherforgePlugin.text(plugin.cfg().getString("aetherforge.name")))
                .location(event.getClickedBlock().getLocation())
                .checkReachable(true)
                .build(player);
        player.openInventory(view);
        viewers.add(player.getUniqueId());
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        viewers.remove(event.getPlayer().getUniqueId());
    }

    private boolean isForgeMenu(InventoryView view) {
        return viewers.contains(view.getPlayer().getUniqueId())
                && view.getTopInventory() instanceof CraftingInventory inventory
                && inventory.getMatrix().length == 9;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepare(PrepareItemCraftEvent event) {
        CraftingInventory inventory = event.getInventory();
        if (!isForgeMenu(event.getView())) {
            ItemStack result = inventory.getResult();
            boolean blockedMace = result != null && result.getType() == Material.MACE
                    && plugin.cfg().getBoolean("crafting.block-vanilla-mace");
            if (blockedMace || containsSpecial(inventory.getMatrix())) {
                inventory.setResult(null);
            }
            return;
        }
        Recipes.Match match = plugin.recipes().match(inventory.getMatrix());
        if (match == null) {
            inventory.setResult(null);
        } else if (match.problem() == Recipes.Problem.NONE) {
            inventory.setResult(plugin.items().preview(match.weapon()));
        } else {
            inventory.setResult(null);
            event.getView().getPlayer().sendMessage(describe(match));
        }
    }

    private boolean containsSpecial(ItemStack[] matrix) {
        for (ItemStack item : matrix) {
            if (plugin.items().isSpecial(item)) {
                return true;
            }
        }
        return false;
    }

    private Component describe(Recipes.Match match) {
        String name = plugin.cfg().getString(match.weapon().path("name")) + "<reset>";
        return AetherforgePlugin.message(switch (match.problem()) {
            case DISABLED -> name + " <red>is currently disabled.";
            case ALREADY_EXISTS -> name + " <red>has already been crafted. Only one can exist.";
            case HEAD_WITHOUT_OWNER -> "<red>One of the heads does not belong to a player.";
            case DUPLICATE_HEAD -> "<red>Each head must come from a different player.";
            case NONE -> "";
        });
    }

    /** The result has no vanilla recipe, so taking it is handled here completely. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (event.getRawSlot() != 0 || !isForgeMenu(event.getView())) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !(event.getView().getTopInventory() instanceof CraftingInventory inventory)) {
            return;
        }
        if (!event.isLeftClick() && !event.isRightClick()) {
            return;
        }
        ItemStack[] matrix = inventory.getMatrix();
        Recipes.Match match = plugin.recipes().match(matrix);
        if (match == null) {
            return;
        }
        if (match.problem() != Recipes.Problem.NONE) {
            // Someone else may have crafted it while this menu was open.
            inventory.setResult(null);
            player.sendMessage(describe(match));
            return;
        }
        boolean toInventory = event.isShiftClick();
        if (toInventory ? player.getInventory().firstEmpty() == -1 : !event.getCursor().isEmpty()) {
            player.sendMessage(AetherforgePlugin.message("<red>You need a free slot for this."));
            return;
        }

        ItemStack weapon = plugin.items().issue(match.weapon());
        for (int i = 0; i < matrix.length; i++) {
            if (matrix[i] != null) {
                matrix[i] = matrix[i].getAmount() > 1 ? matrix[i].asQuantity(matrix[i].getAmount() - 1) : null;
            }
        }
        inventory.setMatrix(matrix);
        inventory.setResult(null);
        if (toInventory) {
            player.getInventory().addItem(weapon);
        } else {
            event.getView().setCursor(weapon);
        }
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);

        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 1f, 0.8f);
        if (plugin.cfg().getBoolean("general.announce-crafts")) {
            plugin.getServer().broadcast(AetherforgePlugin.message("<yellow>" + player.getName() + " <gray>forged "
                    + plugin.cfg().getString(match.weapon().path("name")) + "<reset><gray>!"));
        }
    }
}
