package ru.rulhot.rVisualBoards.listener;

import lombok.RequiredArgsConstructor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.NotNull;
import ru.rulhot.rVisualBoards.manager.HologramManager;
import ru.rulhot.rVisualBoards.model.BoardLayout.Clicks.MouseKey;

@RequiredArgsConstructor
public final class HologramSwingListener implements Listener {

    private final @NotNull HologramManager holograms;

    @EventHandler(ignoreCancelled = true)
    public void onSwing(@NotNull PlayerAnimationEvent event) {
        if (event.getAnimationType() == PlayerAnimationType.ARM_SWING) {
            holograms.swing(event.getPlayer());
        }
    }

    @EventHandler
    public void onRightClickAir(@NotNull PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_AIR && event.getHand() == EquipmentSlot.HAND
                && holograms.pressArrow(event.getPlayer(), MouseKey.RIGHT)) {
            holograms.markInteract(event.getPlayer().getUniqueId());
            event.setCancelled(true);
        }
    }
}
