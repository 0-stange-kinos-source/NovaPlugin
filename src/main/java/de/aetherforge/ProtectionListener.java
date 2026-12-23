package de.aetherforge;

import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** Keeps legendaries unchanged and prevents them from being destroyed. */
public final class ProtectionListener implements Listener {
    private final AetherforgePlugin plugin;

    public ProtectionListener(AetherforgePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean blocksChange(Inventory inventory) {
        if (!plugin.cfg().getBoolean("general.block-enchanting")) {
            return false;
        }
        for (ItemStack item : inventory.getContents()) {
            if (plugin.items().weapon(item) != null) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent event) {
        if (blocksChange(event.getInventory())) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGrindstone(PrepareGrindstoneEvent event) {
        if (blocksChange(event.getInventory())) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSmithing(PrepareSmithingEvent event) {
        if (blocksChange(event.getInventory())) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEnchant(PrepareItemEnchantEvent event) {
        if (plugin.cfg().getBoolean("general.block-enchanting") && plugin.items().weapon(event.getItem()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        boolean blocked = event.getResult().getType() == Material.MACE
                && plugin.cfg().getBoolean("crafting.block-vanilla-mace");
        if (!blocked && event.getBlock().getState(false) instanceof org.bukkit.block.Crafter crafter) {
            for (ItemStack item : crafter.getInventory().getContents()) {
                blocked |= plugin.items().isSpecial(item);
            }
        }
        if (blocked) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFuel(FurnaceBurnEvent event) {
        if (plugin.items().isForge(event.getFuel())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        Item item = event.getEntity();
        if (plugin.cfg().getBoolean("general.protect-dropped-items")
                && plugin.items().weapon(item.getItemStack()) != null) {
            item.setUnlimitedLifetime(true);
            item.setInvulnerable(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemRemoved(EntityRemoveEvent event) {
        if (!(event.getEntity() instanceof Item item)) {
            return;
        }
        boolean destroyed = switch (event.getCause()) {
            case DEATH, DESPAWN, OUT_OF_WORLD -> true;
            default -> false;
        };
        Weapon weapon = plugin.items().weapon(item.getItemStack());
        if (!destroyed || weapon == null) {
            return;
        }
        UUID instance = plugin.items().instance(item.getItemStack());
        plugin.getLogger().warning(weapon.id() + " was destroyed (" + event.getCause() + "). Allow crafting it again with: /aetherforge unique reset " + weapon.id());
        if (instance != null && plugin.cfg().getBoolean("crafting.recraft-when-destroyed")) {
            plugin.data().forget(weapon, instance);
            plugin.getServer().broadcast(AetherforgePlugin.message(plugin.cfg().getString(weapon.path("name"))
                    + "<reset> <gray>was destroyed and can be forged again."));
        }
    }
}
