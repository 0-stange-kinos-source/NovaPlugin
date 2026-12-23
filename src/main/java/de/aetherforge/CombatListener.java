package de.aetherforge;

import io.papermc.paper.event.player.PlayerShieldDisableEvent;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Player kills, heads and the Stun Axe. */
public final class CombatListener implements Listener {
    private record CritStreak(UUID victim, int count, int lastTick) {
    }

    private final AetherforgePlugin plugin;
    private final Map<UUID, CritStreak> streaks = new HashMap<>();

    public CombatListener(AetherforgePlugin plugin) {
        this.plugin = plugin;
    }

    // --- deaths ---------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        handleLegendaryDrops(event);
        plugin.stuns().clear(victim);
        plugin.levelBlade().onDeath(victim);

        Player killer = playerKiller(event);
        if (killer == null) {
            return;
        }
        if (plugin.cfg().getBoolean("heads.drop-on-player-kill")
                && ThreadLocalRandom.current().nextDouble(100) < plugin.cfg().getDouble("heads.drop-chance")) {
            event.getDrops().add(Items.head(victim));
        }
        if (killer.isDead()) {
            return;
        }
        if (plugin.items().holds(killer, Weapon.HEART_BLADE)) {
            int level = plugin.cfg().getInt(Weapon.HEART_BLADE.path("regen-level"));
            int ticks = plugin.ticks(Weapon.HEART_BLADE.path("regen-seconds"));
            if (level > 0 && ticks > 0) {
                killer.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, ticks, level - 1));
            }
        } else if (plugin.items().holds(killer, Weapon.LEVEL_UP_BLADE)) {
            plugin.levelBlade().onKill(killer, victim);
        }
    }

    /** The player responsible for the death, or null if a mob made the kill. */
    private static Player playerKiller(PlayerDeathEvent event) {
        // getKiller() also names a player who hit the victim shortly before a mob finished them.
        if (event.getDamageSource().getCausingEntity() instanceof LivingEntity causing
                && !(causing instanceof Player)) {
            return null;
        }
        Player killer = event.getEntity().getKiller();
        return event.getEntity().equals(killer) ? null : killer;
    }

    private void handleLegendaryDrops(PlayerDeathEvent event) {
        boolean drop = plugin.cfg().getBoolean("general.drop-on-death");
        if (drop && event.getKeepInventory()) {
            PlayerInventory inventory = event.getEntity().getInventory();
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                ItemStack item = inventory.getItem(slot);
                if (plugin.items().weapon(item) != null) {
                    event.getDrops().add(item.clone());
                    inventory.setItem(slot, null);
                }
            }
        } else if (!drop && !event.getKeepInventory()) {
            event.getDrops().removeIf(item -> {
                if (plugin.items().weapon(item) == null) {
                    return false;
                }
                event.getItemsToKeep().add(item);
                return true;
            });
        }
    }

    // --- stun axe -------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker) || !(event.getEntity() instanceof Player victim)
                || !event.isCritical() || event.getFinalDamage() <= 0
                || !plugin.items().holds(attacker, Weapon.STUN_AXE)) {
            return;
        }
        int now = plugin.getServer().getCurrentTick();
        CritStreak streak = streaks.get(attacker.getUniqueId());
        boolean continues = streak != null && streak.victim().equals(victim.getUniqueId())
                && now - streak.lastTick() <= plugin.ticks(Weapon.STUN_AXE.path("crit-reset-seconds"));
        int count = continues ? streak.count() + 1 : 1;
        int needed = plugin.cfg().getInt(Weapon.STUN_AXE.path("crits-needed"));

        if (count >= needed) {
            streaks.remove(attacker.getUniqueId());
            plugin.stuns().stun(victim, plugin.ticks(Weapon.STUN_AXE.path("stun-seconds")));
            attacker.sendActionBar(AetherforgePlugin.text("<yellow>" + victim.getName() + " is stunned!"));
        } else {
            streaks.put(attacker.getUniqueId(), new CritStreak(victim.getUniqueId(), count, now));
            attacker.sendActionBar(AetherforgePlugin.text("<yellow>Crits: " + count + "/" + needed));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onShieldDisable(PlayerShieldDisableEvent event) {
        if (event.getDamager() instanceof Player attacker && plugin.items().holds(attacker, Weapon.STUN_AXE)) {
            double multiplier = plugin.cfg().getDouble(Weapon.STUN_AXE.path("shield-disable-multiplier"));
            event.setCooldown((int) Math.round(event.getCooldown() * multiplier));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        streaks.remove(event.getPlayer().getUniqueId());
    }
}
