package com.dex.genvoucher;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Right click = open, shift + right click = see the rewards. A voucher is never placed as a block. */
public final class VoucherListener implements Listener {

    private final GenVoucherPlugin plugin;

    public VoucherListener(GenVoucherPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        EquipmentSlot hand = event.getHand();
        if (hand == null) return;
        ItemStack it = event.getItem();
        String id = plugin.idOf(it);
        if (id == null) return;
        event.setCancelled(true);
        Player p = event.getPlayer();
        // the off hand only when the main hand is not a voucher (no double opening)
        if (hand == EquipmentSlot.OFF_HAND && plugin.idOf(p.getInventory().getItemInMainHand()) != null) return;
        Voucher v = plugin.voucher(id);
        if (v == null) {
            plugin.messages().send(p, "unknown");
            return;
        }
        if (p.isSneaking()) {
            new PreviewMenu(plugin, p, v, 0).open();
            return;
        }
        plugin.open(p, v, hand);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (plugin.idOf(event.getItemInHand()) != null) event.setCancelled(true);
    }
}
