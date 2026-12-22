package de.nova.legendary;

import org.bukkit.Material;

import java.util.Locale;

public enum Weapon {
    HEART_BLADE(Material.NETHERITE_SWORD),
    STUN_AXE(Material.NETHERITE_AXE),
    LEVEL_UP_BLADE(Material.NETHERITE_SWORD),
    BATTLE_AXE(Material.NETHERITE_AXE),
    MACE(Material.MACE);

    private final Material material;

    Weapon(Material material) {
        this.material = material;
    }

    public Material material() {
        return material;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public String path(String key) {
        return "weapons." + id() + "." + key;
    }

    public static Weapon byId(String id) {
        for (Weapon weapon : values()) {
            if (weapon.id().equalsIgnoreCase(id)) {
                return weapon;
            }
        }
        return null;
    }
}
