package net.mineskylobby.hologram;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import me.clip.placeholderapi.PlaceholderAPI;
import net.mineskylobby.MineSkyLobby;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class HologramSelector implements Listener {

    private static final double PURGE_RADIUS = 10.0;
    private static final long HEALTH_CHECK_INTERVAL = 100L;
    private static final long FAILURE_LOG_COOLDOWN_MS = 60_000L;

    private final MineSkyLobby plugin;
    private final NamespacedKey hologramIdKey;
    private final Map<String, ActiveHologram> activeHolograms = new ConcurrentHashMap<>();
    private final Map<String, HologramDefinition> definitions = new ConcurrentHashMap<>();
    private final Set<String> respawnLocks = ConcurrentHashMap.newKeySet();
    private final Set<String> forceLoadedChunks = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> lastFailureLog = new ConcurrentHashMap<>();

    private File hologramFile;
    private FileConfiguration hologramConfig;
    private ScheduledTask healthTask;
    private HologramHoverEffects hoverEffects;
    private HologramHoverSettings hoverSettings = HologramHoverSettings.defaults();

    public HologramSelector(MineSkyLobby plugin) {
        this.plugin = plugin;
        this.hologramIdKey = new NamespacedKey(plugin, "hologram_selector_id");
        loadFile();
        loadDefinitions();
        bootstrapHolograms();
        startHealthTask();
        initHoverEffects();
    }

    public Collection<String> getHologramIds() {
        return Collections.unmodifiableSet(definitions.keySet());
    }

    public HologramDefinition getDefinition(String id) {
        return definitions.get(id.toLowerCase(Locale.ROOT));
    }

    public void reload() {
        stopHealthTask();
        shutdown();
        loadFile();
        loadDefinitions();
        bootstrapHolograms();
        startHealthTask();
        initHoverEffects();
    }

    public void shutdown() {
        stopHealthTask();
        if (hoverEffects != null) {
            hoverEffects.disable();
            hoverEffects = null;
        }
        for (HologramDefinition def : new ArrayList<>(definitions.values())) {
            releaseChunkLoad(def);
            destroyAtRegion(def);
        }
        activeHolograms.clear();
        forceLoadedChunks.clear();
    }

    public void save() {
        if (hologramConfig == null || hologramFile == null) {
            return;
        }
        try {
            hologramConfig.save(hologramFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("Nao foi possivel salvar holograms.yml: " + ex.getMessage());
        }
    }

    public boolean createHologram(String id, HologramDefinition.DisplayType type, Material material, Location location) {
        String key = normalizeId(id);
        if (definitions.containsKey(key)) {
            return false;
        }

        Location loc = location.clone();
        HologramDefinition def = new HologramDefinition(
                key,
                type,
                material,
                loc,
                loc.getYaw(),
                loc.getPitch(),
                new Vector3f(1f, 1f, 1f),
                HologramDefinition.defaultDisplayOffset(type),
                1f,
                1f,
                new Vector3f(),
                HologramAnimation.FLOAT,
                1f,
                0,
                3,
                2,
                List.of(),
                List.of()
        );

        definitions.put(key, def);
        def.writeToConfig(hologramConfig);
        save();
        respawnAtomic(def);
        return true;
    }

    public boolean deleteHologram(String id) {
        String key = normalizeId(id);
        HologramDefinition def = definitions.remove(key);
        if (def == null) {
            return false;
        }

        activeHolograms.remove(key);
        releaseChunkLoad(def);
        purgeAtRegion(def);
        hologramConfig.set("holograms." + key, null);
        save();
        lastFailureLog.remove(key);
        return true;
    }

    public boolean updateDefinition(HologramDefinition updated) {
        String key = normalizeId(updated.id());
        if (!definitions.containsKey(key)) {
            return false;
        }

        HologramDefinition previous = definitions.get(key);
        if (previous != null && !sameChunk(previous, updated)) {
            releaseChunkLoad(previous);
        }

        definitions.put(key, updated);
        updated.writeToConfig(hologramConfig);
        save();
        respawnAtomic(updated);
        return true;
    }

    private void loadFile() {
        hologramFile = new File(plugin.getDataFolder(), "holograms.yml");
        if (!hologramFile.exists()) {
            plugin.saveResource("holograms.yml", false);
        }
        hologramConfig = YamlConfiguration.loadConfiguration(hologramFile);
        hoverSettings = HologramHoverSettings.fromConfig(hologramConfig);
    }

    HologramHoverSettings hoverSettings() {
        return hoverSettings;
    }

    Collection<ActiveHologram> activeHolograms() {
        return Collections.unmodifiableCollection(activeHolograms.values());
    }

    private void loadDefinitions() {
        definitions.clear();
        ConfigurationSection root = hologramConfig.getConfigurationSection("holograms");
        if (root == null) {
            return;
        }

        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) {
                continue;
            }
            HologramDefinition def = HologramDefinition.fromConfig(id.toLowerCase(Locale.ROOT), section);
            if (def.location() == null || def.location().getWorld() == null) {
                plugin.getLogger().warning("Holograma '" + id + "' ignorado: localizacao invalida.");
                continue;
            }
            definitions.put(def.id(), def);
        }
    }

    private void bootstrapHolograms() {
        for (HologramDefinition def : definitions.values()) {
            respawnAtomic(def);
        }
    }

    private void bootstrapMissingHolograms() {
        for (HologramDefinition def : definitions.values()) {
            ActiveHologram active = activeHolograms.get(def.id());
            if (active == null || !active.isHealthy()) {
                respawnAtomic(def);
            }
        }
    }

    private void startHealthTask() {
        stopHealthTask();
        healthTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> {
            if (definitions.isEmpty()) {
                return;
            }

            for (HologramDefinition def : definitions.values()) {
                ActiveHologram active = activeHolograms.get(def.id());

                if (active != null && active.isHealthy()) {
                    continue;
                }

                if (respawnLocks.contains(def.id())) {
                    continue;
                }

                if (!prepareChunk(def)) {
                    continue;
                }

                activeHolograms.remove(def.id());
                respawnAtomic(def);
            }
        }, HEALTH_CHECK_INTERVAL, HEALTH_CHECK_INTERVAL);
    }

    private void stopHealthTask() {
        if (healthTask != null) {
            healthTask.cancel();
            healthTask = null;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (definitions.isEmpty()) {
            return;
        }
        event.getPlayer().getScheduler().runDelayed(plugin, task -> bootstrapMissingHolograms(), null, 40L);
    }

    /**
     * Purge + spawn em uma unica task regional para evitar duplicatas por race condition.
     */
    private void respawnAtomic(HologramDefinition def) {
        Location loc = def.location();
        if (loc == null || loc.getWorld() == null) {
            return;
        }

        if (!respawnLocks.add(def.id())) {
            return;
        }

        if (!prepareChunk(def)) {
            respawnLocks.remove(def.id());
            return;
        }

        Bukkit.getRegionScheduler().run(plugin, loc, task -> {
            try {
                if (!isChunkReady(loc)) {
                    return;
                }

                ActiveHologram existing = activeHolograms.remove(def.id());
                if (existing != null) {
                    existing.destroy();
                }
                purgeOrphans(def.id(), loc);

                ActiveHologram active = new ActiveHologram(plugin, hologramIdKey, def);
                if (active.spawn()) {
                    activeHolograms.put(def.id(), active);
                    lastFailureLog.remove(def.id());
                } else {
                    logSpawnFailureOnce(def.id());
                }
            } finally {
                respawnLocks.remove(def.id());
            }
        });
    }

    private boolean prepareChunk(HologramDefinition def) {
        Location loc = def.location();
        if (loc == null || loc.getWorld() == null) {
            return false;
        }

        World world = loc.getWorld();
        int chunkX = loc.getBlockX() >> 4;
        int chunkZ = loc.getBlockZ() >> 4;

        if (!world.isChunkLoaded(chunkX, chunkZ)) {
            world.loadChunk(chunkX, chunkZ, true);
        }

        String chunkKey = chunkKey(world, chunkX, chunkZ);
        if (!forceLoadedChunks.contains(chunkKey)) {
            world.setChunkForceLoaded(chunkX, chunkZ, true);
            forceLoadedChunks.add(chunkKey);
        }

        return world.isChunkLoaded(chunkX, chunkZ);
    }

    private void releaseChunkLoad(HologramDefinition def) {
        Location loc = def.location();
        if (loc == null || loc.getWorld() == null) {
            return;
        }

        World world = loc.getWorld();
        int chunkX = loc.getBlockX() >> 4;
        int chunkZ = loc.getBlockZ() >> 4;
        String chunkKey = chunkKey(world, chunkX, chunkZ);

        if (!forceLoadedChunks.remove(chunkKey)) {
            return;
        }

        boolean stillNeeded = definitions.values().stream()
                .anyMatch(other -> other != def && sameChunk(other, world, chunkX, chunkZ));

        if (!stillNeeded) {
            world.setChunkForceLoaded(chunkX, chunkZ, false);
        }
    }

    private static boolean sameChunk(HologramDefinition a, HologramDefinition b) {
        Location locA = a.location();
        Location locB = b.location();
        if (locA == null || locB == null || locA.getWorld() == null || locB.getWorld() == null) {
            return false;
        }
        return locA.getWorld().equals(locB.getWorld())
                && (locA.getBlockX() >> 4) == (locB.getBlockX() >> 4)
                && (locA.getBlockZ() >> 4) == (locB.getBlockZ() >> 4);
    }

    private static boolean sameChunk(HologramDefinition def, World world, int chunkX, int chunkZ) {
        Location loc = def.location();
        if (loc == null || loc.getWorld() == null || world == null) {
            return false;
        }
        return loc.getWorld().equals(world)
                && (loc.getBlockX() >> 4) == chunkX
                && (loc.getBlockZ() >> 4) == chunkZ;
    }

    private static boolean isChunkReady(Location loc) {
        World world = loc.getWorld();
        if (world == null) {
            return false;
        }
        Chunk chunk = world.getChunkAt(loc);
        return chunk.isLoaded();
    }

    private static String chunkKey(World world, int chunkX, int chunkZ) {
        return world.getUID() + ":" + chunkX + ":" + chunkZ;
    }

    private void logSpawnFailureOnce(String id) {
        long now = System.currentTimeMillis();
        Long last = lastFailureLog.get(id);
        if (last != null && now - last < FAILURE_LOG_COOLDOWN_MS) {
            return;
        }
        lastFailureLog.put(id, now);
        plugin.getLogger().warning(
                "Falha ao criar holograma '" + id + "'. "
                        + "Verifique se o mundo/chunk existe e se a localizacao esta correta. "
                        + "Nova tentativa em silencio por 60s."
        );
    }

    private void destroyAtRegion(HologramDefinition def) {
        Location loc = def.location();
        if (loc == null || loc.getWorld() == null) {
            return;
        }

        ActiveHologram active = activeHolograms.remove(def.id());
        Bukkit.getRegionScheduler().run(plugin, loc, task -> {
            if (active != null) {
                active.destroy();
            }
            purgeOrphans(def.id(), loc);
        });
    }

    private void purgeAtRegion(HologramDefinition def) {
        Location loc = def.location();
        if (loc == null || loc.getWorld() == null) {
            return;
        }

        Bukkit.getRegionScheduler().run(plugin, loc, task -> purgeOrphans(def.id(), loc));
    }

    private void purgeOrphans(String id, Location center) {
        World world = center.getWorld();
        if (world == null || !isChunkReady(center)) {
            return;
        }

        for (Entity entity : world.getNearbyEntities(center, PURGE_RADIUS, PURGE_RADIUS, PURGE_RADIUS)) {
            if (!(entity instanceof Display) && !(entity instanceof Interaction)) {
                continue;
            }
            String stored = entity.getPersistentDataContainer().get(hologramIdKey, PersistentDataType.STRING);
            if (id.equals(stored)) {
                entity.remove();
            }
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction interaction)) {
            return;
        }

        HologramDefinition def = resolveDefinition(interaction);
        if (def == null) {
            return;
        }

        event.setCancelled(true);
        executeCommands(event.getPlayer(), def.rightClickCommands());
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction interaction)) {
            return;
        }

        HologramDefinition def = resolveDefinition(interaction);
        if (def == null) {
            return;
        }

        event.setCancelled(true);
        executeCommands(event.getPlayer(), def.rightClickCommands());
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onLeftClick(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }
        if (!(event.getEntity() instanceof Interaction)) {
            return;
        }

        HologramDefinition def = resolveDefinition(event.getEntity());
        if (def == null) {
            return;
        }

        event.setCancelled(true);
        executeCommands(player, def.leftClickCommands());
    }

    boolean isHologramInteraction(Entity entity) {
        return resolveDefinition(entity) != null;
    }

    ActiveHologram findActiveHologram(Entity interaction) {
        HologramDefinition def = resolveDefinition(interaction);
        if (def == null) {
            return null;
        }
        return activeHolograms.get(def.id());
    }

    private HologramDefinition resolveDefinition(Entity entity) {
        String id = entity.getPersistentDataContainer().get(hologramIdKey, PersistentDataType.STRING);
        if (id == null) {
            return null;
        }
        return definitions.get(id.toLowerCase(Locale.ROOT));
    }

    private void initHoverEffects() {
        if (hoverEffects != null) {
            hoverEffects.disable();
            hoverEffects = null;
        }
        if (!hoverSettings.enabled()) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("packetevents")) {
            plugin.getLogger().warning(
                    "PacketEvents nao encontrado — efeito de hover (glow + scale) dos hologramas desabilitado."
            );
            return;
        }
        hoverEffects = new HologramHoverEffects(plugin, this);
        hoverEffects.enable();
    }

    private void executeCommands(Player player, List<String> commands) {
        if (commands == null || commands.isEmpty()) {
            return;
        }

        for (String raw : commands) {
            if (raw == null || raw.isBlank()) {
                continue;
            }

            String cmd = raw.trim();
            boolean asConsole = cmd.startsWith("[console]");
            if (asConsole) {
                cmd = cmd.substring("[console]".length()).trim();
            } else if (cmd.startsWith("!")) {
                cmd = cmd.substring(1).trim();
                asConsole = true;
            }

            cmd = cmd.replace("%player%", player.getName())
                    .replace("<player>", player.getName());

            if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                cmd = PlaceholderAPI.setPlaceholders(player, cmd);
            }

            if (asConsole) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            } else {
                player.performCommand(cmd);
            }
        }
    }

    private static String normalizeId(String id) {
        return id.trim().toLowerCase(Locale.ROOT);
    }

    public static List<String> parseCommandList(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        if (raw.contains(";")) {
            String[] parts = raw.split(";");
            List<String> list = new ArrayList<>(parts.length);
            for (String part : parts) {
                if (!part.isBlank()) {
                    list.add(part.trim());
                }
            }
            return list;
        }
        return List.of(raw.trim());
    }

    public static List<String> animationSuggestions() {
        List<String> names = new ArrayList<>(HologramAnimation.values().length);
        for (HologramAnimation anim : HologramAnimation.values()) {
            names.add(anim.name().toLowerCase(Locale.ROOT));
        }
        return names;
    }
}