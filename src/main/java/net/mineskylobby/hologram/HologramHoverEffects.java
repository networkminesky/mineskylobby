package net.mineskylobby.hologram;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3f;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.mineskylobby.MineSkyLobby;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Efeito de brilho + leve aumento de escala ao mirar na hitbox de clique do holograma.
 * Por jogador, via PacketEvents (packets de metadata enviados/alterados somente ao viewer).
 */
final class HologramHoverEffects implements Listener {

    private static final byte GLOWING_FLAG = 0x40;
    private static final int META_FLAGS = 0;
    private static final int META_SCALE = 12;
    private static final double DEFAULT_ENTITY_REACH = 3.0;

    private final MineSkyLobby plugin;
    private final HologramSelector selector;
    private final PacketListenerAbstract packetListener;
    private final Map<UUID, Integer> hoveredDisplayByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, ScheduledTask> scanTasks = new ConcurrentHashMap<>();

    HologramHoverEffects(MineSkyLobby plugin, HologramSelector selector) {
        this.plugin = plugin;
        this.selector = selector;
        this.packetListener = new PacketListenerAbstract(PacketListenerPriority.NORMAL) {
            @Override
            public void onPacketSend(PacketSendEvent event) {
                if (event.getPacketType() != PacketType.Play.Server.ENTITY_METADATA) {
                    return;
                }
                Player player = event.getPlayer();
                if (player == null) {
                    return;
                }

                WrapperPlayServerEntityMetadata wrapper = new WrapperPlayServerEntityMetadata(event);
                int entityId = wrapper.getEntityId();
                if (!isHovering(player.getUniqueId(), entityId)) {
                    return;
                }

                List<EntityData<?>> metadata = new ArrayList<>(wrapper.getEntityMetadata());
                if (!applyHoverMetadata(metadata, player.getWorld(), entityId)) {
                    return;
                }

                wrapper.setEntityMetadata(metadata);
                event.markForReEncode(true);
            }
        };
    }

    void enable() {
        PacketEvents.getAPI().getEventManager().registerListener(packetListener);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (Player player : Bukkit.getOnlinePlayers()) {
            startScanTask(player);
        }
    }

