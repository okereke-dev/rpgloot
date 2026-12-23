package com.okereke.rpgloot;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Rarity tags: optional resource-pack badges (one font glyph per rarity) shown instead of the plain
 * rarity word in item lore, drop announcements and raffle messages. Also holds the configurable
 * name colors. With {@code rarity-tags.enabled: false} everything falls back to plain colored text.
 *
 * <p>The glyph is written straight into the component with its font, so it does not depend on any
 * other plugin parsing tags inside items. Servers without a resource pack should leave it disabled.
 */
public final class RarityTags {

    public static final TextColor DEFAULT_ARTIFACT_COLOR = TextColor.color(0xB026FF);

    private static boolean enabled;
    private static Key font;
    private static final Map<Rarity, String> GLYPHS = new EnumMap<>(Rarity.class);
    private static String artifactGlyph;
    private static TextColor artifactColor = DEFAULT_ARTIFACT_COLOR;
    private static final Key DEFAULT_FONT = Key.key("minecraft", "default");
    private static final Map<WeaponType.Category, String> TYPE_GLYPHS = new EnumMap<>(WeaponType.Category.class);
    private static Key typeFont;
    /** Joined look: rarity ending in «/», a negative space, type starting in «/» (empty = side by side). */
    private static final Map<String, String> JOIN_RARITY = new java.util.HashMap<>();
    private static final Map<WeaponType.Category, String> JOIN_TYPE = new EnumMap<>(WeaponType.Category.class);
    private static String joint;

    private RarityTags() {}

    /** Reads {@code rarity-tags} from config. Safe to call again on /rpgloot reload. */
    public static void reload(FileConfiguration config, Logger log) {
        ConfigurationSection sec = config.getConfigurationSection("rarity-tags");
        GLYPHS.clear();
        TYPE_GLYPHS.clear();
        JOIN_RARITY.clear();
        JOIN_TYPE.clear();
        joint = null;
        typeFont = null;
        readTypeTags(config.getConfigurationSection("item-type-tags"), log);
        artifactGlyph = null;
        font = null;
        enabled = false;
        artifactColor = DEFAULT_ARTIFACT_COLOR;
        for (Rarity r : Rarity.values()) r.setColorOverride(null);
        if (sec == null) return;

        ConfigurationSection colors = sec.getConfigurationSection("colors");
        if (colors != null) {
            for (String k : colors.getKeys(false)) {
                TextColor c = parseColor(colors.getString(k), log, "rarity-tags.colors." + k);
                if (c == null) continue;
                if (k.equalsIgnoreCase("artifact")) {
                    artifactColor = c;
                    continue;
                }
                try {
                    Rarity.valueOf(k.toUpperCase(Locale.ROOT)).setColorOverride(c);
                } catch (IllegalArgumentException e) {
                    log.warning("Unknown rarity '" + k + "' in rarity-tags.colors");
                }
            }
        }

        if (!sec.getBoolean("enabled", false)) return;
        String fontRaw = sec.getString("font", "");
        try {
            font = Key.key(fontRaw);
        } catch (Exception e) {
            log.warning("Invalid rarity-tags.font '" + fontRaw + "' — rarity tags disabled.");
            return;
        }
        ConfigurationSection glyphs = sec.getConfigurationSection("glyphs");
        if (glyphs != null) {
            for (String k : glyphs.getKeys(false)) {
                String g = glyphs.getString(k);
                if (g == null || g.isEmpty()) continue;
                if (k.equalsIgnoreCase("artifact")) {
                    artifactGlyph = g;
                    continue;
                }
                try {
                    GLYPHS.put(Rarity.valueOf(k.toUpperCase(Locale.ROOT)), g);
                } catch (IllegalArgumentException e) {
                    log.warning("Unknown rarity '" + k + "' in rarity-tags.glyphs");
                }
            }
        }
        enabled = true;
    }

    /** {@code item-type-tags}: a second badge after the rarity (WEAPON, ARMOR, TOOL). Off by default. */
    private static void readTypeTags(ConfigurationSection sec, Logger log) {
        if (sec == null || !sec.getBoolean("enabled", false)) return;
        String fontRaw = sec.getString("font", "");
        try {
            typeFont = Key.key(fontRaw);
        } catch (Exception e) {
            log.warning("Invalid item-type-tags.font '" + fontRaw + "' — item type tags disabled.");
            return;
        }
        readTypes(sec.getConfigurationSection("glyphs"), TYPE_GLYPHS, log, "glyphs");
        ConfigurationSection joined = sec.getConfigurationSection("joined");
        if (joined != null && !joined.getString("joint", "").isEmpty()) {
            joint = joined.getString("joint");
            readTypes(joined.getConfigurationSection("type"), JOIN_TYPE, log, "joined.type");
            ConfigurationSection r = joined.getConfigurationSection("rarity");
            if (r != null) {
                for (String k : r.getKeys(false)) {
                    String g = r.getString(k);
                    if (g != null && !g.isEmpty()) JOIN_RARITY.put(k.toLowerCase(Locale.ROOT), g);
                }
            }
        }
    }

    private static void readTypes(ConfigurationSection s, Map<WeaponType.Category, String> into, Logger log, String path) {
        if (s == null) return;
        for (String k : s.getKeys(false)) {
            String g = s.getString(k);
            if (g == null || g.isEmpty()) continue;
            try {
                into.put(WeaponType.Category.valueOf(k.toUpperCase(Locale.ROOT)), g);
            } catch (IllegalArgumentException e) {
                log.warning("Unknown item type '" + k + "' in item-type-tags." + path + " (use weapon, armor, tool)");
            }
        }
    }

