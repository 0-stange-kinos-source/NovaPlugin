package de.aetherforge;

import net.kyori.adventure.text.Component;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Kill progress, effects and bans of the Level Up Blade. */
public final class LevelBlade implements Listener {
    private static final int EFFECT_TICKS = 220;
    private static final List<PotionEffectType> EFFECTS = List.of(
            PotionEffectType.STRENGTH, PotionEffectType.SPEED, PotionEffectType.GLOWING, PotionEffectType.WEAVING);

    private final AetherforgePlugin plugin;
    /** The amplifiers this plugin gave to each player. */
    private final Map<UUID, Map<PotionEffectType, Integer>> applied = new HashMap<>();

    public LevelBlade(AetherforgePlugin plugin) {
        this.plugin = plugin;
    }

    private static String path(String key) {
        return Weapon.LEVEL_UP_BLADE.path(key);
    }

    private boolean reached(int kills, String level) {
        int needed = plugin.cfg().getInt(path("levels." + level));
        return needed > 0 && kills >= needed;
    }

    // --- progress -------------------------------------------------------

    public void onKill(Player killer, Player victim) {
        ItemStack blade = killer.getInventory().getItemInMainHand();
        UUID instance = plugin.items().instance(blade);
        if (instance == null) {
            return;
        }
        take(killer, instance);

        int before = plugin.data().kills(killer.getUniqueId());
        // The ban is an unlocked ability, so the kill that unlocks it does not ban yet.
        if (reached(before, "ban")) {
            ban(killer, victim);
        }
        int now = before + 1;
        plugin.data().setKills(killer.getUniqueId(), now);
        killer.sendActionBar(AetherforgePlugin.text("<aqua>Level Up Blade: <white>" + now + " Kills"));
        for (String level : plugin.cfg().getConfigurationSection(path("levels")).getKeys(false)) {
            if (plugin.cfg().getInt(path("levels." + level)) == now) {
                killer.sendMessage(AetherforgePlugin.message("<aqua>Level up: <white>" + levelName(level)));
                killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
            }
        }
    }

    private static String levelName(String level) {
        return switch (level) {
            case "strength-1" -> "Strength 1";
            case "strength-2" -> "Strength 2";
            case "speed-1" -> "Speed 1";
            case "speed-2" -> "Speed 2";
            case "glowing" -> "Glowing";
            case "weaving" -> "Weaving";
            case "ban" -> "Every further player kill bans!";
            default -> level;
        };
    }

    public void onDeath(Player player) {
        applied.remove(player.getUniqueId());
        if (plugin.cfg().getBoolean(path("ban.release-on-death"))) {
            releaseBans(player.getUniqueId());
        }
        resetIf("death", player.getUniqueId());
    }

    public boolean setKills(UUID player, int kills) {
        boolean lost = kills < plugin.data().kills(player);
        plugin.data().setKills(player, kills);
        if (lost && !reached(kills, "ban")) {
            releaseBans(player);
        }
        return lost;
    }

    private void resetIf(String reason, UUID player) {
        if (plugin.data().kills(player) > 0 && plugin.cfg().getBoolean(path("progress-reset." + reason))) {
            setKills(player, 0);
            Player online = plugin.getServer().getPlayer(player);
            if (online != null) {
                online.sendMessage(AetherforgePlugin.message("<red>Your Level Up Blade progress was reset."));
            }
        }
    }

    /** Called with all blades the player currently carries. */
    public void updateCarried(Player player, Set<UUID> blades) {
        for (UUID instance : blades) {
            take(player, instance);
        }
        for (UUID instance : plugin.data().bladesHeldBy(player.getUniqueId())) {
            if (!blades.contains(instance)) {
                resetIf("leave-inventory", player.getUniqueId());
            }
        }
    }

