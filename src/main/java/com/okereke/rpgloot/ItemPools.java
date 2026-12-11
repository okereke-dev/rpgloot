package com.okereke.rpgloot;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Shared item material pools.
 *
 * Tiered weapon/armor pools use a CEILING model: mobs can drop any material
 * from the worst up to the ceiling of their tier — never above it.
 *
 * T1 — Overworld basic   → up to Iron
 * T2 — Overworld structure (Pillagers, Vindicators…) → up to Golden
 * T3 — Nether            → up to Diamond
 * T4 — End / unlimited   → up to Netherite (full pool)
 */
public final class ItemPools {

    // ── Full pools (T4 / unrestricted) ────────────────────────────────────

    public static final List<Material> WEAPONS;
    static {
        List<Material> list = new ArrayList<>(Arrays.asList(
                Material.WOODEN_SWORD, Material.STONE_SWORD, Material.COPPER_SWORD, Material.IRON_SWORD,
                Material.GOLDEN_SWORD, Material.DIAMOND_SWORD, Material.NETHERITE_SWORD,
                Material.WOODEN_AXE,   Material.STONE_AXE, Material.COPPER_AXE,   Material.IRON_AXE,
                Material.GOLDEN_AXE,   Material.DIAMOND_AXE,  Material.NETHERITE_AXE,
                Material.WOODEN_SPEAR, Material.STONE_SPEAR, Material.COPPER_SPEAR,
                Material.IRON_SPEAR, Material.GOLDEN_SPEAR, Material.DIAMOND_SPEAR, Material.NETHERITE_SPEAR,
                Material.TRIDENT, Material.BOW, Material.CROSSBOW));
        Material mace = Material.getMaterial("MACE");
        if (mace != null) list.add(mace);
        WEAPONS = Collections.unmodifiableList(list);
    }

    public static final List<Material> ARMOR = List.of(
            Material.LEATHER_HELMET,    Material.LEATHER_CHESTPLATE,    Material.LEATHER_LEGGINGS,    Material.LEATHER_BOOTS,
            Material.CHAINMAIL_HELMET,  Material.CHAINMAIL_CHESTPLATE,  Material.CHAINMAIL_LEGGINGS,  Material.CHAINMAIL_BOOTS,
            Material.COPPER_HELMET,     Material.COPPER_CHESTPLATE,     Material.COPPER_LEGGINGS,     Material.COPPER_BOOTS,
            Material.IRON_HELMET,       Material.IRON_CHESTPLATE,       Material.IRON_LEGGINGS,       Material.IRON_BOOTS,
            Material.GOLDEN_HELMET,     Material.GOLDEN_CHESTPLATE,     Material.GOLDEN_LEGGINGS,     Material.GOLDEN_BOOTS,
            Material.DIAMOND_HELMET,    Material.DIAMOND_CHESTPLATE,    Material.DIAMOND_LEGGINGS,    Material.DIAMOND_BOOTS,
            Material.NETHERITE_HELMET,  Material.NETHERITE_CHESTPLATE,  Material.NETHERITE_LEGGINGS,  Material.NETHERITE_BOOTS);

    public static final List<Material> TOOLS = List.of(
            Material.COPPER_PICKAXE, Material.IRON_PICKAXE, Material.DIAMOND_PICKAXE, Material.NETHERITE_PICKAXE,
            Material.COPPER_SHOVEL,  Material.IRON_SHOVEL,  Material.DIAMOND_SHOVEL,  Material.NETHERITE_SHOVEL,
            Material.COPPER_HOE,     Material.IRON_HOE,     Material.DIAMOND_HOE,     Material.NETHERITE_HOE,
            Material.FISHING_ROD);

    // ── Tiered tool pools (pick/shovel/hoe/axe + rod; axes drop as AXE_TOOL) ──