    /** «/»-joined rarity and type badges, or null when either joined glyph is missing. */
    private static Component joined(String rarityKey, WeaponType.Category category) {
        if (typeFont == null || joint == null || category == null) return null;
        String r = JOIN_RARITY.get(rarityKey);
        String t = JOIN_TYPE.get(category);
        if (r == null || t == null) return null;
        return Component.text(r, NamedTextColor.WHITE).font(typeFont).decoration(TextDecoration.ITALIC, false)
                .append(Component.text(joint).font(DEFAULT_FONT))
                .append(Component.text(t).font(typeFont));
    }

    /** The type badge for a category, or null when type tags are off or no glyph is set. */
    public static Component typeBadge(WeaponType.Category category) {
        String g = category == null || typeFont == null ? null : TYPE_GLYPHS.get(category);
        return g == null ? null : Component.text(g, NamedTextColor.WHITE).font(typeFont).decoration(TextDecoration.ITALIC, false);
    }

    /** The category an RPGLoot item is shown as: the rolled type (axes rolled as tools are TOOL), else by material. */
    public static WeaponType.Category categoryOf(org.bukkit.inventory.ItemStack item) {
        if (item == null) return null;
        if (item.hasItemMeta() && "AXE_TOOL".equals(item.getItemMeta().getPersistentDataContainer()
                .get(Keys.ITEM_CATEGORY, org.bukkit.persistence.PersistentDataType.STRING))) {
            return WeaponType.Category.TOOL;
        }
        WeaponType t = WeaponType.of(item.getType());
        return t == null ? null : t.getCategory();
    }

    /** Rarity line followed by the type badge, when there is one. */
    public static Component withType(Component rarityLine, WeaponType.Category category) {
        Component t = typeBadge(category);
        return t == null ? rarityLine : rarityLine.append(Component.text(" ").font(DEFAULT_FONT)).append(t);
    }

    public static Component loreLine(Rarity rarity, WeaponType.Category category) {
        Component j = enabled ? joined(rarity.name().toLowerCase(Locale.ROOT), category) : null;
        return j != null ? j : withType(loreLine(rarity), category);
    }

    public static Component artifactLoreLine(WeaponType.Category category) {
        Component j = enabled ? joined("artifact", category) : null;
        return j != null ? j : withType(artifactLoreLine(), category);
    }

    private static TextColor parseColor(String raw, Logger log, String path) {
        if (raw == null) return null;
        TextColor c = TextColor.fromHexString(raw.trim());
        if (c == null) c = NamedTextColor.NAMES.value(raw.trim().toLowerCase(Locale.ROOT));
        if (c == null) log.warning("Invalid color '" + raw + "' at " + path + " (use #RRGGBB)");
        return c;
    }

    public static boolean enabled() {
        return enabled;
    }

    public static TextColor artifactColor() {
        return artifactColor;
    }

    /** The badge glyph for a rarity, or null when tags are off or no glyph is configured. */
    public static Component badge(Rarity rarity) {
        String g = enabled ? GLYPHS.get(rarity) : null;
        return g == null ? null : glyph(g);
    }

    public static Component artifactBadge() {
        return enabled && artifactGlyph != null ? glyph(artifactGlyph) : null;
    }

    private static Component glyph(String g) {
        // White so the pack's colors show untinted; never italic.
        return Component.text(g, NamedTextColor.WHITE).font(font).decoration(TextDecoration.ITALIC, false);
    }

    /** First lore line of a rarity item: the badge, or the plain colored word. */
    public static Component loreLine(Rarity rarity) {
        Component b = badge(rarity);
        return b != null ? b : Component.text(rarity.getDisplayName(), rarity.getColor()).decoration(TextDecoration.ITALIC, false);
    }

    /** First lore line of an artifact. */
    public static Component artifactLoreLine() {
        Component b = artifactBadge();
        return b != null ? b : Component.text("Artifact", artifactColor).decoration(TextDecoration.ITALIC, false);
    }

    /** Inline label for chat: badge followed by a space, or the colored word followed by a space. */
    public static Component inline(Rarity rarity) {
        Component b = badge(rarity);
        return b != null ? b.append(Component.text(" ")) : Component.text(rarity.getDisplayName() + " ", rarity.getColor());
    }

    /** True if this lore line is a rarity line written by any version of RPGLoot (word or badge). */
    public static boolean isRarityLine(Component line) {
        if (line == null) return false;
        String plain = PlainTextComponentSerializer.plainText().serialize(line);
        // A type badge after the rarity: «<rarity> <type glyph>».
        int n = plain.length();
        // Or joined: «<rarity> <negative space> <type>», all private-use glyphs.
        if (n >= 3 && pua(plain.charAt(n - 1)) && (plain.charAt(n - 2) == ' ' || pua(plain.charAt(n - 2)))) {
            plain = plain.substring(0, n - 2);
        }
        if (knownLineTexts().contains(plain)) return true;
        // A lone private-use glyph = a badge from an earlier glyph setting.
        return plain.length() == 1 && plain.charAt(0) >= '\uE000' && plain.charAt(0) <= '\uF8FF';
    }

    private static boolean pua(char c) {
        return c >= '\uE000' && c <= '\uF8FF';
    }

    private static Set<String> knownLineTexts() {
        Set<String> s = new HashSet<>();
        for (Rarity r : Rarity.values()) s.add(r.getDisplayName());
        s.add("Artifact");
        s.addAll(GLYPHS.values());
        if (artifactGlyph != null) s.add(artifactGlyph);
        return s;
    }
}
