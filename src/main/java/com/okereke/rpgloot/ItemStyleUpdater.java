package com.okereke.rpgloot;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Brings RPGLoot items made by older versions (or under other rarity-tags settings) up to the
 * current look: rarity line (badge or word) and name / set-line colors. Never touches stats,
 * bonus stats, sets or anything stored in the item's data — only how it is displayed.
 * Runs when a player joins, opens an inventory (chests included) and picks an item up.
 */
public final class ItemStyleUpdater implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final RPGLootPlugin plugin;

    public ItemStyleUpdater(RPGLootPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean active() {
        return plugin.getConfig().getBoolean("rarity-tags.update-existing-items", true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!active()) return;
        Player p = event.getPlayer();
        updateInventory(p.getInventory());
        updateInventory(p.getEnderChest());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (!active()) return;
        updateInventory(event.getInventory());
        updateInventory(event.getPlayer().getInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!active()) return;
        Item entity = event.getItem();
        ItemStack stack = entity.getItemStack();
        if (restyle(stack)) entity.setItemStack(stack);
    }

    private static void updateInventory(Inventory inv) {
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (it != null && restyle(it)) inv.setItem(i, it);
        }
    }

    /** Restyles one item in place. Returns true if anything changed. */
    static boolean restyle(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        var pdc = meta.getPersistentDataContainer();
        String rarityRaw = pdc.get(Keys.RARITY, PersistentDataType.STRING);
        if (rarityRaw == null) return false;
        Rarity rarity;
        try {
            rarity = Rarity.valueOf(rarityRaw);
        } catch (IllegalArgumentException e) {
            return false;
        }
        boolean artifact = pdc.has(Keys.ARTIFACT_ID, PersistentDataType.STRING);
        TextColor wanted = artifact ? RarityTags.artifactColor() : rarity.getColor();
        Set<Integer> known = knownColors();
        boolean changed = false;

        List<Component> lore = meta.lore();
        if (lore != null && !lore.isEmpty()) {
            List<Component> updated = new ArrayList<>(lore);
            WeaponType.Category category = RarityTags.categoryOf(item);
            Component expected = artifact ? RarityTags.artifactLoreLine(category) : RarityTags.loreLine(rarity, category);
            if (RarityTags.isRarityLine(updated.get(0)) && !sameLook(updated.get(0), expected)) {
                updated.set(0, expected);
                changed = true;
            }
            for (int i = 1; i < updated.size(); i++) {
                Component line = updated.get(i);
                TextColor c = line.color();
                if (c == null || c.value() == wanted.value() || !known.contains(c.value())) continue;
                String text = PLAIN.serialize(line);
                // "◈ Name Set" header and the bold active-piece line use the rarity color.
                if (text.startsWith("◈ ") || line.decoration(TextDecoration.BOLD) == TextDecoration.State.TRUE) {
                    updated.set(i, line.color(wanted));
                    changed = true;
                }
            }
            if (changed) meta.lore(updated);
        }

        Component name = meta.displayName();
        if (name != null && name.color() != null && name.color().value() != wanted.value() && known.contains(name.color().value())) {
            meta.displayName(name.color(wanted));
            changed = true;
        }

        if (changed) item.setItemMeta(meta);
        return changed;
    }

    /** Same text, font and color — ignores structural differences after the item is saved and loaded. */
    private static boolean sameLook(Component a, Component b) {
        if (!PLAIN.serialize(a).equals(PLAIN.serialize(b))) return false;
        if (!java.util.Objects.equals(a.font(), b.font())) return false;
        TextColor ca = a.color(), cb = b.color();
        return ca == null ? cb == null : cb != null && ca.value() == cb.value();
    }

    private static Set<Integer> knownColors() {
        Set<Integer> s = new HashSet<>();
        for (Rarity r : Rarity.values()) {
            s.add(r.getDefaultColor().value());
            s.add(r.getColor().value());
        }
        s.add(RarityTags.DEFAULT_ARTIFACT_COLOR.value());
        s.add(RarityTags.artifactColor().value());
        return s;
    }
}