    /** T1 ceiling: Iron. */
    public static final List<Material> TOOLS_T1 = List.of(
            Material.WOODEN_PICKAXE, Material.STONE_PICKAXE, Material.COPPER_PICKAXE, Material.IRON_PICKAXE,
            Material.WOODEN_SHOVEL,  Material.STONE_SHOVEL,  Material.COPPER_SHOVEL,  Material.IRON_SHOVEL,
            Material.WOODEN_HOE,     Material.STONE_HOE,     Material.COPPER_HOE,     Material.IRON_HOE,
            Material.WOODEN_AXE,     Material.STONE_AXE,     Material.COPPER_AXE,     Material.IRON_AXE,
            Material.FISHING_ROD);

    /** T2 ceiling: Golden. */
    public static final List<Material> TOOLS_T2 = List.of(
            Material.WOODEN_PICKAXE, Material.STONE_PICKAXE, Material.COPPER_PICKAXE, Material.IRON_PICKAXE, Material.GOLDEN_PICKAXE,
            Material.WOODEN_SHOVEL,  Material.STONE_SHOVEL,  Material.COPPER_SHOVEL,  Material.IRON_SHOVEL,  Material.GOLDEN_SHOVEL,
            Material.WOODEN_HOE,     Material.STONE_HOE,     Material.COPPER_HOE,     Material.IRON_HOE,     Material.GOLDEN_HOE,
            Material.WOODEN_AXE,     Material.STONE_AXE,     Material.COPPER_AXE,     Material.IRON_AXE,     Material.GOLDEN_AXE,
            Material.FISHING_ROD);

    /** T3 ceiling: Diamond. Nether/End mobs. Netherite stays boss-exclusive. */
    public static final List<Material> TOOLS_T3 = List.of(
            Material.WOODEN_PICKAXE, Material.STONE_PICKAXE, Material.COPPER_PICKAXE, Material.IRON_PICKAXE,
            Material.GOLDEN_PICKAXE, Material.DIAMOND_PICKAXE,
            Material.WOODEN_SHOVEL,  Material.STONE_SHOVEL,  Material.COPPER_SHOVEL,  Material.IRON_SHOVEL,
            Material.GOLDEN_SHOVEL,  Material.DIAMOND_SHOVEL,
            Material.WOODEN_HOE,     Material.STONE_HOE,     Material.COPPER_HOE,     Material.IRON_HOE,
            Material.GOLDEN_HOE,     Material.DIAMOND_HOE,
            Material.WOODEN_AXE,     Material.STONE_AXE,     Material.COPPER_AXE,     Material.IRON_AXE,
            Material.GOLDEN_AXE,     Material.DIAMOND_AXE,
            Material.FISHING_ROD);

    // ── Tiered general weapon pools (all weapon types, ceiling per tier) ──

    /** T1 ceiling: Iron. No gold/diamond/netherite. Mace excluded (end-game item). */
    public static final List<Material> WEAPONS_T1 = List.of(
            Material.WOODEN_SWORD, Material.STONE_SWORD, Material.COPPER_SWORD, Material.IRON_SWORD,
            Material.WOODEN_AXE,   Material.STONE_AXE, Material.COPPER_AXE,   Material.IRON_AXE,
            Material.WOODEN_SPEAR, Material.STONE_SPEAR, Material.COPPER_SPEAR, Material.IRON_SPEAR,
            Material.BOW, Material.CROSSBOW, Material.TRIDENT);

    /** T2 ceiling: Golden. Structure-hostile mobs. */
    public static final List<Material> WEAPONS_T2 = List.of(
            Material.WOODEN_SWORD, Material.STONE_SWORD, Material.COPPER_SWORD, Material.IRON_SWORD, Material.GOLDEN_SWORD,
            Material.WOODEN_AXE,   Material.STONE_AXE, Material.COPPER_AXE,   Material.IRON_AXE,   Material.GOLDEN_AXE,
            Material.WOODEN_SPEAR, Material.STONE_SPEAR, Material.COPPER_SPEAR, Material.IRON_SPEAR, Material.GOLDEN_SPEAR,
            Material.BOW, Material.CROSSBOW, Material.TRIDENT);

