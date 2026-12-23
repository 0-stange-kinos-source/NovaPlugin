package de.aetherforge;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class AetherforgePlugin extends JavaPlugin {
    private static final String OLD_NAME = "NovaPlugin";
    /** Kept from the time the plugin was called NovaPlugin, so existing items stay valid. */
    private static final String KEY_NAMESPACE = "novaplugin";
    private static final Component PREFIX = MiniMessage.miniMessage().deserialize("<dark_gray>[<light_purple>Aetherforge<dark_gray>] ");

    private DataStore data;
    private Items items;
    private Recipes recipes;
    private LevelBlade levelBlade;
    private Stuns stuns;
    private ForgeDisplays forgeDisplays;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin(OLD_NAME) != null) {
            getLogger().severe("NovaPlugin is still installed. Delete the old NovaPlugin jar and restart the server.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        importOldData();
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();

        data = new DataStore(this);
        items = new Items(this);
        recipes = new Recipes(this);
        levelBlade = new LevelBlade(this);
        stuns = new Stuns(this);
        forgeDisplays = new ForgeDisplays(this);

        register(levelBlade);
        register(stuns);
        register(new ForgeListener(this));
        register(new CombatListener(this));
        register(new ProtectionListener(this));
        register(new DashListener(this));

        AetherforgeCommand executor = new AetherforgeCommand(this);
        PluginCommand command = getCommand("aetherforge");
        command.setExecutor(executor);
        command.setTabCompleter(executor);

        getServer().getScheduler().runTaskTimer(this, new InventoryScanner(this), 5L, 5L);
        getServer().getScheduler().runTaskTimer(this, forgeDisplays, 1L, 10L);
        getServer().getScheduler().runTaskTimer(this, data::saveIfDirty, 100L, 100L);
    }

    @Override
    public void onDisable() {
        if (forgeDisplays != null) {
            forgeDisplays.removeAll();
        }
        if (stuns != null) {
            stuns.clearAll();
        }
        if (levelBlade != null) {
            getServer().getOnlinePlayers().forEach(levelBlade::removeEffects);
        }
        if (data != null) {
            data.saveIfDirty();
        }
    }

    /** Takes over settings and progress on the first start after the rename. The old files stay as a backup. */
    private void importOldData() {
        Path target = getDataFolder().toPath();
        Path source = target.resolveSibling(OLD_NAME);
        if (Files.exists(target.resolve("config.yml")) || Files.exists(target.resolve("data.yml"))) {
            return;
        }
        try {
            // data.yml goes first: if it fails, nothing is imported and the next start tries again.
            for (String name : List.of("data.yml", "config.yml")) {
                if (Files.exists(source.resolve(name))) {
                    Files.createDirectories(target);
                    Files.copy(source.resolve(name), target.resolve(name));
                    getLogger().info("Imported " + name + " from NovaPlugin.");
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not import the NovaPlugin data", e);
        }
    }

    public static NamespacedKey key(String name) {
        return new NamespacedKey(KEY_NAMESPACE, name);
    }

    private void register(Listener listener) {
        getServer().getPluginManager().registerEvents(listener, this);
    }

    public DataStore data() {
        return data;
    }

    public Items items() {
        return items;
    }

    public Recipes recipes() {
        return recipes;
    }

    public LevelBlade levelBlade() {
        return levelBlade;
    }

    public Stuns stuns() {
        return stuns;
    }

    public ForgeDisplays forgeDisplays() {
        return forgeDisplays;
    }

    public FileConfiguration cfg() {
        return getConfig();
    }

    public boolean enabled(Weapon weapon) {
        return cfg().getBoolean(weapon.path("enabled"));
    }

    /** Reads a duration given in seconds as ticks. */
    public int ticks(String path) {
        return (int) Math.round(cfg().getDouble(path) * 20);
    }

    /** Only for text written by us or by admins; never pass player input. */
    public static Component text(String miniMessage) {
        return MiniMessage.miniMessage().deserialize(miniMessage);
    }

    public static Component message(String miniMessage) {
        return PREFIX.append(text(miniMessage));
    }
}
