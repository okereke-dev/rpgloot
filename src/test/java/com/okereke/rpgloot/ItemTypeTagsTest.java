package com.okereke.rpgloot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class ItemTypeTagsTest {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private static void load(boolean types) {
        var y = new YamlConfiguration();
        y.set("rarity-tags.enabled", true);
        y.set("rarity-tags.font", "friendlyoaks:loot_rarity");
        y.set("rarity-tags.glyphs.legendary", "\uf3bc");
        y.set("rarity-tags.glyphs.artifact", "\uf3bd");
        y.set("item-type-tags.enabled", types);
        y.set("item-type-tags.font", "friendlyoaks:loot_rarity");
        y.set("item-type-tags.glyphs.weapon", "\uf3d0");
        y.set("item-type-tags.glyphs.armor", "\uf3d1");
        y.set("item-type-tags.glyphs.tool", "\uf3d2");
        RarityTags.reload(y, Logger.getLogger("test"));
    }

    @Test
    void typeBadgeFollowsTheRarity() {
        load(true);
        assertEquals("\uf3bc \uf3d0", PLAIN.serialize(RarityTags.loreLine(Rarity.LEGENDARY, WeaponType.Category.WEAPON)));
        assertEquals("\uf3bd \uf3d1", PLAIN.serialize(RarityTags.artifactLoreLine(WeaponType.Category.ARMOR)));
        assertEquals("\uf3bc", PLAIN.serialize(RarityTags.loreLine(Rarity.LEGENDARY, null)));
    }

    @Test
    void joinedLookGluesRarityAndType() {
        load(true);
        var y = new YamlConfiguration();
        y.set("rarity-tags.enabled", true);
        y.set("rarity-tags.font", "friendlyoaks:loot_rarity");
        y.set("rarity-tags.glyphs.legendary", "\uf3bc");
        y.set("item-type-tags.enabled", true);
        y.set("item-type-tags.font", "friendlyoaks:loot_rarity");
        y.set("item-type-tags.glyphs.armor", "\uf3d1");
        y.set("item-type-tags.joined.joint", "\uf802");
        y.set("item-type-tags.joined.rarity.legendary", "\uf3db");
        y.set("item-type-tags.joined.type.armor", "\uf3de");
        RarityTags.reload(y, Logger.getLogger("test"));
        Component line = RarityTags.loreLine(Rarity.LEGENDARY, WeaponType.Category.ARMOR);
        assertEquals("\uf3db\uf802\uf3de", PLAIN.serialize(line));
        assertTrue(RarityTags.isRarityLine(line));
        // No joined glyph for this rarity: side by side as before.
        assertEquals("Rare", PLAIN.serialize(RarityTags.loreLine(Rarity.RARE, null)));
    }

    @Test
    void offByDefaultLeavesTheRarityAlone() {
        load(false);
        assertNull(RarityTags.typeBadge(WeaponType.Category.TOOL));
        assertEquals("\uf3bc", PLAIN.serialize(RarityTags.loreLine(Rarity.LEGENDARY, WeaponType.Category.TOOL)));
    }

    @Test
    void rarityLineIsStillRecognisedWithAType() {
        load(true);
        Component withType = RarityTags.loreLine(Rarity.LEGENDARY, WeaponType.Category.TOOL);
        assertTrue(RarityTags.isRarityLine(withType));
        assertTrue(RarityTags.isRarityLine(Component.text("Legendary \uf3d2")));
        assertTrue(RarityTags.isRarityLine(Component.text("\uf3bc")));
        assertTrue(!RarityTags.isRarityLine(Component.text("Attack Damage +2")));
    }
}
