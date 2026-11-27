package net.mineskylobby.selector;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.mineskylobby.MineSkyLobby;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ServerSelector implements Listener, PluginMessageListener {

    private final MineSkyLobby plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final NamespacedKey compassKey;
    private final Map<String, Integer> onlineCounts = new ConcurrentHashMap<>();
    public static final String PROXY_CHANNEL = "minesky:network";

    private volatile SelectorConfig config;
    private ScheduledTask countTask;

    private record ServerOption(
            String id,
            String proxyServer,
            String version,
            int slot,
            Material material,
            String displayName,
            List<String> lore
    ) {}

    private record SelectorConfig(
            boolean compassEnabled,
            int compassSlot,
            Material compassMaterial,
            String compassName,
            List<String> compassLore,
            boolean lockInInventory,
            String menuTitle,
            int menuSize,
            boolean fillerEnabled,
            Material fillerMaterial,
            String connectingMessage,
            Map<Integer, ServerOption> serversBySlot
    ) {}

    private static final class MenuHolder implements InventoryHolder {
        private final Map<Integer, ServerOption> options;
        private Inventory inventory;

        private MenuHolder(Map<Integer, ServerOption> options) {
            this.options = options;
        }

        private void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        private ServerOption getOption(int slot) {
            return options.get(slot);
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    public ServerSelector(MineSkyLobby plugin) {
        this.plugin = plugin;
        this.compassKey = new NamespacedKey(plugin, "server_selector_compass");
        reload();
    }

    public void reload() {
        FileConfiguration cfg = plugin.getConfig();

        boolean compassEnabled = cfg.getBoolean("selector.compass.enabled", true);
        int compassSlot = Math.max(0, Math.min(8, cfg.getInt("selector.compass.slot", 4)));
        Material compassMaterial = parseMaterial(cfg.getString("selector.compass.material", "COMPASS"), Material.COMPASS);
        String compassName = cfg.getString("selector.compass.name",
                "<#b3ffae><bold>Selecionar Servidor</bold></#b3ffae> <gray>(Clique)</gray>");
        List<String> compassLore = cfg.getStringList("selector.compass.lore");
        if (compassLore.isEmpty()) {
            compassLore = List.of("<gray>Clique para escolher em qual", "<gray>servidor você deseja jogar!");
        }
        boolean lockInInventory = cfg.getBoolean("selector.compass.lock-in-inventory", true);

        String menuTitle = cfg.getString("selector.menu.title", "<dark_gray>Escolha seu Servidor</dark_gray>");
        int rawSize = cfg.getInt("selector.menu.size", 27);
        int menuSize = Math.max(9, Math.min(54, ((rawSize + 8) / 9) * 9));
        boolean fillerEnabled = cfg.getBoolean("selector.menu.filler.enabled", true);
        Material fillerMaterial = parseMaterial(
                cfg.getString("selector.menu.filler.material", "GRAY_STAINED_GLASS_PANE"),
                Material.GRAY_STAINED_GLASS_PANE
        );
        String connectingMessage = cfg.getString(
                "selector.connecting-message",
                "<#b3ffae><bold>MineSky</bold></#b3ffae> <dark_gray>|</dark_gray> <gray>Conectando ao servidor <server><gray>...</gray>"
        );

        Map<Integer, ServerOption> servers = new HashMap<>();
        ConfigurationSection serversSection = cfg.getConfigurationSection("selector.menu.servers");
        if (serversSection != null) {
            for (String key : serversSection.getKeys(false)) {
                ConfigurationSection sec = serversSection.getConfigurationSection(key);
                if (sec == null) {
                    continue;
                }
                int slot = sec.getInt("slot", 11);
                if (slot < 0 || slot >= menuSize) {
                    continue;
                }
                String proxyServer = sec.getString("server", key);
                String version = sec.getString("version", "26.3");
                Material mat = parseMaterial(sec.getString("material", "STONE"), Material.STONE);
                String name = sec.getString("name", "<white>" + key + "</white>");
                List<String> lore = sec.getStringList("lore");
                servers.put(slot, new ServerOption(key, proxyServer, version, slot, mat, name, List.copyOf(lore)));
            }
        } else {
            servers.put(11, new ServerOption(
                    "anarquia",
                    "anarquia",
                    "26.3",
                    11,
                    Material.TNT,
                    "<#ff6b6b><bold>Semi Anarquia</bold></#ff6b6b>",
                    List.of(
                            "<gray>Versão: <white><version></white>",
                            "<gray>Jogadores online: <#b3ffae><online></#b3ffae>",
                            "",
                            "<gray>Sobreviva com regras leves, faça alianças",
                            "<gray>ou domine o servidor do seu jeito.",
                            "",
                            "<yellow>Clique para conectar!"
                    )
            ));
            servers.put(15, new ServerOption(
                    "survival",
                    "survival",
                    "26.1.2",
                    15,
                    Material.GRASS_BLOCK,
                    "<#b3ffae><bold>Survival</bold></#b3ffae>",
                    List.of(
                            "<gray>Versão: <white><version></white>",
                            "<gray>Jogadores online: <#b3ffae><online></#b3ffae>",
                            "",
                            "<gray>Construa sua base, explore o mundo",
                            "<gray>e jogue com seus amigos.",
                            "",
                            "<yellow>Clique para conectar!"
                    )
            ));
        }

        this.config = new SelectorConfig(
                compassEnabled,
                compassSlot,
                compassMaterial,
                compassName,
                List.copyOf(compassLore),
                lockInInventory,
                menuTitle,
                menuSize,
                fillerEnabled,
                fillerMaterial,
                connectingMessage,
                Map.copyOf(servers)
        );
    }

    public void startCountTask() {
        stopCountTask();
        countTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> {
            Player carrier = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
            if (carrier == null) {
                return;
            }
            carrier.getScheduler().run(plugin, entityTask -> requestPlayerCounts(carrier), null);
        }, 20L, 60L);
    }

    public void stopCountTask() {
        if (countTask != null) {
            countTask.cancel();
            countTask = null;
        }
    }

    public void requestPlayerCounts(Player carrier) {
        if (carrier == null || !carrier.isOnline()) {
            return;
        }
        sendPlayerCountRequest(carrier, "ALL");
        for (ServerOption option : config.serversBySlot().values()) {
            sendPlayerCountRequest(carrier, option.proxyServer());
        }
    }

    private void sendPlayerCountRequest(Player player, String serverName) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(baos)) {
            out.writeUTF("PlayerCount");
            out.writeUTF(serverName);
            player.sendPluginMessage(plugin, PROXY_CHANNEL, baos.toByteArray());
        } catch (IOException ignored) {
        }
    }

    public int getOnlineCount(String serverKey) {
        if (serverKey == null || serverKey.isBlank()) {
            return 0;
        }
        String normalized = serverKey.toLowerCase(Locale.ROOT);
        Integer direct = onlineCounts.get(normalized);
        if (direct != null) {
            return direct;
        }
        for (ServerOption option : config.serversBySlot().values()) {
            if (matchesKey(option, normalized)) {
                return onlineCounts.getOrDefault(option.proxyServer().toLowerCase(Locale.ROOT), 0);
            }
        }
        return 0;
    }

    public int getTotalOnlineCount() {
        Integer all = onlineCounts.get("all");
        if (all != null) {
            return all;
        }
        int total = 0;
        for (ServerOption option : config.serversBySlot().values()) {
            total += onlineCounts.getOrDefault(option.proxyServer().toLowerCase(Locale.ROOT), 0);
        }
        return total;
    }

    public String getServerVersion(String serverKey) {
        if (serverKey == null || serverKey.isBlank()) {
            return null;
        }
        String normalized = serverKey.toLowerCase(Locale.ROOT);
        for (ServerOption option : config.serversBySlot().values()) {
            if (matchesKey(option, normalized)) {
                return option.version();
            }
        }
        return null;
    }

    private boolean matchesKey(ServerOption option, String normalizedKey) {
        return option.id().equalsIgnoreCase(normalizedKey)
                || option.proxyServer().equalsIgnoreCase(normalizedKey)
                || option.id().replace('-', '_').equalsIgnoreCase(normalizedKey);
    }

    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player player, byte @NotNull [] message) {
        if (!PROXY_CHANNEL.equals(channel)) {
            return;
        }

        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            String subchannel = in.readUTF();
            if ("PlayerCount".equals(subchannel)) {
                String server = in.readUTF();
                int count = in.readInt();
                onlineCounts.put(server.toLowerCase(Locale.ROOT), count);
            }
        } catch (IOException ignored) {
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onJoin(PlayerJoinEvent e) {
        SelectorConfig snap = this.config;
        if (snap.compassEnabled()) {
            giveCompass(e.getPlayer(), snap);
        }
        e.getPlayer().getScheduler().runDelayed(plugin, task -> requestPlayerCounts(e.getPlayer()), null, 20L);
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onInteract(PlayerInteractEvent e) {
        Action action = e.getAction();
        if (action != Action.RIGHT_CLICK_AIR
                && action != Action.RIGHT_CLICK_BLOCK
                && action != Action.LEFT_CLICK_AIR
                && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }

        ItemStack item = e.getItem();
        if (!isSelectorCompass(item)) {
            return;
        }

        e.setCancelled(true);
        openMenu(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent e) {
        if (e.getInventory().getHolder() instanceof MenuHolder holder) {
            e.setCancelled(true);

            if (e.getClickedInventory() == null || !e.getClickedInventory().equals(e.getInventory())) {
                return;
            }

            if (!(e.getWhoClicked() instanceof Player player)) {
                return;
            }

            ServerOption option = holder.getOption(e.getRawSlot());
            if (option != null) {
                player.closeInventory();
                connectToServer(player, option);
            }
            return;
        }

        SelectorConfig snap = this.config;
        if (!snap.lockInInventory()) {
            return;
        }

        if (isSelectorCompass(e.getCurrentItem()) || isSelectorCompass(e.getCursor())) {
            e.setCancelled(true);
            return;
        }

        if (e.getClick() == ClickType.NUMBER_KEY && e.getWhoClicked() instanceof Player player) {
            ItemStack hotbarItem = player.getInventory().getItem(e.getHotbarButton());
            if (isSelectorCompass(hotbarItem)) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof MenuHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (config.lockInInventory() && isSelectorCompass(e.getItemDrop().getItemStack())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onSwapHand(PlayerSwapHandItemsEvent e) {
        if (!config.lockInInventory()) {
            return;
        }
        if (isSelectorCompass(e.getMainHandItem()) || isSelectorCompass(e.getOffHandItem())) {
            e.setCancelled(true);
        }
    }

    public void giveCompass(Player player, SelectorConfig snap) {
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            if (isSelectorCompass(player.getInventory().getItem(i))) {
                player.getInventory().setItem(i, null);
            }
        }
        player.getInventory().setItem(snap.compassSlot(), createCompass(snap));
    }

    public void openMenu(Player player) {
        requestPlayerCounts(player);

        SelectorConfig snap = this.config;
        MenuHolder holder = new MenuHolder(snap.serversBySlot());
        Inventory inv = Bukkit.createInventory(holder, snap.menuSize(), deserializeNoItalic(snap.menuTitle()));
        holder.setInventory(inv);

        if (snap.fillerEnabled()) {
            ItemStack filler = createFillerItem(snap.fillerMaterial());
            for (int i = 0; i < snap.menuSize(); i++) {
                inv.setItem(i, filler);
            }
        }

        for (ServerOption option : snap.serversBySlot().values()) {
            inv.setItem(option.slot(), createServerItem(player, option));
        }

        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        player.openInventory(inv);
    }

    private void connectToServer(Player player, ServerOption option) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.1f);
        player.performCommand("queue " + option.proxyServer());
    }

    private ItemStack createCompass(SelectorConfig snap) {
        ItemStack item = new ItemStack(snap.compassMaterial());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(deserializeNoItalic(snap.compassName()));
            meta.lore(deserializeLore(snap.compassLore()));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            meta.getPersistentDataContainer().set(compassKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createServerItem(Player player, ServerOption option) {
        ItemStack item = new ItemStack(option.material());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            int online = onlineCounts.getOrDefault(option.proxyServer().toLowerCase(Locale.ROOT), 0);

            String resolvedName = applyServerPlaceholders(player, option.displayName(), option.version(), online);
            meta.displayName(deserializeNoItalic(resolvedName));

            List<Component> lore = new ArrayList<>(option.lore().size());
            for (String line : option.lore()) {
                lore.add(deserializeNoItalic(applyServerPlaceholders(player, line, option.version(), online)));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String applyServerPlaceholders(Player player, String text, String version, int online) {
        text = text.replace("<version>", version)
                .replace("%version%", version)
                .replace("<online>", String.valueOf(online))
                .replace("%online%", String.valueOf(online));

        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            text = PlaceholderAPI.setPlaceholders(player, text);
        }
        return text;
    }

    private ItemStack createFillerItem(Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            meta.setHideTooltip(true);
            item.setItemMeta(meta);
        }
        return item;
    }

    private boolean isSelectorCompass(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(compassKey, PersistentDataType.BYTE);
    }

    private Component deserializeNoItalic(String input) {
        return miniMessage.deserialize(input)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private List<Component> deserializeLore(List<String> lines) {
        List<Component> result = new ArrayList<>(lines.size());
        for (String line : lines) {
            result.add(deserializeNoItalic(line));
        }
        return result;
    }

    private Material parseMaterial(String name, Material fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        Material mat = Material.matchMaterial(name.trim());
        return mat != null ? mat : fallback;
    }
}