package com.okereke.rpgloot;

import me.angeschossen.lands.api.LandsIntegration;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

/** Lands lookup, loaded only when Lands is enabled: is this spot outside every claim? */
final class LandsClaims {
    private final LandsIntegration api;

    LandsClaims(Plugin plugin) {
        this.api = LandsIntegration.of(plugin);
    }

    boolean unclaimed(Location location) {
        try {
            return api.getArea(location) == null;
        } catch (RuntimeException e) {
            return false; // unsure: keep custom mobs out
        }
    }
}
