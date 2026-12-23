package de.aetherforge;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class AetherforgeCommand implements TabExecutor {
    private static final List<String> SUBCOMMANDS = List.of("help", "give", "forge", "recipe", "dash", "enchant",
            "progress", "progressreset", "bans", "unique", "settings", "get", "set", "default", "reload");
    private static final Map<String, Double> LIMITS = Map.of(
            "weapons.mace.dash-range", 50.0,
            "weapons.heart-blade.regen-level", 255.0,
            "heads.drop-chance", 100.0,
            "dragon-egg.hearts", 512.0);
    private static final double DEFAULT_LIMIT = 100_000;

    private final AetherforgePlugin plugin;

    public AetherforgeCommand(AetherforgePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        boolean viewsRecipe = sub.equals("recipe") && (args.length < 2 || args[1].equalsIgnoreCase("show"));
        if (!sender.hasPermission("aetherforge.admin") && !(viewsRecipe && sender.hasPermission("aetherforge.recipes"))) {
            error(sender, "You do not have permission to do that.");
            return true;
        }
        switch (sub) {
            case "give" -> give(sender, args);
            case "forge" -> forge(sender, args);
            case "recipe" -> recipe(sender, args);
            case "dash" -> dash(sender, args);
            case "enchant" -> enchant(sender, args);
            case "progress" -> progress(sender, args);
            case "progressreset" -> progressReset(sender, args);
            case "bans" -> bans(sender, args);
            case "unique" -> unique(sender, args);
            case "settings" -> settings(sender, args);
            case "get" -> get(sender, args);
            case "set" -> set(sender, args);
            case "default" -> resetToDefault(sender, args);
            case "reload" -> {
                plugin.reloadConfig();
                ok(sender, "config.yml reloaded.");
            }
            default -> help(sender);
        }
        return true;
    }

    private void help(CommandSender sender) {
        ok(sender, "All commands:");
        for (String line : List.of(
                "give <player> <weapon> <gray>- Give a weapon",
                "forge [player] [amount] <gray>- Give an Aetherforge",
                "recipe show [weapon] <gray>- View a recipe",
                "recipe set <weapon> <slot 1-9> <item|empty> <gray>- Change a recipe",
                "dash range|cooldown <value> <gray>- Configure the Mace dash",
                "enchant <weapon> <enchantment> <level> <gray>- Level 0 removes it",
                "progress show|set|reset <player> [kills] <gray>- Level Up Blade kills",
                "progressreset <reason> on|off <gray>- When progress is lost",
                "bans list|remove|clear [player] <gray>- Level Up Blade bans",
                "unique status|reset [weapon] <gray>- Allow a weapon to be crafted again",
                "settings [search] <gray>- Show all settings",
                "get|set|default <key> [value] <gray>- Read, change or reset a setting",
                "reload <gray>- Reload config.yml")) {
            // The usage placeholders are not MiniMessage tags, so only the grey part is parsed.
            String[] parts = line.split(" <gray>", 2);
            sender.sendMessage(Component.text("/aetherforge " + parts[0] + " ",
                    NamedTextColor.YELLOW).append(AetherforgePlugin.text("<gray>" + parts[1])));
        }
    }

    // --- items ----------------------------------------------------------

    private void give(CommandSender sender, String[] args) {
        if (args.length < 3) {
            usage(sender, "give <player> <weapon>");
            return;
        }
        Player target = plugin.getServer().getPlayerExact(args[1]);
        Weapon weapon = Weapon.byId(args[2]);
        if (target == null) {
            error(sender, "That player is not online.");
        } else if (weapon == null) {
            unknownWeapon(sender);
        } else if (plugin.cfg().getBoolean("crafting.once-only") && plugin.data().exists(weapon)) {
            error(sender, "This weapon already exists. Free it with: /aetherforge unique reset " + weapon.id());
        } else if (target.getInventory().firstEmpty() == -1) {
            error(sender, "That player's inventory is full.");
        } else {
            target.getInventory().addItem(plugin.items().issue(weapon));
            ok(sender, target.getName() + " received " + weapon.id() + ".");
        }
    }

    private void forge(CommandSender sender, String[] args) {
        Player target = args.length > 1 ? plugin.getServer().getPlayerExact(args[1])
                : sender instanceof Player player ? player : null;
        if (target == null) {
            error(sender, args.length > 1 ? "That player is not online." : "Usage: /aetherforge forge <player>");
            return;
        }
        Integer amount = args.length > 2 ? parseInt(args[2]) : Integer.valueOf(1);
        if (amount == null || amount < 1 || amount > 64) {
            error(sender, "The amount must be between 1 and 64.");
            return;
        }
        for (ItemStack rest : target.getInventory().addItem(plugin.items().forge(amount)).values()) {
            target.getWorld().dropItem(target.getLocation(), rest);
        }
        ok(sender, target.getName() + " received " + amount + "x Aetherforge.");
    }

    private void recipe(CommandSender sender, String[] args) {
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "show";
        if (action.equals("show") && args.length < 3) {
            Arrays.stream(Weapon.values()).forEach(weapon -> showRecipe(sender, weapon));
            return;
        }
        Weapon weapon = args.length > 2 ? Weapon.byId(args[2]) : null;
        if (weapon == null) {
            unknownWeapon(sender);
        } else if (action.equals("show")) {
            showRecipe(sender, weapon);
        } else if (action.equals("set") && args.length == 5) {
            Integer slot = parseInt(args[3]);
            boolean empty = args[4].equalsIgnoreCase("empty");
            Material material = empty ? null : Material.matchMaterial(args[4]);
            if (slot == null || slot < 1 || slot > 9) {
                error(sender, "The slot must be between 1 (top left) and 9 (bottom right).");
            } else if (!empty && (material == null || !material.isItem() || material.isAir())) {
                error(sender, "That item does not exist.");
            } else {
                Material[] recipe = plugin.recipes().recipe(weapon);
                recipe[slot - 1] = material;
                plugin.recipes().setRecipe(weapon, recipe);
                showRecipe(sender, weapon);
            }
        } else {
            usage(sender, "recipe show [weapon] | recipe set <weapon> <1-9> <item|empty>");
        }
    }

    private void showRecipe(CommandSender sender, Weapon weapon) {
        Material[] recipe = plugin.recipes().recipe(weapon);
        ok(sender, weapon.id() + ":");
        for (int row = 0; row < 3; row++) {
            List<String> names = new ArrayList<>();
            for (int column = 0; column < 3; column++) {
                Material material = recipe[row * 3 + column];
                names.add(material == null ? "<dark_gray>empty" : "<white><lang:" + material.translationKey() + ">");
            }
            sender.sendMessage(AetherforgePlugin.text("  " + String.join(" <gray>| ", names)));
        }
    }

    private void unique(CommandSender sender, String[] args) {
        if (args.length == 3 && args[1].equalsIgnoreCase("reset")) {
            Weapon weapon = Weapon.byId(args[2]);
            if (weapon == null) {
                unknownWeapon(sender);
                return;
            }
            plugin.data().revokeAll(weapon);
            ok(sender, weapon.id() + " can be crafted again. Old copies disappear from inventories.");
            return;
        }
        for (Weapon weapon : Weapon.values()) {
            ok(sender, weapon.id() + ": " + (plugin.data().exists(weapon) ? "<red>already taken" : "<green>available"));
        }
    }

    // --- shortcuts for settings -----------------------------------------

    private void dash(CommandSender sender, String[] args) {
        if (args.length == 3 && (args[1].equalsIgnoreCase("range") || args[1].equalsIgnoreCase("cooldown"))) {
            change(sender, Weapon.MACE.path("dash-" + args[1].toLowerCase(Locale.ROOT)), args[2]);
        } else {
            usage(sender, "dash range <blocks> | dash cooldown <seconds>");
        }
    }

    private void enchant(CommandSender sender, String[] args) {
        Weapon weapon = args.length > 1 ? Weapon.byId(args[1]) : null;
        if (args.length != 4) {
            usage(sender, "enchant <weapon> <enchantment> <level>");
            return;
        }
        String name = args[2].toLowerCase(Locale.ROOT).replaceFirst("^minecraft:", "");
        Integer level = parseInt(args[3]);
        if (weapon == null) {
            unknownWeapon(sender);
        } else if (!name.matches("[a-z0-9_]+") || Items.enchantment(name) == null) {
            error(sender, "That enchantment does not exist.");
        } else if (level == null || level < 0 || level > 255) {
            error(sender, "The level must be between 0 and 255.");
        } else {
            save(weapon.path("enchantments." + name), level);
            ok(sender, weapon.id() + ": " + name + " " + level);
        }
    }

    private void progressReset(CommandSender sender, String[] args) {
        ConfigurationSection rules = plugin.cfg().getConfigurationSection(Weapon.LEVEL_UP_BLADE.path("progress-reset"));
        if (args.length == 3 && rules.contains(args[1].toLowerCase(Locale.ROOT))) {
            change(sender, Weapon.LEVEL_UP_BLADE.path("progress-reset." + args[1].toLowerCase(Locale.ROOT)), args[2]);
            return;
        }
        for (String reason : rules.getKeys(false)) {
            ok(sender, reason + ": " + (rules.getBoolean(reason) ? "<green>on" : "<red>off"));
        }
        usage(sender, "progressreset <reason> on|off");
    }

    // --- level up blade -------------------------------------------------

    private void progress(CommandSender sender, String[] args) {
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        OfflinePlayer target = args.length > 2 ? plugin.getServer().getOfflinePlayerIfCached(args[2]) : null;
        Integer amount = action.equals("reset") ? Integer.valueOf(0) : args.length > 3 ? parseInt(args[3]) : null;
        if (args.length < 3) {
            usage(sender, "progress show|set|reset <player> [kills]");
        } else if (target == null) {
            error(sender, "That player has never been on this server.");
        } else if (action.equals("show")) {
            ok(sender, target.getName() + ": " + plugin.data().kills(target.getUniqueId()) + " Kills");
        } else if ((action.equals("set") || action.equals("reset")) && amount != null && amount >= 0) {
            plugin.levelBlade().setKills(target.getUniqueId(), amount);
            ok(sender, target.getName() + " now has " + amount + " Kills.");
        } else {
            usage(sender, "progress show|set|reset <player> [kills]");
        }
    }

    private void bans(CommandSender sender, String[] args) {
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";
        List<DataStore.Ban> bans = plugin.data().bans();
        switch (action) {
            case "clear" -> {
                bans.forEach(plugin.levelBlade()::release);
                ok(sender, bans.size() + " bans lifted.");
            }
            case "remove" -> {
                DataStore.Ban ban = args.length < 3 ? null : bans.stream()
                        .filter(entry -> entry.victimName().equalsIgnoreCase(args[2])).findFirst().orElse(null);
                if (ban == null) {
                    error(sender, "That player is not banned by the Level Up Blade.");
                } else {
                    plugin.levelBlade().release(ban);
                }
            }
            default -> {
                ok(sender, bans.size() + " players banned");
                bans.forEach(ban -> ok(sender, ban.victimName() + " <gray>by " + ban.wielderName()));
            }
        }
    }

    // --- generic settings -----------------------------------------------

    /** All single values in config.yml, including enchantments added later. */
    private List<String> settingKeys() {
        return plugin.cfg().getKeys(true).stream()
                .filter(key -> !plugin.cfg().isConfigurationSection(key) && !key.startsWith("recipes."))
                .toList();
    }

    private void settings(CommandSender sender, String[] args) {
        String search = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        for (String key : settingKeys()) {
            if (key.contains(search)) {
                show(sender, key);
            }
        }
    }

    private void get(CommandSender sender, String[] args) {
        if (args.length < 2 || !settingKeys().contains(args[1])) {
            unknownSetting(sender);
        } else {
            show(sender, args[1]);
        }
    }

    private void set(CommandSender sender, String[] args) {
        if (args.length < 3) {
            usage(sender, "set <key> <value>");
        } else if (!settingKeys().contains(args[1])) {
            unknownSetting(sender);
        } else {
            change(sender, args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
        }
    }

    private void resetToDefault(CommandSender sender, String[] args) {
        Configuration defaults = plugin.cfg().getDefaults();
        if (args.length < 2 || !settingKeys().contains(args[1])) {
            unknownSetting(sender);
        } else {
            // Enchantments added by command have no default, so they are removed.
            save(args[1], defaults.isSet(args[1]) ? defaults.get(args[1]) : null);
            show(sender, args[1]);
        }
    }

    private void change(CommandSender sender, String key, String input) {
        Object current = plugin.cfg().get(key);
        Object value;
        if (current instanceof Boolean) {
            value = switch (input.toLowerCase(Locale.ROOT)) {
                case "on", "true" -> true;
                case "off", "false" -> false;
                default -> null;
            };
            if (value == null) {
                error(sender, "Only on and off are allowed.");
                return;
            }
        } else if (current instanceof Number) {
            double limit = key.contains(".enchantments.") ? 255 : LIMITS.getOrDefault(key, DEFAULT_LIMIT);
            double min = key.equals("dragon-egg.hearts") ? 1 : 0;
            boolean whole = current instanceof Integer && !(plugin.cfg().getDefaults().get(key) instanceof Double);
            Double number = parseDouble(input);
            if (number == null || number < min || number > limit || whole && number != Math.rint(number)) {
                error(sender, "Enter a " + (whole ? "whole " : "") + "number from " + format(min) + " to " + format(limit) + ".");
                return;
            }
            value = whole ? (Object) number.intValue() : number;
        } else {
            value = input;
        }
        save(key, value);
        show(sender, key);
    }

    private void save(String key, Object value) {
        plugin.cfg().set(key, value);
        plugin.saveConfig();
    }

    private void show(CommandSender sender, String key) {
        sender.sendMessage(AetherforgePlugin.text("<yellow>" + key + " <gray>= ")
                .append(Component.text(String.valueOf(plugin.cfg().get(key)))));
    }

    // --- helpers --------------------------------------------------------

    private static String format(double number) {
        return String.valueOf((long) number);
    }

    private static Integer parseInt(String input) {
        try {
            return Integer.valueOf(input);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double parseDouble(String input) {
        try {
            double number = Double.parseDouble(input.replace(',', '.'));
            return Double.isFinite(number) ? number : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void ok(CommandSender sender, String text) {
        sender.sendMessage(AetherforgePlugin.message("<white>" + text));
    }

    private static void error(CommandSender sender, String text) {
        sender.sendMessage(AetherforgePlugin.message("<red>" + text));
    }

    private static void usage(CommandSender sender, String usage) {
        sender.sendMessage(AetherforgePlugin.message("<gray>Usage: ")
                .append(Component.text("/aetherforge " + usage)));
    }

    private static void unknownWeapon(CommandSender sender) {
        error(sender, "Weapons: " + String.join(", ", Arrays.stream(Weapon.values()).map(Weapon::id).toList()));
    }

    private static void unknownSetting(CommandSender sender) {
        error(sender, "That setting does not exist. See /aetherforge settings for all of them.");
    }

    // --- tab completion -------------------------------------------------

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        String current = args[args.length - 1].toLowerCase(Locale.ROOT);
        Predicate<String> matches = option -> option.toLowerCase(Locale.ROOT).contains(current);
        if (!sender.hasPermission("aetherforge.admin")) {
            return Stream.of(args.length == 1 ? "recipe" : args.length == 2 ? "show" : "")
                    .filter(option -> !option.isEmpty()).filter(matches).toList();
        }
        return options(args).filter(matches).limit(200).toList();
    }

    private Stream<String> options(String[] args) {
        if (args.length == 1) {
            return SUBCOMMANDS.stream();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String second = args[1].toLowerCase(Locale.ROOT);
        return switch (args.length) {
            case 2 -> switch (sub) {
                case "give", "forge" -> players();
                case "recipe" -> Stream.of("show", "set");
                case "dash" -> Stream.of("range", "cooldown");
                case "enchant" -> weapons();
                case "progress" -> Stream.of("show", "set", "reset");
                case "progressreset" -> plugin.cfg()
                        .getConfigurationSection(Weapon.LEVEL_UP_BLADE.path("progress-reset")).getKeys(false).stream();
                case "bans" -> Stream.of("list", "remove", "clear");
                case "unique" -> Stream.of("status", "reset");
                case "get", "set", "default" -> settingKeys().stream();
                default -> Stream.empty();
            };
            case 3 -> switch (sub) {
                case "give", "recipe" -> weapons();
                case "unique" -> second.equals("reset") ? weapons() : Stream.empty();
                case "enchant" -> RegistryAccess.registryAccess()
                        .getRegistry(RegistryKey.ENCHANTMENT)
                        .stream().map(enchantment -> enchantment.getKey().getKey());
                case "progress" -> players();
                case "progressreset" -> Stream.of("on", "off");
                case "bans" -> plugin.data().bans().stream().map(DataStore.Ban::victimName);
                case "set" -> plugin.cfg().isBoolean(args[1]) ? Stream.of("on", "off")
                        : Stream.of(String.valueOf(plugin.cfg().get(args[1], "")));
                default -> Stream.empty();
            };
            case 4 -> sub.equals("recipe") && second.equals("set")
                    ? Stream.of("1", "2", "3", "4", "5", "6", "7", "8", "9") : Stream.empty();
            case 5 -> sub.equals("recipe") && second.equals("set")
                    ? Stream.concat(Stream.of("empty"), Arrays.stream(Material.values())
                    .filter(material -> !material.isLegacy() && material.isItem() && !material.isAir())
                    .map(material -> material.name().toLowerCase(Locale.ROOT))) : Stream.empty();
            default -> Stream.empty();
        };
    }

    private Stream<String> players() {
        return plugin.getServer().getOnlinePlayers().stream().map(Player::getName);
    }

    private static Stream<String> weapons() {
        return Arrays.stream(Weapon.values()).map(Weapon::id);
    }
}
