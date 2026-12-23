package de.aetherforge;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Regularly checks what every player carries: dragon egg, blade owner, outdated weapons. */
public final class InventoryScanner implements Runnable {
    private final AetherforgePlugin plugin;
    private final NamespacedKey eggKey;

    public InventoryScanner(AetherforgePlugin plugin) {
        this.plugin = plugin;
        this.eggKey = AetherforgePlugin.key("dragon_egg");
    }

    @Override
    public void run() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (!player.isDead()) {
                scan(player);
            }
        }
    }

    private void scan(Player player) {
        PlayerInventory inventory = player.getInventory();
        Set<UUID> blades = new HashSet<>();
        boolean hasEgg = false;

        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null) {
                continue;
            }
            hasEgg |= item.getType() == Material.DRAGON_EGG;
            ItemStack replacement = check(player, item, blades);
            if (replacement != item) {
                inventory.setItem(slot, replacement);
            }
        }
        // An item being moved with the mouse still belongs to the player.
        ItemStack cursor = player.getItemOnCursor();
        hasEgg |= cursor.getType() == Material.DRAGON_EGG;
        ItemStack replacement = check(player, cursor, blades);
        if (replacement != cursor) {
            player.setItemOnCursor(replacement);
        }

        plugin.levelBlade().updateCarried(player, blades);
        plugin.levelBlade().updateEffects(player);
        updateHearts(player, hasEgg);
    }

    /** Returns the item to keep: the same one, a refreshed one, or null to remove it. */
    private ItemStack check(Player player, ItemStack item, Set<UUID> blades) {
        if (plugin.items().isForge(item)) {
            ItemStack refreshed = plugin.items().refreshedForge(item);
            return refreshed == null ? item : refreshed;
        }
        Weapon weapon = plugin.items().weapon(item);
        if (weapon == null) {
            return item;
        }
        UUID instance = plugin.items().instance(item);
        if (instance == null || plugin.data().isRevoked(instance)) {
            player.sendMessage(AetherforgePlugin.message("<gray>This weapon was reset by an admin."));
            return null;
        }
        if (weapon == Weapon.LEVEL_UP_BLADE) {
            blades.add(instance);
        }
        ItemStack refreshed = plugin.items().refreshed(item, weapon);
        return refreshed == null ? item : refreshed;
    }

    private void updateHearts(Player player, boolean hasEgg) {
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        boolean active = hasEgg && plugin.cfg().getBoolean("dragon-egg.enabled");
        double bonus = active ? plugin.cfg().getDouble("dragon-egg.hearts") * 2 - 20 : 0;

        AttributeModifier current = maxHealth.getModifier(eggKey);
        if ((current == null ? 0 : current.getAmount()) == bonus) {
            return;
        }
        if (current != null) {
            maxHealth.removeModifier(eggKey);
        }
        if (bonus != 0) {
            // Saved with the player, otherwise the extra health would be cut off on every login.
            maxHealth.addModifier(new AttributeModifier(eggKey, bonus, AttributeModifier.Operation.ADD_NUMBER));
        }
        if (player.getHealth() > maxHealth.getValue()) {
            player.setHealth(maxHealth.getValue());
        }
    }
}
