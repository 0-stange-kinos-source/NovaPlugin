package de.aetherforge;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.inventory.meta.components.UseCooldownComponent;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** Creates and recognises the plugin's custom items. */
public final class Items {
    /** Increase when build() changes, so that existing weapons are rebuilt. */
    private static final int BUILD_VERSION = 2;

    private final AetherforgePlugin plugin;
    private final NamespacedKey weaponKey;
    private final NamespacedKey instanceKey;
    private final NamespacedKey revisionKey;
    private final NamespacedKey forgeKey;
    private final NamespacedKey dashKey;

    public Items(AetherforgePlugin plugin) {
        this.plugin = plugin;
        this.weaponKey = AetherforgePlugin.key("weapon");
        this.instanceKey = AetherforgePlugin.key("instance");
        this.revisionKey = AetherforgePlugin.key("revision");
        this.forgeKey = AetherforgePlugin.key("aetherforge");
        this.dashKey = AetherforgePlugin.key("dash");
    }

    /** The weapon type of an item, or null if it is not a legendary. */
    public Weapon weapon(ItemStack item) {
        if (item == null || (item.getType() != Material.NETHERITE_SWORD
                && item.getType() != Material.NETHERITE_AXE && item.getType() != Material.MACE)) {
            return null;
        }
        String id = item.getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
        return id == null ? null : Weapon.byId(id);
    }

    public UUID instance(ItemStack item) {
        String id = item.getPersistentDataContainer().get(instanceKey, PersistentDataType.STRING);
        return id == null ? null : UUID.fromString(id);
    }

    /** The legendary in the player's main hand, if it is of this type and enabled. */
    public boolean holds(Player player, Weapon weapon) {
        return plugin.enabled(weapon) && weapon(player.getInventory().getItemInMainHand()) == weapon;
    }

    /** Creates a real weapon and records it as existing. */
    public ItemStack issue(Weapon weapon) {
        UUID instance = UUID.randomUUID();
        plugin.data().issue(weapon, instance);
        return build(weapon, instance);
    }

    public ItemStack preview(Weapon weapon) {
        return build(weapon, null);
    }

    /** Rebuilds a weapon if the settings changed since it was made; null if it is up to date. */
    public ItemStack refreshed(ItemStack item, Weapon weapon) {
        Integer revision = item.getPersistentDataContainer().get(revisionKey, PersistentDataType.INTEGER);
        if (revision != null && revision == revision(weapon)) {
            return null;
        }
        return build(weapon, instance(item));
    }

    private int revision(Weapon weapon) {
        ConfigurationSection section = plugin.cfg().getConfigurationSection("weapons." + weapon.id());
        int settings = section.getValues(true).entrySet().stream()
                .filter(entry -> !(entry.getValue() instanceof ConfigurationSection))
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .sorted().toList().hashCode();
        return Objects.hash(BUILD_VERSION, glint(), settings);
    }

    private boolean glint() {
        return plugin.cfg().getBoolean("general.enchantment-glint");
    }

    /** The name the resource pack uses to pick the texture. Without the pack it changes nothing. */
    private static void setModel(ItemMeta meta, String id) {
        CustomModelDataComponent model = meta.getCustomModelDataComponent();
        model.setStrings(List.of("aetherforge:" + id));
        meta.setCustomModelDataComponent(model);
    }

    private ItemStack build(Weapon weapon, UUID instance) {
        ItemStack item = ItemStack.of(weapon.material());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(plain(plugin.cfg().getString(weapon.path("name"))));
        meta.lore(List.of(plain(plugin.cfg().getString(weapon.path("lore")))));
        meta.setUnbreakable(true);
        meta.setEnchantmentGlintOverride(glint() ? null : false);
        setModel(meta, weapon.id());

        ConfigurationSection enchantments = plugin.cfg().getConfigurationSection(weapon.path("enchantments"));
        if (enchantments != null) {
            for (String name : enchantments.getKeys(false)) {
                Enchantment enchantment = enchantment(name);
                int level = enchantments.getInt(name);
                if (enchantment != null && level > 0) {
                    meta.addEnchant(enchantment, Math.min(level, 255), true);
                }
            }
        }

        // Setting any modifier replaces the item's defaults, so damage and speed are both needed.
        // The vanilla keys make the client show them like normal weapon stats.
        meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(
                NamespacedKey.minecraft("base_attack_damage"),
                plugin.cfg().getDouble(weapon.path("attack-damage")) - 1,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        meta.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(
                NamespacedKey.minecraft("base_attack_speed"),
                plugin.cfg().getDouble(weapon.path("attack-speed")) - 4,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));

        if (weapon == Weapon.MACE) {
            // Own cooldown group, so normal maces are not blocked by the dash.
            UseCooldownComponent cooldown = meta.getUseCooldown();
            cooldown.setCooldownGroup(dashKey);
            cooldown.setCooldownSeconds(1);
            meta.setUseCooldown(cooldown);
        }

        var pdc = meta.getPersistentDataContainer();
        pdc.set(weaponKey, PersistentDataType.STRING, weapon.id());
        pdc.set(revisionKey, PersistentDataType.INTEGER, revision(weapon));
        if (instance != null) {
            pdc.set(instanceKey, PersistentDataType.STRING, instance.toString());
        }
        item.setItemMeta(meta);
        return item;
    }

    public static Enchantment enchantment(String name) {
        NamespacedKey key = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        return key == null ? null
                : RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT).get(key);
    }

    public ItemStack forge(int amount) {
        ItemStack item = ItemStack.of(Material.CRAFTING_TABLE, amount);
        item.editMeta(meta -> {
            meta.displayName(plain(plugin.cfg().getString("aetherforge.name")));
            setModel(meta, "aetherforge");
            meta.getPersistentDataContainer().set(forgeKey, PersistentDataType.BOOLEAN, true);
        });
        return item;
    }

    public boolean isForge(ItemStack item) {
        return item != null && item.getType() == Material.CRAFTING_TABLE
                && item.getPersistentDataContainer().has(forgeKey);
    }

    /** Adds the texture to an Aetherforge from before version 1.2.0; null if it already has it. */
    public ItemStack refreshedForge(ItemStack item) {
        return item.getItemMeta().hasCustomModelDataComponent() ? null : forge(item.getAmount());
    }

    public boolean isSpecial(ItemStack item) {
        return weapon(item) != null || isForge(item);
    }

    public static ItemStack head(OfflinePlayer player) {
        ItemStack item = ItemStack.of(Material.PLAYER_HEAD);
        item.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(player.getPlayerProfile()));
        return item;
    }

    /** The player a head belongs to, or null for heads without an owner. */
    public static UUID headOwner(ItemStack item) {
        if (item.getItemMeta() instanceof SkullMeta meta && meta.getPlayerProfile() != null) {
            return meta.getPlayerProfile().getId();
        }
        return null;
    }

    private static Component plain(String miniMessage) {
        return AetherforgePlugin.text(miniMessage).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