    /** T3 ceiling: Diamond. Nether mobs. Mace added here (when available). */
    public static final List<Material> WEAPONS_T3;
    static {
        List<Material> list = new ArrayList<>(Arrays.asList(
                Material.WOODEN_SWORD, Material.STONE_SWORD, Material.COPPER_SWORD, Material.IRON_SWORD,
                Material.GOLDEN_SWORD, Material.DIAMOND_SWORD,
                Material.WOODEN_AXE,   Material.STONE_AXE, Material.COPPER_AXE,   Material.IRON_AXE,
                Material.GOLDEN_AXE,   Material.DIAMOND_AXE,
                Material.WOODEN_SPEAR, Material.STONE_SPEAR, Material.COPPER_SPEAR,
                Material.IRON_SPEAR, Material.GOLDEN_SPEAR, Material.DIAMOND_SPEAR,
                Material.BOW, Material.CROSSBOW, Material.TRIDENT));
        Material mace = Material.getMaterial("MACE");
        if (mace != null) list.add(mace);
        WEAPONS_T3 = Collections.unmodifiableList(list);
    }

    // T4 = WEAPONS (full pool above)

    // ── Tiered armor pools ────────────────────────────────────────────────

    /** T1 ceiling: Iron armor. */
    public static final List<Material> ARMOR_T1 = List.of(
            Material.LEATHER_HELMET,   Material.LEATHER_CHESTPLATE,   Material.LEATHER_LEGGINGS,   Material.LEATHER_BOOTS,
            Material.CHAINMAIL_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_BOOTS,
            Material.COPPER_HELMET,     Material.COPPER_CHESTPLATE,     Material.COPPER_LEGGINGS,     Material.COPPER_BOOTS,
            Material.IRON_HELMET,      Material.IRON_CHESTPLATE,      Material.IRON_LEGGINGS,      Material.IRON_BOOTS);

    /** T2 ceiling: Golden armor. */
    public static final List<Material> ARMOR_T2 = List.of(
            Material.LEATHER_HELMET,   Material.LEATHER_CHESTPLATE,   Material.LEATHER_LEGGINGS,   Material.LEATHER_BOOTS,
            Material.CHAINMAIL_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_BOOTS,
            Material.COPPER_HELMET,     Material.COPPER_CHESTPLATE,     Material.COPPER_LEGGINGS,     Material.COPPER_BOOTS,
            Material.IRON_HELMET,      Material.IRON_CHESTPLATE,      Material.IRON_LEGGINGS,      Material.IRON_BOOTS,
            Material.GOLDEN_HELMET,    Material.GOLDEN_CHESTPLATE,    Material.GOLDEN_LEGGINGS,    Material.GOLDEN_BOOTS);

    /** T3 ceiling: Diamond armor. */
    public static final List<Material> ARMOR_T3 = List.of(
            Material.LEATHER_HELMET,   Material.LEATHER_CHESTPLATE,   Material.LEATHER_LEGGINGS,   Material.LEATHER_BOOTS,
            Material.CHAINMAIL_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_BOOTS,
            Material.COPPER_HELMET,     Material.COPPER_CHESTPLATE,     Material.COPPER_LEGGINGS,     Material.COPPER_BOOTS,
            Material.IRON_HELMET,      Material.IRON_CHESTPLATE,      Material.IRON_LEGGINGS,      Material.IRON_BOOTS,
            Material.GOLDEN_HELMET,    Material.GOLDEN_CHESTPLATE,    Material.GOLDEN_LEGGINGS,    Material.GOLDEN_BOOTS,
            Material.DIAMOND_HELMET,   Material.DIAMOND_CHESTPLATE,   Material.DIAMOND_LEGGINGS,   Material.DIAMOND_BOOTS);

