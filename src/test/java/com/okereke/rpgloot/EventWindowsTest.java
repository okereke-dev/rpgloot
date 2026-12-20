package com.okereke.rpgloot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

class EventWindowsTest {

    /** Stands in for FriendlyOaksCorePlugin, which RPGLoot only knows by reflection. */
    public abstract static class FakeCore implements Plugin {
        public abstract Map<String, Object> eventWindow(String id);
    }

    static final Logger LOG = Logger.getLogger("EventWindowsTest");

    static YamlConfiguration config() {
        var c = new YamlConfiguration();
        c.set("events.dragons-wake.calendar", "dragons-wake");
        c.set("events.dragons-wake.start", OffsetDateTime.now().minusHours(1).toString());
        c.set("events.dragons-wake.end", OffsetDateTime.now().plusHours(1).toString());
        return c;
    }

    @Test
    void coreCalendarGivesOneKeyPerWeek() {
        var core = mock(FakeCore.class);
        when(core.isEnabled()).thenReturn(true);
        Instant start = Instant.now().minusSeconds(60);
        when(core.eventWindow("dragons-wake")).thenReturn(Map.of("id", "dragons-wake@2026-12-27",
                "start", start, "end", start.plusSeconds(3 * 3600)));
        var plugins = mock(PluginManager.class);
        when(plugins.getPlugin("FriendlyOaksCore")).thenReturn(core);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            var w = EventWindows.current(config().getConfigurationSection("events.dragons-wake"), "dragons-wake", LOG);
            assertEquals("dragons-wake@2026-12-27", w.key());
            assertEquals(start, w.start());
            // Core says nothing runs: its answer wins over the old fixed dates.
            when(core.eventWindow("dragons-wake")).thenReturn(null);
            assertNull(EventWindows.current(config().getConfigurationSection("events.dragons-wake"), "dragons-wake", LOG));
        }
    }

    @Test
    void withoutCoreTheFixedDatesApply() {
        var plugins = mock(PluginManager.class);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            var w = EventWindows.current(config().getConfigurationSection("events.dragons-wake"), "dragons-wake", LOG);
            assertEquals("dragons-wake", w.key());
            var closed = config();
            closed.set("events.dragons-wake.end", OffsetDateTime.now().minusMinutes(1).toString());
            assertNull(EventWindows.current(closed.getConfigurationSection("events.dragons-wake"), "dragons-wake", LOG));
        }
    }
}