    void disable() {
        PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
        HandlerList.unregisterAll(this);
        for (ScheduledTask task : scanTasks.values()) {
            if (task != null) {
                task.cancel();
            }
        }
        scanTasks.clear();

        for (Map.Entry<UUID, Integer> entry : hoveredDisplayByPlayer.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline()) {
                sendBaselineMetadata(player, entry.getValue());
            }
        }
        hoveredDisplayByPlayer.clear();
    }

    boolean isHovering(UUID playerId, int displayEntityId) {
        Integer hovered = hoveredDisplayByPlayer.get(playerId);
        return hovered != null && hovered == displayEntityId;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        startScanTask(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        cancelScanTask(playerId);
        hoveredDisplayByPlayer.remove(playerId);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        hoveredDisplayByPlayer.remove(event.getPlayer().getUniqueId());
    }

    private void startScanTask(Player player) {
        cancelScanTask(player.getUniqueId());
        long period = selector.hoverSettings().scanPeriod();
        ScheduledTask task = player.getScheduler().runAtFixedRate(
                plugin,
                scheduledTask -> {
                    if (!player.isOnline()) {
                        scheduledTask.cancel();
                        scanTasks.remove(player.getUniqueId());
                        return;
                    }
                    updateHover(player);
                },
                null,
                period,
                period
        );
        scanTasks.put(player.getUniqueId(), task);
    }

    private void cancelScanTask(UUID playerId) {
        ScheduledTask task = scanTasks.remove(playerId);
        if (task != null) {
            task.cancel();
        }
    }

    private void updateHover(Player player) {
        HologramHoverSettings settings = selector.hoverSettings();
        double reach = resolveReach(player, settings);

        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();

        ActiveHologram targeted = null;
        double closestHit = Double.MAX_VALUE;

        for (ActiveHologram active : selector.activeHolograms()) {
            Interaction interaction = active.interaction();
            if (interaction == null || !interaction.isValid()) {
                continue;
            }
            if (!player.getWorld().equals(interaction.getWorld())) {
                continue;
            }

            BoundingBox box = interaction.getBoundingBox();
            RayTraceResult rayHit = box.rayTrace(eye.toVector(), direction, reach);
            if (rayHit == null) {
                continue;
            }

            double hitDist = rayHit.getHitPosition().distance(eye.toVector());
            if (hitDist > closestHit) {
                continue;
            }

            Display display = active.display();
            if (display == null || !display.isValid()) {
                continue;
            }

            closestHit = hitDist;
            targeted = active;
        }

        Integer newDisplayId = targeted != null ? targeted.displayEntityId() : null;

        UUID playerId = player.getUniqueId();
        Integer previous = hoveredDisplayByPlayer.get(playerId);
        if (Objects.equals(previous, newDisplayId)) {
            return;
        }

        if (previous != null) {
            hoveredDisplayByPlayer.remove(playerId);
            sendBaselineMetadata(player, previous);
        }

        if (newDisplayId != null) {
            hoveredDisplayByPlayer.put(playerId, newDisplayId);
            sendHoverMetadata(player, newDisplayId);
        }
    }

    private double resolveReach(Player player, HologramHoverSettings settings) {
        if (settings.reachOverride() > 0.0) {
            return settings.reachOverride();
        }
        AttributeInstance attribute = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        double base = attribute != null ? attribute.getValue() : DEFAULT_ENTITY_REACH;
        return base + settings.extraReach();
    }

    private void sendHoverMetadata(Player player, int displayEntityId) {
        Entity entity = SpigotConversionUtil.getEntityById(player.getWorld(), displayEntityId);
        if (!(entity instanceof Display display)) {
            return;
        }

        List<EntityData<?>> metadata = new ArrayList<>(SpigotConversionUtil.getEntityMetadata(display));
        if (!applyHoverMetadata(metadata, player.getWorld(), displayEntityId)) {
            return;
        }

        PacketEvents.getAPI().getPlayerManager().sendPacket(
                player,
                new WrapperPlayServerEntityMetadata(displayEntityId, metadata)
        );
    }

    private void sendBaselineMetadata(Player player, int displayEntityId) {
        Entity entity = SpigotConversionUtil.getEntityById(player.getWorld(), displayEntityId);
        if (!(entity instanceof Display display)) {
            return;
        }

        PacketEvents.getAPI().getPlayerManager().sendPacket(
                player,
                new WrapperPlayServerEntityMetadata(displayEntityId, SpigotConversionUtil.getEntityMetadata(display))
        );
    }

    private boolean applyHoverMetadata(List<EntityData<?>> metadata, org.bukkit.World world, int entityId) {
        HologramHoverSettings settings = selector.hoverSettings();
        boolean modified = false;

        if (settings.glow()) {
            modified |= setGlowing(metadata);
        }

        float multiplier = settings.scaleMultiplier();
        if (multiplier > 1.0f) {
            EntityData<?> scaleData = find(metadata, META_SCALE);
            if (scaleData != null && scaleData.getType() == EntityDataTypes.VECTOR3F) {
                Vector3f scale = (Vector3f) scaleData.getValue();
                setScale(scaleData, scale.multiply(multiplier));
                modified = true;
            } else {
                Entity entity = SpigotConversionUtil.getEntityById(world, entityId);
                if (entity instanceof Display display) {
                    org.joml.Vector3f bukkitScale = display.getTransformation().getScale();
                    metadata.add(new EntityData<>(META_SCALE, EntityDataTypes.VECTOR3F,
                            toPacketVector(bukkitScale).multiply(multiplier)));
                    modified = true;
                }
            }
        }

        return modified;
    }

    private static boolean setGlowing(List<EntityData<?>> metadata) {
        EntityData<?> flagsData = find(metadata, META_FLAGS);
        if (flagsData != null && flagsData.getType() == EntityDataTypes.BYTE) {
            byte flags = (Byte) flagsData.getValue();
            setByte(flagsData, (byte) (flags | GLOWING_FLAG));
            return true;
        }

        metadata.add(new EntityData<>(META_FLAGS, EntityDataTypes.BYTE, GLOWING_FLAG));
        return true;
    }

    private static Vector3f toPacketVector(org.joml.Vector3f vector) {
        return new Vector3f(vector.x, vector.y, vector.z);
    }

    @SuppressWarnings("unchecked")
    private static void setByte(EntityData<?> data, byte value) {
        ((EntityData<Byte>) data).setValue(value);
    }

    @SuppressWarnings("unchecked")
    private static void setScale(EntityData<?> data, Vector3f value) {
        ((EntityData<Vector3f>) data).setValue(value);
    }

    private static EntityData<?> find(List<EntityData<?>> metadata, int index) {
        for (EntityData<?> data : metadata) {
            if (data.getIndex() == index) {
                return data;
            }
        }
        return null;
    }
}