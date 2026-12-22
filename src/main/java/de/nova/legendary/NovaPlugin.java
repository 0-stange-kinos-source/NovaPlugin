package de.nova.legendary;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

public final class NovaPlugin extends JavaPlugin {
    private static final Component PREFIX = MiniMessage.miniMessage().deserialize("<dark_gray>[<light_purple>Nova<dark_gray>] ");

    private DataStore data;
    private Items items;
    private Recipes recipes;
    private LevelBlade levelBlade;
    private Stuns stuns;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();

        data = new DataStore(this);
        items = new Items(this);
        recipes = new Recipes(this);
        levelBlade = new LevelBlade(this);
        stuns = new Stuns(this);

        register(levelBlade);
        register(stuns);
        register(new ForgeListener(this));
        register(new CombatListener(this));
        register(new ProtectionListener(this));
        register(new DashListener(this));

        NovaCommand executor = new NovaCommand(this);
        PluginCommand command = getCommand("nova");
        command.setExecutor(executor);
        command.setTabCompleter(executor);

        getServer().getScheduler().runTaskTimer(this, new InventoryScanner(this), 5L, 5L);
        getServer().getScheduler().runTaskTimer(this, data::saveIfDirty, 100L, 100L);
    }

    @Override
    public void onDisable() {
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
