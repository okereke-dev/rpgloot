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

    private RarityTags() {}

    /** Reads {@code rarity-tags} from config. Safe to call again on /rpgloot reload. */
    public static void reload(FileConfiguration config, Logger log) {
        ConfigurationSection sec = config.getConfigurationSection("rarity-tags");
        GLYPHS.clear();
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
        if (knownLineTexts().contains(plain)) return true;
        // A lone private-use glyph = a badge from an earlier glyph setting.
        return plain.length() == 1 && plain.charAt(0) >= '\uE000' && plain.charAt(0) <= '\uF8FF';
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
