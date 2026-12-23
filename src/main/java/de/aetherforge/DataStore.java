package de.aetherforge;

import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** Everything that must survive a restart. Stored in data.yml. */
public final class DataStore {
    public record Ban(UUID victim, String victimName, UUID wielder, String wielderName) {
    }

    private final AetherforgePlugin plugin;
    private final File file;
    private boolean dirty;

    private final Map<Weapon, Set<UUID>> issued = new EnumMap<>(Weapon.class);
    private final Set<UUID> revoked = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, UUID> bladeHolders = new HashMap<>();
    private final Set<String> forges = new HashSet<>();
    // Read from the async login thread.
    private final Map<UUID, Ban> bans = new ConcurrentHashMap<>();

    public DataStore(AetherforgePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
        for (Weapon weapon : Weapon.values()) {
            issued.put(weapon, new HashSet<>());
        }
        load();
    }

    // --- issued weapons -------------------------------------------------

    public boolean exists(Weapon weapon) {
        return !issued.get(weapon).isEmpty();
    }

    public void issue(Weapon weapon, UUID instance) {
        issued.get(weapon).add(instance);
        saveNow();
    }

    public void forget(Weapon weapon, UUID instance) {
        if (issued.get(weapon).remove(instance)) {
            bladeHolders.remove(instance);
            saveNow();
        }
    }

    /** Allows the weapon to be crafted again; existing copies become invalid. */
    public void revokeAll(Weapon weapon) {
        Set<UUID> instances = issued.get(weapon);
        revoked.addAll(instances);
        instances.forEach(bladeHolders::remove);
        instances.clear();
        saveNow();
    }

    public boolean isRevoked(UUID instance) {
        return revoked.contains(instance);
    }

    // --- level up blade -------------------------------------------------

    public int kills(UUID player) {
        return kills.getOrDefault(player, 0);
    }

    public void setKills(UUID player, int amount) {
        if (amount <= 0) {
            kills.remove(player);
        } else {
            kills.put(player, amount);
        }
        dirty = true;
    }

    public UUID bladeHolder(UUID instance) {
        return bladeHolders.get(instance);
    }

    public Set<UUID> bladesHeldBy(UUID player) {
        Set<UUID> result = new HashSet<>();
        bladeHolders.forEach((instance, holder) -> {
            if (holder.equals(player)) {
                result.add(instance);
            }
        });
        return result;
    }

    public void setBladeHolder(UUID instance, UUID player) {
        bladeHolders.put(instance, player);
        dirty = true;
    }

    // --- bans -----------------------------------------------------------

    public Ban ban(UUID victim) {
        return bans.get(victim);
    }

    public List<Ban> bans() {
        return new ArrayList<>(bans.values());
    }

    public void addBan(Ban ban) {
        bans.put(ban.victim(), ban);
        saveNow();
    }

    public void removeBan(UUID victim) {
        if (bans.remove(victim) != null) {
            saveNow();
        }
    }

    // --- aetherforges ---------------------------------------------------

    private static String key(Block block) {
        return block.getWorld().getUID() + "," + block.getX() + "," + block.getY() + "," + block.getZ();
    }

    public boolean isForge(Block block) {
        return forges.contains(key(block));
    }

    /** All recorded Aetherforges in loaded chunks. */
    public Set<Block> loadedForges() {
        Set<Block> result = new HashSet<>();
        for (String key : forges) {
            String[] parts = key.split(",");
            World world = plugin.getServer().getWorld(UUID.fromString(parts[0]));
            int x = Integer.parseInt(parts[1]);
            int z = Integer.parseInt(parts[3]);
            if (world != null && world.isChunkLoaded(x >> 4, z >> 4)) {
                result.add(world.getBlockAt(x, Integer.parseInt(parts[2]), z));
            }
        }
        return result;
    }

    public void addForge(Block block) {
        forges.add(key(block));
        saveNow();
    }

    public void removeForge(Block block) {
        if (forges.remove(key(block))) {
            saveNow();
        }
    }

    // --- persistence ----------------------------------------------------

    private void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (Exception e) {
            // Continuing would overwrite the file with empty data and lose all progress.
            throw new IllegalStateException("data.yml is corrupted and was not loaded", e);
        }
        for (Weapon weapon : Weapon.values()) {
            for (String id : yaml.getStringList("issued." + weapon.id())) {
                issued.get(weapon).add(UUID.fromString(id));
            }
        }
        yaml.getStringList("revoked").forEach(id -> revoked.add(UUID.fromString(id)));
        forges.addAll(yaml.getStringList("forges"));

        ConfigurationSection killSection = yaml.getConfigurationSection("kills");
        if (killSection != null) {
            for (String id : killSection.getKeys(false)) {
                kills.put(UUID.fromString(id), killSection.getInt(id));
            }
        }
        ConfigurationSection holderSection = yaml.getConfigurationSection("blade-holders");
        if (holderSection != null) {
            for (String id : holderSection.getKeys(false)) {
                bladeHolders.put(UUID.fromString(id), UUID.fromString(holderSection.getString(id)));
            }
        }
        ConfigurationSection banSection = yaml.getConfigurationSection("bans");
        if (banSection != null) {
            for (String id : banSection.getKeys(false)) {
                UUID victim = UUID.fromString(id);
                bans.put(victim, new Ban(victim, banSection.getString(id + ".name"),
                        UUID.fromString(banSection.getString(id + ".wielder")),
                        banSection.getString(id + ".wielder-name")));
            }
        }
    }

    public void saveIfDirty() {
        if (dirty) {
            saveNow();
        }
    }

    private void saveNow() {
        YamlConfiguration yaml = new YamlConfiguration();
        issued.forEach((weapon, ids) -> yaml.set("issued." + weapon.id(), strings(ids)));
        yaml.set("revoked", strings(revoked));
        yaml.set("forges", new ArrayList<>(forges));
        kills.forEach((player, amount) -> yaml.set("kills." + player, amount));
        bladeHolders.forEach((instance, holder) -> yaml.set("blade-holders." + instance, holder.toString()));
        for (Ban ban : bans.values()) {
            String base = "bans." + ban.victim() + ".";
            yaml.set(base + "name", ban.victimName());
            yaml.set(base + "wielder", ban.wielder().toString());
            yaml.set(base + "wielder-name", ban.wielderName());
        }
        try {
            Path target = file.toPath();
            Files.createDirectories(target.getParent());
            Path temp = target.resolveSibling("data.yml.tmp");
            Files.writeString(temp, yaml.saveToString());
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            dirty = false;
        } catch (IOException e) {
            dirty = true;
            plugin.getLogger().log(Level.SEVERE, "Could not save data.yml", e);
        }
    }

    private static List<String> strings(Set<UUID> ids) {
        return ids.stream().map(UUID::toString).toList();
    }
}
