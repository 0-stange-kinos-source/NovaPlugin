package de.aetherforge;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Keeps stunned players in place. They can still look around. */
public final class Stuns implements Listener {
    private static final List<Attribute> BLOCKED = List.of(Attribute.MOVEMENT_SPEED, Attribute.JUMP_STRENGTH);

    private final AetherforgePlugin plugin;
    private final NamespacedKey key;
    /** Server tick at which each stun ends. Kept on logout, so relogging does not help. */
    private final Map<UUID, Integer> ends = new HashMap<>();

    public Stuns(AetherforgePlugin plugin) {
        this.plugin = plugin;
        this.key = AetherforgePlugin.key("stun");
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public boolean isStunned(Player player) {
        return ends.containsKey(player.getUniqueId());
    }

    public void stun(Player player, int ticks) {
        if (ticks <= 0) {
            return;
        }
        ends.put(player.getUniqueId(), plugin.getServer().getCurrentTick() + ticks);
        player.leaveVehicle();
        player.setGliding(false);
        block(player);
        player.setVelocity(new Vector());
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.6f, 1.6f);
        player.sendActionBar(AetherforgePlugin.text("<red><bold>You are stunned!"));
    }

    public void clear(Player player) {
        ends.remove(player.getUniqueId());
        unblock(player);
    }

    public void clearAll() {
        plugin.getServer().getOnlinePlayers().forEach(this::clear);
    }

    private void tick() {
        int now = plugin.getServer().getCurrentTick();
        ends.entrySet().removeIf(entry -> {
            Player player = plugin.getServer().getPlayer(entry.getKey());
            if (now >= entry.getValue()) {
                if (player != null) {
                    unblock(player);
                }
                return true;
            }
            if (player != null && now % 5 == 0) {
                player.getWorld().spawnParticle(Particle.ELECTRIC_SPARK,
                        player.getLocation().add(0, 1, 0), 8, 0.3, 0.6, 0.3, 0.02);
            }
            return false;
        });
    }

    private void block(Player player) {
        for (Attribute attribute : BLOCKED) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null && instance.getModifier(key) == null) {
                instance.addTransientModifier(new AttributeModifier(key, -1,
                        AttributeModifier.Operation.MULTIPLY_SCALAR_1));
            }
        }
    }

    private void unblock(Player player) {
        for (Attribute attribute : BLOCKED) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null) {
                instance.removeModifier(key);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition() || !isStunned(event.getPlayer())) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        // Falling stays allowed, otherwise the server kicks players frozen in the air for flying.
        if (to.getX() != from.getX() || to.getZ() != from.getZ() || to.getY() > from.getY()) {
            Location fixed = to.clone();
            fixed.setX(from.getX());
            fixed.setZ(from.getZ());
            fixed.setY(Math.min(from.getY(), to.getY()));
            event.setTo(fixed);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        boolean ownItem = event.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                || event.getCause() == PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT;
        if (ownItem && isStunned(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMount(EntityMountEvent event) {
        if (event.getEntity() instanceof Player player && isStunned(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && isStunned(player)
                && plugin.cfg().getBoolean(Weapon.STUN_AXE.path("stun-blocks-attacks"))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (isStunned(event.getPlayer())) {
            block(event.getPlayer());
        }
    }
}