    // T4 = ARMOR (full pool above)

    // ── Mob-specific weapon TYPE pools (single-type, no material filtering needed) ──

    public static final List<Material> SWORDS   = List.of(
            Material.WOODEN_SWORD, Material.STONE_SWORD, Material.COPPER_SWORD, Material.IRON_SWORD,
            Material.GOLDEN_SWORD, Material.DIAMOND_SWORD, Material.NETHERITE_SWORD);
    public static final List<Material> SWORDS_T1 = List.of(
            Material.WOODEN_SWORD, Material.STONE_SWORD, Material.COPPER_SWORD, Material.IRON_SWORD);
    public static final List<Material> SWORDS_T2 = List.of(
            Material.WOODEN_SWORD, Material.STONE_SWORD, Material.COPPER_SWORD, Material.IRON_SWORD, Material.GOLDEN_SWORD);
    public static final List<Material> SWORDS_T3 = List.of(
            Material.WOODEN_SWORD, Material.STONE_SWORD, Material.COPPER_SWORD, Material.IRON_SWORD,
            Material.GOLDEN_SWORD, Material.DIAMOND_SWORD);

    public static final List<Material> AXES     = List.of(
            Material.WOODEN_AXE, Material.STONE_AXE, Material.COPPER_AXE, Material.IRON_AXE,
            Material.GOLDEN_AXE, Material.DIAMOND_AXE, Material.NETHERITE_AXE);
    public static final List<Material> AXES_T1  = List.of(
            Material.WOODEN_AXE, Material.STONE_AXE, Material.COPPER_AXE, Material.IRON_AXE);
    public static final List<Material> AXES_T2  = List.of(
            Material.WOODEN_AXE, Material.STONE_AXE, Material.COPPER_AXE, Material.IRON_AXE, Material.GOLDEN_AXE);
    public static final List<Material> AXES_T3  = List.of(
            Material.WOODEN_AXE, Material.STONE_AXE, Material.COPPER_AXE, Material.IRON_AXE,
            Material.GOLDEN_AXE, Material.DIAMOND_AXE);

    public static final List<Material> RANGED    = List.of(Material.BOW);
    public static final List<Material> CROSSBOWS = List.of(Material.CROSSBOW);
    public static final List<Material> TRIDENTS  = List.of(Material.TRIDENT);

    /** Piglins are thematically gold-focused — pool stays fixed regardless of tier. */
    public static final List<Material> PIGLIN    = List.of(
            Material.GOLDEN_SWORD, Material.GOLDEN_AXE, Material.CROSSBOW);

    // ── Pooled constant used by StructureLootListener ─────────────────────
    /** @deprecated Prefer STRUCTURE_WEAPONS_MID / STRUCTURE_WEAPONS_HIGH — kept for callers that still expect the old name. */
    public static final List<Material> WEAPONS_NO_NETHERITE = WEAPONS_T3;

    /**
     * Structure chests with max rarity up through RARE — iron/gold only (no wood/stone dilution).
     */
    public static final List<Material> STRUCTURE_WEAPONS_MID = List.of(
            Material.IRON_SWORD, Material.GOLDEN_SWORD,
            Material.IRON_AXE, Material.GOLDEN_AXE,
            Material.BOW, Material.CROSSBOW, Material.TRIDENT);

    /**
     * Structure chests with max rarity HERO/LEGENDARY — iron through diamond, no wood/stone/netherite.
     */
    public static final List<Material> STRUCTURE_WEAPONS_HIGH = List.of(
            Material.IRON_SWORD, Material.GOLDEN_SWORD, Material.DIAMOND_SWORD,
            Material.IRON_AXE, Material.GOLDEN_AXE, Material.DIAMOND_AXE,
            Material.BOW, Material.CROSSBOW, Material.TRIDENT);

    private ItemPools() {}
}