    private void take(Player player, UUID instance) {
        UUID previous = plugin.data().bladeHolder(instance);
        if (player.getUniqueId().equals(previous)) {
            return;
        }
        plugin.data().setBladeHolder(instance, player.getUniqueId());
        if (previous != null) {
            resetIf("owner-change", previous);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (plugin.items().weapon(event.getItemDrop().getItemStack()) == Weapon.LEVEL_UP_BLADE) {
            resetIf("drop", event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        removeEffects(event.getPlayer());
        resetIf("logout", event.getPlayer().getUniqueId());
    }

    // --- effects --------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent event) {
        // The hand changes after this event.
        plugin.getServer().getScheduler().runTask(plugin, () -> updateEffects(event.getPlayer()));
    }

    public void updateEffects(Player player) {
        if (!player.isOnline() || player.isDead()) {
            return;
        }
        Map<PotionEffectType, Integer> wanted = new LinkedHashMap<>();
        if (plugin.items().holds(player, Weapon.LEVEL_UP_BLADE)) {
            int kills = plugin.data().kills(player.getUniqueId());
            if (reached(kills, "strength-1")) wanted.put(PotionEffectType.STRENGTH, 0);
            if (reached(kills, "strength-2")) wanted.put(PotionEffectType.STRENGTH, 1);
            if (reached(kills, "speed-1")) wanted.put(PotionEffectType.SPEED, 0);
            if (reached(kills, "speed-2")) wanted.put(PotionEffectType.SPEED, 1);
            if (reached(kills, "glowing")) wanted.put(PotionEffectType.GLOWING, 0);
            if (reached(kills, "weaving")) wanted.put(PotionEffectType.WEAVING, 0);
        }

        Map<PotionEffectType, Integer> given = applied.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>());
        for (PotionEffectType type : EFFECTS) {
            Integer amplifier = wanted.get(type);
            Integer previous = given.get(type);
            if (previous != null && !previous.equals(amplifier)) {
                removeOwn(player, type, previous);
                given.remove(type);
            }
            if (amplifier == null) {
                continue;
            }
            PotionEffect current = player.getPotionEffect(type);
            boolean fresh = current != null && current.getAmplifier() >= amplifier
                    && (current.isInfinite() || current.getDuration() > EFFECT_TICKS - 20);
            if (!fresh) {
                player.addPotionEffect(new PotionEffect(type, EFFECT_TICKS, amplifier, true, false, true));
            }
            given.put(type, amplifier);
        }
        if (given.isEmpty()) {
            applied.remove(player.getUniqueId());
        }
    }

    public void removeEffects(Player player) {
        Map<PotionEffectType, Integer> given = applied.remove(player.getUniqueId());
        if (given != null) {
            given.forEach((type, amplifier) -> removeOwn(player, type, amplifier));
        }
    }

    /** Removes only the effect given by the blade and keeps the player's own potion below it. */
    private static void removeOwn(Player player, PotionEffectType type, int amplifier) {
        PotionEffect current = player.getPotionEffect(type);
        if (current == null || current.getAmplifier() != amplifier || !current.isAmbient()
                || current.isInfinite() || current.getDuration() > EFFECT_TICKS) {
            return;
        }
        PotionEffect hidden = current.getHiddenPotionEffect();
        player.removePotionEffect(type);
        if (hidden != null) {
            player.addPotionEffect(hidden);
        }
    }

    // --- bans -----------------------------------------------------------

    private void ban(Player killer, Player victim) {
        boolean exempt = victim.hasPermission("aetherforge.ban.exempt")
                || victim.isOp() && plugin.cfg().getBoolean(path("ban.exempt-ops"));
        if (exempt) {
            killer.sendMessage(AetherforgePlugin.message("<gray>" + victim.getName() + " cannot be banned."));
            return;
        }
        DataStore.Ban ban = new DataStore.Ban(victim.getUniqueId(), victim.getName(),
                killer.getUniqueId(), killer.getName());
        plugin.data().addBan(ban);
        plugin.getServer().broadcast(AetherforgePlugin.message("<yellow>" + victim.getName()
                + " <red>was banned by <yellow>" + killer.getName() + " <red>with the Level Up Blade!"));
        // Kicking during the death event would interfere with the item drops.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (victim.isOnline() && plugin.data().ban(victim.getUniqueId()) != null) {
                victim.kick(banScreen(ban), PlayerKickEvent.Cause.BANNED);
            }
        });
    }

    private static Component banScreen(DataStore.Ban ban) {
        return AetherforgePlugin.text("<red><bold>Banned by the Level Up Blade</bold>\n\n<gray>The ban ends when <yellow>"
                + ban.wielderName() + " <gray>dies or loses their progress.");
    }

    public void releaseBans(UUID wielder) {
        for (DataStore.Ban ban : plugin.data().bans()) {
            if (ban.wielder().equals(wielder)) {
                release(ban);
            }
        }
    }

    public void release(DataStore.Ban ban) {
        plugin.data().removeBan(ban.victim());
        plugin.getServer().broadcast(AetherforgePlugin.message("<yellow>" + ban.victimName() + " <green>is no longer banned."));
    }

    @EventHandler
    public void onLogin(AsyncPlayerPreLoginEvent event) {
        DataStore.Ban ban = plugin.data().ban(event.getUniqueId());
        if (ban != null) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, banScreen(ban));
        }
    }
}
