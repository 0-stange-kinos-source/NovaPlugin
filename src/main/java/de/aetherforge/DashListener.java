package de.aetherforge;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/** Right click dash of the Mace. */
public final class DashListener implements Listener {
    private static final double BLOCKS_PER_TICK = 1.25;

    private final AetherforgePlugin plugin;

    public DashListener(AetherforgePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!event.getAction().isRightClick() || event.getHand() != EquipmentSlot.HAND
                || event.useItemInHand() == Event.Result.DENY
                || !plugin.items().holds(player, Weapon.MACE)
                || !plugin.cfg().getBoolean(Weapon.MACE.path("dash-enabled"))) {
            return;
        }
        // Opening a chest or door should not trigger the dash.
        if (event.getClickedBlock() != null && event.getClickedBlock().getType().isInteractable()
                && !player.isSneaking()) {
            return;
        }
        ItemStack mace = player.getInventory().getItemInMainHand();
        double range = plugin.cfg().getDouble(Weapon.MACE.path("dash-range"));
        if (range <= 0 || player.hasCooldown(mace) || plugin.stuns().isStunned(player)
                || player.isInsideVehicle()) {
            return;
        }
        player.setCooldown(mace, plugin.ticks(Weapon.MACE.path("dash-cooldown")));
        dash(player, range);
    }

    private void dash(Player player, double range) {
        double yaw = Math.toRadians(player.getLocation().getYaw());
        Vector direction = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        int steps = (int) Math.ceil(range / BLOCKS_PER_TICK);
        Vector velocity = direction.clone().multiply(range / steps);

        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1f, 1.2f);
        // The speed is set again every tick, so ground friction does not change the distance.
        new BukkitRunnable() {
            private int step;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || plugin.stuns().isStunned(player)) {
                    cancel();
                    return;
                }
                if (step++ == steps) {
                    player.setVelocity(new Vector());
                    cancel();
                    return;
                }
                player.setVelocity(velocity);
                player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation().add(0, 0.3, 0), 4, 0.2, 0.1, 0.2, 0.01);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
