package de.aetherforge;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Matches the Aetherforge grid against the recipes in config.yml. */
public final class Recipes {
    public enum Problem {NONE, DISABLED, ALREADY_EXISTS, HEAD_WITHOUT_OWNER, DUPLICATE_HEAD}

    public record Match(Weapon weapon, Problem problem) {
    }

    private final AetherforgePlugin plugin;

    public Recipes(AetherforgePlugin plugin) {
        this.plugin = plugin;
    }

    /** The nine recipe slots; null means empty. */
    public Material[] recipe(Weapon weapon) {
        Material[] result = new Material[9];
        List<String> names = plugin.cfg().getStringList("recipes." + weapon.id());
        for (int i = 0; i < 9 && i < names.size(); i++) {
            String name = names.get(i);
            if (name.equalsIgnoreCase("EMPTY")) {
                continue;
            }
            result[i] = Material.matchMaterial(name);
            if (result[i] == null) {
                plugin.getLogger().warning("Unknown item '" + name + "' in recipe " + weapon.id());
                return new Material[9];
            }
        }
        return result;
    }

    public void setRecipe(Weapon weapon, Material[] materials) {
        List<String> names = new ArrayList<>();
        for (Material material : materials) {
            names.add(material == null ? "EMPTY" : material.name());
        }
        plugin.cfg().set("recipes." + weapon.id(), names);
        plugin.saveConfig();
    }

    /** The weapon whose recipe lies in the grid, or null if none matches. */
    public Match match(ItemStack[] matrix) {
        Material[] grid = new Material[9];
        for (int i = 0; i < 9 && i < matrix.length; i++) {
            ItemStack item = matrix[i];
            if (item == null || item.isEmpty()) {
                continue;
            }
            if (plugin.items().isSpecial(item)) {
                return null;
            }
            grid[i] = item.getType();
        }
        Material[] normalizedGrid = normalize(grid);
        for (Weapon weapon : Weapon.values()) {
            Material[] recipe = normalize(recipe(weapon));
            if (!isEmpty(recipe) && Arrays.equals(recipe, normalizedGrid)) {
                return new Match(weapon, problem(weapon, matrix));
            }
        }
        return null;
    }

    private Problem problem(Weapon weapon, ItemStack[] matrix) {
        if (!plugin.enabled(weapon)) {
            return Problem.DISABLED;
        }
        if (plugin.cfg().getBoolean("crafting.once-only") && plugin.data().exists(weapon)) {
            return Problem.ALREADY_EXISTS;
        }
        if (plugin.cfg().getBoolean("crafting.unique-heads")) {
            Set<UUID> owners = new HashSet<>();
            for (ItemStack item : matrix) {
                if (item == null || item.getType() != Material.PLAYER_HEAD) {
                    continue;
                }
                UUID owner = Items.headOwner(item);
                if (owner == null) {
                    return Problem.HEAD_WITHOUT_OWNER;
                }
                if (!owners.add(owner)) {
                    return Problem.DUPLICATE_HEAD;
                }
            }
        }
        return Problem.NONE;
    }

    private static boolean isEmpty(Material[] grid) {
        return Arrays.stream(grid).allMatch(material -> material == null);
    }

    /** Moves the pattern to the top left, so small recipes work anywhere in the grid. */
    private static Material[] normalize(Material[] grid) {
        Material[] result = new Material[9];
        int minRow = 3;
        int minColumn = 3;
        for (int i = 0; i < 9; i++) {
            if (grid[i] != null) {
                minRow = Math.min(minRow, i / 3);
                minColumn = Math.min(minColumn, i % 3);
            }
        }
        for (int i = 0; i < 9; i++) {
            if (grid[i] != null) {
                result[(i / 3 - minRow) * 3 + i % 3 - minColumn] = grid[i];
            }
        }
        return result;
    }
}
