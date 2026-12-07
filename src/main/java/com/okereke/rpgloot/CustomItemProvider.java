package com.okereke.rpgloot;

import org.bukkit.inventory.ItemStack;

public interface CustomItemProvider {

    String id();

    boolean isAvailable();

    boolean hasItem(String itemId);

    ItemStack createItem(String itemId);
}
