package net.mineskylobby.events;

import io.papermc.paper.event.player.AsyncChatEvent;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.mineskylobby.MineSkyLobby;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MiscEvents implements Listener {

    public static final String BYPASS_PERMISSION = "mineskylobby.chat.bypass";
    public static final String COLOR_PERMISSION = "mineskylobby.chat.color";
    public static final String JOIN_NOTIFY_PERMISSION = "mineskylobby.join.notify";
    public static final String JOIN_GAMEMODE_BYPASS_PERMISSION = "mineskylobby.join.gamemode.bypass";
    public static final String FLY_PERMISSION = "mineskylobby.fly";

    private static final String DEFAULT_JOIN =
            "%luckperms-prefix%%player_name% <dark_gray>|</dark_gray> <#b3ffae><bold>entrou no lobby!</bold></#b3ffae>";
    private static final String DEFAULT_CHAT_FORMAT =
            "%luckperms_prefix%%player_name% <dark_gray>»</dark_gray> <gray><message></gray>";

    private static final Pattern SPIGOT_HEX_PATTERN = Pattern.compile(
            "[&§]x[&§]([0-9a-fA-F])[&§]([0-9a-fA-F])[&§]([0-9a-fA-F])[&§]([0-9a-fA-F])[&§]([0-9a-fA-F])[&§]([0-9a-fA-F])");
    private static final Pattern AMPERSAND_HEX_PATTERN = Pattern.compile("[&§]#([0-9a-fA-F]{6})");
    private static final Pattern LEGACY_CODE_PATTERN = Pattern.compile("[&§]([0-9a-fk-orA-FK-OR])");

    private final MineSkyLobby plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final Map<UUID, Deque<Long>> recentMessages = new ConcurrentHashMap<>();

    private volatile ConfigSnapshot config;

    private record ConfigSnapshot(
            String joinNotify,
            boolean chatEnabled,
            String disabledMessage,
            String chatFormat,
            boolean antifloodEnabled,
            int maxMessages,
            long windowMillis,
            String waitMessage
    ) {}

    public MiscEvents(MineSkyLobby plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        FileConfiguration cfg = plugin.getConfig();
        this.config = new ConfigSnapshot(
                cfg.getString("join-notify", DEFAULT_JOIN),
                cfg.getBoolean("chat.enabled", true),
                cfg.getString("chat.disabled-message", "<red>O chat está desativado no momento."),
                cfg.getString("chat.formattion", DEFAULT_CHAT_FORMAT),
                cfg.getBoolean("chat.antiflood.enabled", true),
                Math.max(1, cfg.getInt("chat.antiflood.max-messages", 2)),
                Math.max(500L, cfg.getLong("chat.antiflood.window-ms", 2000L)),
                cfg.getString("chat.antiflood.wait-message", "<red>Aguarde um pouco antes de enviar outra mensagem.")
        );
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPlayerJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();

        Location spawn = plugin.getSpawnLocation();
        if (spawn != null && spawn.getWorld() != null) {
            p.teleportAsync(spawn).thenAccept(success -> {
                if (success && p.hasPermission(FLY_PERMISSION)) {
                    p.getScheduler().run(plugin, task -> {
                        p.setAllowFlight(true);
                        p.setFlying(true);
                    }, null);
                }
            });
        } else if (p.hasPermission(FLY_PERMISSION)) {
            p.setAllowFlight(true);
            p.setFlying(true);
        }

        if (!p.hasPermission(JOIN_NOTIFY_PERMISSION)) {
            e.joinMessage(null);
            return;
        }

        String rawMessage = config.joinNotify();
        if (rawMessage == null || rawMessage.isEmpty()) {
            e.joinMessage(null);
            return;
        }

        rawMessage = rawMessage
                .replace("%luckperms_prefix%", "%luckperms_prefix%<!bold>")
                .replace("%luckperms-prefix%", "%luckperms-prefix%<!bold>");

        rawMessage = applyPlaceholders(p, rawMessage);
        Component joinComponent = miniMessage.deserialize(convertLegacyToMiniMessage(rawMessage));
        e.joinMessage(joinComponent);
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPlayerQuit(PlayerQuitEvent e) {
        e.setQuitMessage(null);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChatAntiflood(AsyncChatEvent e) {
        Player p = e.getPlayer();
        ConfigSnapshot snap = this.config;

        if (!snap.chatEnabled() && !p.hasPermission(BYPASS_PERMISSION)) {
            e.setCancelled(true);
            if (snap.disabledMessage() != null && !snap.disabledMessage().isEmpty()) {
                p.sendMessage(miniMessage.deserialize(
                        convertLegacyToMiniMessage(applyPlaceholders(p, snap.disabledMessage()))));
            }
            return;
        }

        if (!snap.antifloodEnabled() || p.hasPermission(BYPASS_PERMISSION)) {
            return;
        }

        long now = System.currentTimeMillis();
        Deque<Long> timestamps = recentMessages.computeIfAbsent(p.getUniqueId(), id -> new ArrayDeque<>());

        synchronized (timestamps) {
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() > snap.windowMillis()) {
                timestamps.pollFirst();
            }

            if (timestamps.size() >= snap.maxMessages()) {
                e.setCancelled(true);
                if (snap.waitMessage() != null && !snap.waitMessage().isEmpty()) {
                    p.sendMessage(miniMessage.deserialize(
                            convertLegacyToMiniMessage(applyPlaceholders(p, snap.waitMessage()))));
                }
                return;
            }

            timestamps.addLast(now);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChatFormat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        String rawFormat = config.chatFormat();

        if (rawFormat == null || rawFormat.isBlank()) {
            rawFormat = DEFAULT_CHAT_FORMAT;
        }

        rawFormat = rawFormat
                .replace("%luckperms_prefix%", "%luckperms_prefix%<!bold>")
                .replace("%luckperms-prefix%", "%luckperms-prefix%<!bold>")
                .replace("%message%", "<message>");

        rawFormat = applyPlaceholders(p, rawFormat);
        rawFormat = convertLegacyToMiniMessage(rawFormat);

        String rawMessage = PlainTextComponentSerializer.plainText().serialize(e.message());
        Component messageBody = p.hasPermission(COLOR_PERMISSION)
                ? miniMessage.deserialize(convertLegacyToMiniMessage(rawMessage))
                : Component.text(rawMessage);

        messageBody = messageBody.decorationIfAbsent(TextDecoration.BOLD, TextDecoration.State.FALSE);

        Component formattedLine = miniMessage.deserialize(
                rawFormat,
                Placeholder.component("message", messageBody)
        );

        e.renderer((source, sourceDisplayName, message, viewer) -> formattedLine);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        recentMessages.remove(e.getPlayer().getUniqueId());
    }

    private String applyPlaceholders(Player p, String text) {
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            text = PlaceholderAPI.setPlaceholders(p, text);
        } else {
            text = text.replace("%luckperms_prefix%", "")
                    .replace("%luckperms-prefix%", "");
        }

        return text.replace("%player_name%", p.getName())
                .replace("%player_uuid%", p.getUniqueId().toString());
    }

    private String convertLegacyToMiniMessage(String text) {
        if (!text.contains("&") && !text.contains("§")) {
            return text;
        }

        Matcher spigotHex = SPIGOT_HEX_PATTERN.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (spigotHex.find()) {
            String hex = "#" + spigotHex.group(1) + spigotHex.group(2) + spigotHex.group(3)
                    + spigotHex.group(4) + spigotHex.group(5) + spigotHex.group(6);
            spigotHex.appendReplacement(sb, "<" + hex + ">");
        }
        spigotHex.appendTail(sb);

        Matcher ampHex = AMPERSAND_HEX_PATTERN.matcher(sb.toString());
        sb = new StringBuilder();
        while (ampHex.find()) {
            ampHex.appendReplacement(sb, "<#" + ampHex.group(1) + ">");
        }
        ampHex.appendTail(sb);

        Matcher legacy = LEGACY_CODE_PATTERN.matcher(sb.toString());
        sb = new StringBuilder();
        while (legacy.find()) {
            String tag = switch (Character.toLowerCase(legacy.group(1).charAt(0))) {
                case '0' -> "<black>";
                case '1' -> "<dark_blue>";
                case '2' -> "<dark_green>";
                case '3' -> "<dark_aqua>";
                case '4' -> "<dark_red>";
                case '5' -> "<dark_purple>";
                case '6' -> "<gold>";
                case '7' -> "<gray>";
                case '8' -> "<dark_gray>";
                case '9' -> "<blue>";
                case 'a' -> "<green>";
                case 'b' -> "<aqua>";
                case 'c' -> "<red>";
                case 'd' -> "<light_purple>";
                case 'e' -> "<yellow>";
                case 'f' -> "<white>";
                case 'k' -> "<obfuscated>";
                case 'l' -> "<bold>";
                case 'm' -> "<strikethrough>";
                case 'n' -> "<underlined>";
                case 'o' -> "<italic>";
                case 'r' -> "<reset>";
                default -> legacy.group(0);
            };
            legacy.appendReplacement(sb, tag);
        }
        legacy.appendTail(sb);

        return sb.toString();
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if(e.getEntity() instanceof Player)
            e.setCancelled(true);
    }
}