package com.okereke.rpgloot;

import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.item.BukkitItemDefinition;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

final class CraftEngineItemProvider implements CustomItemProvider {

    @Override
    public String id() {
        return "craftengine";
    }

    @Override
    public boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("CraftEngine");
    }

    @Override
    public boolean hasItem(String itemId) {
        try {
            return isAvailable() && CraftEngineItems.byId(itemId) != null;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    @Override
    public ItemStack createItem(String itemId) {
        if (!isAvailable()) return null;
        try {
            BukkitItemDefinition definition = CraftEngineItems.byId(itemId);
            return definition == null ? null : definition.buildBukkitItem();
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }
}
