package net.mineskylobby.hologram;

import net.mineskylobby.MineSkyLobby;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.joml.Vector3f;

import java.util.List;
import java.util.Locale;

public record HologramDefinition(
        String id,
        DisplayType type,
        Material material,
        Location location,
        float displayYaw,
        float displayPitch,
        Vector3f displayScale,
        Vector3f displayOffset,
        float interactionWidth,
        float interactionHeight,
        Vector3f interactionOffset,
        HologramAnimation animation,
        float animationSpeed,
        int interpolationDelay,
        int interpolationDuration,
        int teleportDuration,
        List<String> leftClickCommands,
        List<String> rightClickCommands
) {

    public enum DisplayType {
        ITEM,
        BLOCK;

        public static DisplayType fromString(String name) {
            if (name == null || name.isBlank()) {
                return ITEM;
            }
            return "block".equalsIgnoreCase(name.trim()) ? BLOCK : ITEM;
        }
    }

    /** Offset extra apos compensacao de pivot (altura, ajuste fino). Nao use para centralizar. */
    public static Vector3f defaultDisplayOffset(DisplayType type) {
        return switch (type) {
            case BLOCK -> new Vector3f(0f, 0.25f, 0f);
            case ITEM -> new Vector3f(0f, 0.15f, 0f);
        };
    }

    public static HologramDefinition fromConfig(String id, ConfigurationSection section) {
        DisplayType type = DisplayType.fromString(section.getString("type", "item"));
        Material material = parseMaterial(section.getString("material", "STONE"));

        Location location = MineSkyLobby.deserializeLocation(section.getString("location"));
        float displayYaw = location != null ? location.getYaw() : 0f;
        float displayPitch = location != null ? location.getPitch() : 0f;

        ConfigurationSection rotationSec = section.getConfigurationSection("display-rotation");
        if (rotationSec != null) {
            displayYaw = (float) rotationSec.getDouble("yaw", displayYaw);
            displayPitch = (float) rotationSec.getDouble("pitch", displayPitch);
        } else {
            String rotationRaw = section.getString("display-rotation");
            if (rotationRaw != null && !rotationRaw.isBlank()) {
                String[] parts = rotationRaw.split(",");
                if (parts.length >= 1) {
                    displayYaw = parseFloat(parts[0], displayYaw);
                }
                if (parts.length >= 2) {
                    displayPitch = parseFloat(parts[1], displayPitch);
                }
            }
        }

        if (location != null) {
            location.setYaw(displayYaw);
            location.setPitch(displayPitch);
        }

        Vector3f displayScale = parseVector3(section.getString("display-scale", "1,1,1"), 1f, 1f, 1f);
        Vector3f defaultOffset = defaultDisplayOffset(type);
        Vector3f displayOffset = section.contains("display-offset")
                ? parseVector3(section.getString("display-offset"), defaultOffset.x, defaultOffset.y, defaultOffset.z)
                : defaultOffset;

        ConfigurationSection interactionSec = section.getConfigurationSection("interaction");
        float interactionWidth = 1f;
        float interactionHeight = 1f;
        Vector3f interactionOffset = new Vector3f();
        if (interactionSec != null) {
            String scaleStr = interactionSec.getString("scale", "1,1");
            String[] scaleParts = scaleStr.split(",");
            if (scaleParts.length >= 2) {
                interactionWidth = parseFloat(scaleParts[0], 1f);
                interactionHeight = parseFloat(scaleParts[1], 1f);
            } else if (scaleParts.length == 1) {
                interactionWidth = interactionHeight = parseFloat(scaleParts[0], 1f);
            }
            interactionOffset = parseVector3(interactionSec.getString("offset", "0,0,0"), 0f, 0f, 0f);
        }

        HologramAnimation animation = HologramAnimation.fromString(section.getString("animation", "none"));
        float animationSpeed = (float) section.getDouble("animation-speed", 1.0);

        ConfigurationSection interpolationSec = section.getConfigurationSection("interpolation");
        int interpolationDelay = 0;
        int interpolationDuration = 3;
        if (interpolationSec != null) {
            interpolationDelay = Math.max(0, interpolationSec.getInt("delay", 0));
            interpolationDuration = Math.max(1, interpolationSec.getInt("duration", 3));
        }
        int teleportDuration = Math.max(0, section.getInt("teleport-duration", 2));

        List<String> leftCommands = section.getStringList("commands.left");
        List<String> rightCommands = section.getStringList("commands.right");

        return new HologramDefinition(
                id,
                type,
                material,
                location,
                displayYaw,
                displayPitch,
                displayScale,
                displayOffset,
                interactionWidth,
                interactionHeight,
                interactionOffset,
                animation,
                animationSpeed,
                interpolationDelay,
                interpolationDuration,
                teleportDuration,
                List.copyOf(leftCommands),
                List.copyOf(rightCommands)
        );
    }

    public void writeToConfig(FileConfiguration config) {
        String path = "holograms." + id;
        config.set(path + ".type", type == DisplayType.BLOCK ? "block" : "item");
        config.set(path + ".material", material.name());
        config.set(path + ".location", MineSkyLobby.serializeLocation(location));
        config.set(path + ".display-rotation.yaw", displayYaw);
        config.set(path + ".display-rotation.pitch", displayPitch);
        config.set(path + ".display-scale", formatVector3(displayScale));
        config.set(path + ".display-offset", formatVector3(displayOffset));
        config.set(path + ".interpolation.delay", interpolationDelay);
        config.set(path + ".interpolation.duration", interpolationDuration);
        config.set(path + ".teleport-duration", teleportDuration);
        config.set(path + ".interaction.scale", interactionWidth + "," + interactionHeight);
        config.set(path + ".interaction.offset", formatVector3(interactionOffset));
        config.set(path + ".animation", animation.name().toLowerCase(Locale.ROOT));
        config.set(path + ".animation-speed", animationSpeed);
        config.set(path + ".commands.left", leftClickCommands);
        config.set(path + ".commands.right", rightClickCommands);
    }

    private static Material parseMaterial(String name) {
        if (name == null || name.isBlank()) {
            return Material.STONE;
        }
        Material mat = Material.matchMaterial(name.trim());
        return mat != null ? mat : Material.STONE;
    }

    private static Vector3f parseVector3(String raw, float dx, float dy, float dz) {
        if (raw == null || raw.isBlank()) {
            return new Vector3f(dx, dy, dz);
        }
        String[] parts = raw.split(",");
        if (parts.length == 1) {
            float v = parseFloat(parts[0], dx);
            return new Vector3f(v, v, v);
        }
        float x = parts.length > 0 ? parseFloat(parts[0], dx) : dx;
        float y = parts.length > 1 ? parseFloat(parts[1], dy) : dy;
        float z = parts.length > 2 ? parseFloat(parts[2], dz) : dz;
        return new Vector3f(x, y, z);
    }

    private static float parseFloat(String raw, float fallback) {
        try {
            return Float.parseFloat(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static String formatVector3(Vector3f vec) {
        return String.format(Locale.US, "%.3f,%.3f,%.3f", vec.x, vec.y, vec.z);
    }

    public HologramDefinition withLocation(Location loc) {
        Location cloned = loc.clone();
        cloned.setYaw(displayYaw);
        cloned.setPitch(displayPitch);
        return copy(cloned, displayYaw, displayPitch, displayScale, displayOffset, interactionWidth, interactionHeight,
                interactionOffset, animation, animationSpeed, interpolationDelay, interpolationDuration,
                teleportDuration, leftClickCommands, rightClickCommands);
    }

    public HologramDefinition withType(DisplayType newType) {
        return new HologramDefinition(
                id, newType, material, location.clone(), displayYaw, displayPitch, displayScale, displayOffset,
                interactionWidth, interactionHeight, interactionOffset, animation, animationSpeed,
                interpolationDelay, interpolationDuration, teleportDuration, leftClickCommands, rightClickCommands
        );
    }

    public HologramDefinition withMaterial(Material mat) {
        return new HologramDefinition(
                id, type, mat, location.clone(), displayYaw, displayPitch, displayScale, displayOffset,
                interactionWidth, interactionHeight, interactionOffset, animation, animationSpeed,
                interpolationDelay, interpolationDuration, teleportDuration, leftClickCommands, rightClickCommands
        );
    }

    public HologramDefinition withDisplayScale(Vector3f scale) {
        return copy(location, displayYaw, displayPitch, scale, displayOffset, interactionWidth, interactionHeight,
                interactionOffset, animation, animationSpeed, interpolationDelay, interpolationDuration,
                teleportDuration, leftClickCommands, rightClickCommands);
    }

    public HologramDefinition withDisplayOffset(Vector3f offset) {
        return copy(location, displayYaw, displayPitch, displayScale, offset, interactionWidth, interactionHeight,
                interactionOffset, animation, animationSpeed, interpolationDelay, interpolationDuration,
                teleportDuration, leftClickCommands, rightClickCommands);
    }

    public HologramDefinition withInteractionScale(float width, float height) {
        return copy(location, displayYaw, displayPitch, displayScale, displayOffset, width, height,
                interactionOffset, animation, animationSpeed, interpolationDelay, interpolationDuration,
                teleportDuration, leftClickCommands, rightClickCommands);
    }

    public HologramDefinition withInteractionOffset(Vector3f offset) {
        return copy(location, displayYaw, displayPitch, displayScale, displayOffset, interactionWidth, interactionHeight, offset,
                animation, animationSpeed, interpolationDelay, interpolationDuration,
                teleportDuration, leftClickCommands, rightClickCommands);
    }

    public HologramDefinition withAnimation(HologramAnimation anim, float speed) {
        return copy(location, displayYaw, displayPitch, displayScale, displayOffset, interactionWidth, interactionHeight,
                interactionOffset, anim, speed, interpolationDelay, interpolationDuration,
                teleportDuration, leftClickCommands, rightClickCommands);
    }

    public HologramDefinition withRotation(float yaw, float pitch) {
        Location loc = location.clone();
        loc.setYaw(yaw);
        loc.setPitch(pitch);
        return copy(loc, yaw, pitch, displayScale, displayOffset, interactionWidth, interactionHeight,
                interactionOffset, animation, animationSpeed, interpolationDelay, interpolationDuration,
                teleportDuration, leftClickCommands, rightClickCommands);
    }

    public HologramDefinition withYaw(float yaw) {
        return withRotation(yaw, displayPitch);
    }

    public HologramDefinition withPitch(float pitch) {
        return withRotation(displayYaw, pitch);
    }

    public HologramDefinition withInterpolation(int delay, int duration) {
        return copy(location, displayYaw, displayPitch, displayScale, displayOffset, interactionWidth, interactionHeight,
                interactionOffset, animation, animationSpeed, delay, duration, teleportDuration,
                leftClickCommands, rightClickCommands);
    }

    public HologramDefinition withTeleportDuration(int duration) {
        return copy(location, displayYaw, displayPitch, displayScale, displayOffset, interactionWidth, interactionHeight,
                interactionOffset, animation, animationSpeed, interpolationDelay, interpolationDuration, duration,
                leftClickCommands, rightClickCommands);
    }

    public HologramDefinition withLeftCommands(List<String> commands) {
        return copy(location, displayYaw, displayPitch, displayScale, displayOffset, interactionWidth, interactionHeight,
                interactionOffset, animation, animationSpeed, interpolationDelay, interpolationDuration,
                teleportDuration, List.copyOf(commands), rightClickCommands);
    }

    public HologramDefinition withRightCommands(List<String> commands) {
        return copy(location, displayYaw, displayPitch, displayScale, displayOffset, interactionWidth, interactionHeight,
                interactionOffset, animation, animationSpeed, interpolationDelay, interpolationDuration,
                teleportDuration, leftClickCommands, List.copyOf(commands));
    }

    private HologramDefinition copy(
            Location loc,
            float yaw,
            float pitch,
            Vector3f scale,
            Vector3f dispOffset,
            float interW,
            float interH,
            Vector3f interOffset,
            HologramAnimation anim,
            float animSpeed,
            int interpDelay,
            int interpDuration,
            int tpDuration,
            List<String> left,
            List<String> right
    ) {
        return new HologramDefinition(
                id, type, material, loc.clone(), yaw, pitch, scale, new Vector3f(dispOffset),
                interW, interH, new Vector3f(interOffset), anim, animSpeed,
                interpDelay, interpDuration, tpDuration, left, right
        );
    }
}