package com.okereke.rpgloot;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.Plugin;

/**
 * When an event of {@code events.<id>} is running. With {@code calendar: <core event id>} the window
 * comes from FriendlyOaksCore's events.yml (every week, in Server Time), and {@code key} names that
 * week (dragons-wake@2026-12-27), so raffles, rewards and the Dragon Egg count once per week. Without
 * it, or when Core isn't there, the fixed {@code start}/{@code end} of the config apply and the key
 * is the config id, as before.
 */
final class EventWindows {

    record Window(String key, Instant start, Instant end) { }

    private EventWindows() {
    }

    /** The running window of {@code events.<id>}, or null. Ignores enabled. */
    static Window current(ConfigurationSection ev, String id, java.util.logging.Logger log) {
        if (ev == null) return null;
        String calendar = ev.getString("calendar", "");
        if (!calendar.isBlank()) {
            Window fromCore = fromCore(calendar);
            if (fromCore != null || coreAnswers()) return fromCore;
        }
        Instant start = parse(ev.getString("start"), id, log);
        Instant end = parse(ev.getString("end"), id, log);
        Instant now = Instant.now();
        if (start == null || end == null || now.isBefore(start) || !now.isBefore(end)) return null;
        return new Window(id, start, end);
    }

    /** True when Core is loaded and has the calendar API, so its "nothing running" is final. */
    static boolean coreAnswers() {
        return method() != null;
    }

    @SuppressWarnings("unchecked")
    private static Window fromCore(String calendarId) {
        Method m = method();
        if (m == null) return null;
        try {
            m.setAccessible(true);
            Object result = m.invoke(Bukkit.getPluginManager().getPlugin("FriendlyOaksCore"), calendarId);
            if (!(result instanceof Map<?, ?> map)) return null;
            return new Window(String.valueOf(map.get("id")), (Instant) map.get("start"), (Instant) map.get("end"));
        } catch (ReflectiveOperationException | ClassCastException e) {
            return null;
        }
    }

    private static Method method() {
        var plugins = Bukkit.getPluginManager();
        Plugin core = plugins == null ? null : plugins.getPlugin("FriendlyOaksCore");
        if (core == null || !core.isEnabled()) return null;
        try {
            return core.getClass().getMethod("eventWindow", String.class);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    static Instant parse(String raw, String eventId, java.util.logging.Logger log) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (DateTimeParseException e) {
            log.warning("Invalid time '" + raw + "' in events." + eventId + " (use e.g. 2026-12-13T16:00:00-05:00)");
            return null;
        }
    }
}
