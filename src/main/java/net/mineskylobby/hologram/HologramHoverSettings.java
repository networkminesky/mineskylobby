package net.mineskylobby.hologram;

import org.bukkit.configuration.file.FileConfiguration;

public record HologramHoverSettings(
        boolean enabled,
        boolean glow,
        float scaleMultiplier,
        long scanPeriod,
        double extraReach,
        double reachOverride
) {

    private static final float DEFAULT_SCALE = 1.08f;
    private static final long DEFAULT_SCAN_PERIOD = 2L;

    public static HologramHoverSettings defaults() {
        return new HologramHoverSettings(true, true, DEFAULT_SCALE, DEFAULT_SCAN_PERIOD, 0.0, 0.0);
    }

    public static HologramHoverSettings fromConfig(FileConfiguration config) {
        if (config == null || !config.isConfigurationSection("hover")) {
            return defaults();
        }

        double scale = config.getDouble("hover.scale-multiplier", DEFAULT_SCALE);
        long scanPeriod = Math.max(1L, config.getLong("hover.scan-period", DEFAULT_SCAN_PERIOD));
        double extraReach = Math.max(0.0, config.getDouble("hover.extra-reach", 0.0));
        double reachOverride = config.getDouble("hover.reach", 0.0);

        return new HologramHoverSettings(
                config.getBoolean("hover.enabled", true),
                config.getBoolean("hover.glow", true),
                (float) Math.max(1.0, scale),
                scanPeriod,
                extraReach,
                reachOverride > 0 ? reachOverride : 0.0
        );
    }
}