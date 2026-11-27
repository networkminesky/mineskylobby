package net.mineskylobby.hook;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.mineskylobby.MineSkyLobby;
import net.mineskylobby.selector.ServerSelector;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

public class MineSkyLobbyExpansion extends PlaceholderExpansion {

    private final MineSkyLobby plugin;
    private final ServerSelector serverSelector;

    public MineSkyLobbyExpansion(MineSkyLobby plugin, ServerSelector serverSelector) {
        this.plugin = plugin;
        this.serverSelector = serverSelector;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "mineskylobby";
    }

    @Override
    public @NotNull String getAuthor() {
        List<String> authors = plugin.getPluginMeta().getAuthors();
        return authors.isEmpty() ? "MineSky" : String.join(", ", authors);
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        String lower = params.toLowerCase(Locale.ROOT);

        if (lower.equals("online") || lower.equals("online_total")) {
            return String.valueOf(serverSelector.getTotalOnlineCount());
        }

        if (lower.startsWith("online_")) {
            String target = params.substring("online_".length());
            return String.valueOf(serverSelector.getOnlineCount(target));
        }

        if (lower.startsWith("version_")) {
            String target = params.substring("version_".length());
            return serverSelector.getServerVersion(target);
        }

        return null;
    }
}