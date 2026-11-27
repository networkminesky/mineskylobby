package net.mineskylobby.commands;

import net.kyori.adventure.text.minimessage.MiniMessage;
import net.mineskylobby.MineSkyLobby;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MineSkyLobbyCommand implements CommandExecutor, TabCompleter {

    private final MineSkyLobby plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final HologramCommand hologramCommand;

    public MineSkyLobbyCommand(MineSkyLobby plugin) {
        this.plugin = plugin;
        this.hologramCommand = new HologramCommand(plugin);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("spawn")) {
            if (!sender.hasPermission("mineskylobby.spawn") && !sender.hasPermission("mineskylobby.admin")) {
                sender.sendMessage(miniMessage.deserialize("<red>Você não tem permissão para executar este comando.</red>"));
                return true;
            }
            if (!(sender instanceof Player player)) {
                sender.sendMessage(miniMessage.deserialize("<red>Apenas jogadores podem usar este comando.</red>"));
                return true;
            }

            Location spawn = plugin.getSpawnLocation();
            if (spawn == null || spawn.getWorld() == null) {
                player.sendMessage(miniMessage.deserialize("<red>O spawn do lobby ainda não foi definido.</red>"));
                return true;
            }

            player.teleportAsync(spawn).thenAccept(success -> {
                if (success) {
                    player.sendMessage(miniMessage.deserialize("<#b3ffae><bold>MineSkyLobby</bold></#b3ffae> <dark_gray>|</dark_gray> <gray>Você foi teleportado para o spawn!</gray>"));
                } else {
                    player.sendMessage(miniMessage.deserialize("<red>Não foi possível teleportar você para o spawn.</red>"));
                }
            });
            return true;
        }

        if (!sender.hasPermission("mineskylobby.admin")) {
            sender.sendMessage(miniMessage.deserialize("<red>Você não tem permissão para executar este comando.</red>"));
            return true;
        }

        if (args.length == 1 && (args[0].equalsIgnoreCase("setar") || args[0].equalsIgnoreCase("setspawn"))) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(miniMessage.deserialize("<red>Apenas jogadores podem usar este comando.</red>"));
                return true;
            }

            Location loc = player.getLocation();
            plugin.setSpawnLocation(loc);

            player.sendMessage(miniMessage.deserialize(
                    String.format(Locale.US,
                            "<#b3ffae><bold>MineSkyLobby</bold></#b3ffae> <dark_gray>|</dark_gray> <gray>Spawn salvo em <white>%s</white> (<white>%.2f, %.2f, %.2f</white>)!</gray>",
                            loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ())
            ));
            return true;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            plugin.reloadPlugin();
            sender.sendMessage(miniMessage.deserialize("<#b3ffae><bold>MineSkyLobby</bold></#b3ffae> <dark_gray>|</dark_gray> <gray>Configuração recarregada com sucesso!</gray>"));
            return true;
        }

        if (args.length >= 1 && args[0].equalsIgnoreCase("hologram")) {
            return hologramCommand.handle(sender, label, args);
        }

        sender.sendMessage(miniMessage.deserialize("<yellow>Uso correto: /" + label + " <spawn|setar|reload|hologram ...></yellow>"));
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("mineskylobby.admin")) {
            if (args.length == 1 && (sender.hasPermission("mineskylobby.spawn"))) {
                String prefix = args[0].toLowerCase(Locale.ROOT);
                if ("spawn".startsWith(prefix)) {
                    return List.of("spawn");
                }
            }
            return Collections.emptyList();
        }

        if (args.length == 1) {
            List<String> suggestions = new ArrayList<>();
            String prefix = args[0].toLowerCase(Locale.ROOT);
            if (sender.hasPermission("mineskylobby.spawn") || sender.hasPermission("mineskylobby.admin")) {
                if ("spawn".startsWith(prefix)) suggestions.add("spawn");
            }
            if ("setar".startsWith(prefix)) suggestions.add("setar");
            if ("setspawn".startsWith(prefix)) suggestions.add("setspawn");
            if ("reload".startsWith(prefix)) suggestions.add("reload");
            if ("hologram".startsWith(prefix)) suggestions.add("hologram");
            return suggestions;
        }

        if (args.length >= 2 && args[0].equalsIgnoreCase("hologram")) {
            return hologramCommand.tabComplete(sender, alias, args);
        }

        return Collections.emptyList();
    }
}