package net.mineskylobby.hologram;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.mineskylobby.MineSkyLobby;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;

import java.util.UUID;

final class ActiveHologram {

    private final MineSkyLobby plugin;
    private final NamespacedKey hologramIdKey;
    private final HologramDefinition definition;
    private Display display;
    private Interaction interaction;
    private ScheduledTask animationTask;
    private int tick;

    ActiveHologram(MineSkyLobby plugin, NamespacedKey hologramIdKey, HologramDefinition definition) {
        this.plugin = plugin;
        this.hologramIdKey = hologramIdKey;
        this.definition = definition;
    }

    HologramDefinition definition() {
        return definition;
    }

    UUID displayUuid() {
        return display != null ? display.getUniqueId() : null;
    }

    UUID interactionUuid() {
        return interaction != null ? interaction.getUniqueId() : null;
    }

    Display display() {
        return display;
    }

    Interaction interaction() {
        return interaction;
    }

    int displayEntityId() {
        return display != null ? display.getEntityId() : -1;
    }

    boolean spawn() {
        Location base = definition.location();
        if (base == null || base.getWorld() == null) {
            return false;
        }

        try {
            Location displayLoc = base.clone();
            displayLoc.setYaw(definition.displayYaw());
            displayLoc.setPitch(definition.displayPitch());

            display = switch (definition.type()) {
                case ITEM -> spawnItemDisplay(displayLoc);
                case BLOCK -> spawnBlockDisplay(displayLoc);
            };

            if (display == null || !display.isValid()) {
                destroy();
                return false;
            }

            tagEntity(display);
            display.setPersistent(false);
            display.setInvulnerable(true);

            Location interactionLoc = base.clone().add(
                    definition.interactionOffset().x,
                    definition.interactionOffset().y,
                    definition.interactionOffset().z
            );
            interaction = interactionLoc.getWorld().spawn(interactionLoc, Interaction.class, entity -> {
                entity.setInteractionWidth(definition.interactionWidth());
                entity.setInteractionHeight(definition.interactionHeight());
                entity.setResponsive(true);
            });
            if (interaction == null || !interaction.isValid()) {
                destroy();
                return false;
            }

            tagEntity(interaction);
            interaction.setPersistent(false);
            interaction.setInvulnerable(true);

            applyTransformationInstant(0f);
            applyInterpolationSettings(display);
            startAnimation();
            return true;
        } catch (Exception ex) {
            plugin.getLogger().fine("Excecao ao spawnar holograma '" + definition.id() + "': " + ex.getMessage());
            destroy();
            return false;
        }
    }

    void destroy() {
        stopAnimation();
        removeIfValid(display);
        removeIfValid(interaction);
        display = null;
        interaction = null;
    }

    boolean isHealthy() {
        return display != null && display.isValid()
                && interaction != null && interaction.isValid();
    }

    boolean matchesEntity(Entity entity) {
        if (entity == null) {
            return false;
        }
        String stored = entity.getPersistentDataContainer().get(hologramIdKey, PersistentDataType.STRING);
        return definition.id().equals(stored);
    }

    private ItemDisplay spawnItemDisplay(Location loc) {
        return loc.getWorld().spawn(loc, ItemDisplay.class, entity -> {
            entity.setItemStack(new ItemStack(definition.material()));
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            entity.setBillboard(Display.Billboard.FIXED);
        });
    }

    private BlockDisplay spawnBlockDisplay(Location loc) {
        return loc.getWorld().spawn(loc, BlockDisplay.class, entity -> {
            entity.setBlock(definition.material().createBlockData());
            entity.setBillboard(Display.Billboard.FIXED);
        });
    }

    private void tagEntity(Entity entity) {
        entity.getPersistentDataContainer().set(hologramIdKey, PersistentDataType.STRING, definition.id());
    }

    private void startAnimation() {
        if (display == null) {
            return;
        }

        if (definition.animation() == HologramAnimation.NONE) {
            return;
        }

        tick = 0;
        animationTask = display.getScheduler().runAtFixedRate(plugin, task -> {
            if (!display.isValid()) {
                task.cancel();
                return;
            }
            tick++;
            applyTransformation(tick / 20f);
        }, null, 1L, 1L);
    }

    private void applyInterpolationSettings(Display entity) {
        entity.setInterpolationDelay(definition.interpolationDelay());
        entity.setInterpolationDuration(definition.interpolationDuration());
        entity.setTeleportDuration(definition.teleportDuration());
    }

    private void stopAnimation() {
        if (animationTask != null) {
            animationTask.cancel();
            animationTask = null;
        }
    }

    private void applyTransformationInstant(float seconds) {
        if (display == null || !display.isValid()) {
            return;
        }
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(0);
        display.setTransformation(HologramTransforms.compose(definition, seconds));
    }

    private void applyTransformation(float seconds) {
        if (display == null || !display.isValid()) {
            return;
        }
        // Reaplica interpolacao a cada frame para o cliente fazer lerp suave entre estados
        display.setInterpolationDelay(definition.interpolationDelay());
        display.setInterpolationDuration(Math.max(1, definition.interpolationDuration()));
        display.setTransformation(HologramTransforms.compose(definition, seconds));
    }

    private static void removeIfValid(Entity entity) {
        if (entity != null && entity.isValid()) {
            entity.remove();
        }
    }
}