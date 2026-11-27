package net.mineskylobby.commands;

import net.kyori.adventure.text.minimessage.MiniMessage;
import net.mineskylobby.MineSkyLobby;
import net.mineskylobby.hologram.HologramAnimation;
import net.mineskylobby.hologram.HologramDefinition;
import net.mineskylobby.hologram.HologramSelector;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class HologramCommand {

    private final MineSkyLobby plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    public HologramCommand(MineSkyLobby plugin) {
        this.plugin = plugin;
    }

    public boolean handle(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            sendUsage(sender, label);
            return true;
        }

        HologramSelector selector = plugin.getHologramSelector();
        if (selector == null) {
            sender.sendMessage(miniMessage.deserialize("<red>O sistema de hologramas nao esta carregado."));
            return true;
        }

        String sub = args[1].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "reload" -> {
                selector.reload();
                sender.sendMessage(miniMessage.deserialize(
                        "<#b3ffae><bold>MineSkyLobby</bold></#b3ffae> <dark_gray>|</dark_gray> <gray>Hologramas recarregados do arquivo!</gray>"
                ));
                return true;
            }

            case "list" -> {
                var ids = selector.getHologramIds();
                if (ids.isEmpty()) {
                    sender.sendMessage(miniMessage.deserialize("<gray>Nenhum holograma configurado."));
                } else {
                    sender.sendMessage(miniMessage.deserialize(
                            "<#b3ffae><bold>Hologramas</bold></#b3ffae> <dark_gray>(<white>" + ids.size() + "</white>)</dark_gray>"
                    ));
                    for (String id : ids) {
                        HologramDefinition def = selector.getDefinition(id);
                        String type = def.type().name().toLowerCase(Locale.ROOT);
                        String anim = def.animation().name().toLowerCase(Locale.ROOT);
                        sender.sendMessage(miniMessage.deserialize(
                                "<gray>- <white>" + id + "</white> <dark_gray>|</dark_gray> "
                                        + type + " <dark_gray>|</dark_gray> "
                                        + def.material().name() + " <dark_gray>|</dark_gray> "
                                        + anim
                        ));
                    }
                }
                return true;
            }

            case "create" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(miniMessage.deserialize("<red>Apenas jogadores podem criar hologramas."));
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage(miniMessage.deserialize("<yellow>Uso: /" + label + " hologram create <id> [item|block] [material]</yellow>"));
                    return true;
                }

                String id = args[2];
                HologramDefinition.DisplayType type = HologramDefinition.DisplayType.ITEM;
                if (args.length >= 4) {
                    type = HologramDefinition.DisplayType.fromString(args[3]);
                }

                Material material = Material.STONE;
                if (args.length >= 5) {
                    Material parsed = Material.matchMaterial(args[4]);
                    if (parsed != null) {
                        material = parsed;
                    }
                } else if (type == HologramDefinition.DisplayType.BLOCK) {
                    material = Material.GRASS_BLOCK;
                } else {
                    material = Material.DIAMOND;
                }

                if (!selector.createHologram(id, type, material, player.getLocation())) {
                    sender.sendMessage(miniMessage.deserialize("<red>Ja existe um holograma com o id '<white>" + id + "</white>'."));
                    return true;
                }

                sender.sendMessage(miniMessage.deserialize(
                        "<#b3ffae><bold>MineSkyLobby</bold></#b3ffae> <dark_gray>|</dark_gray> <gray>Holograma <white>"
                                + id.toLowerCase(Locale.ROOT) + "</white> criado na sua posicao!</gray>"
                ));
                return true;
            }

            case "delete", "remove" -> {
                if (args.length < 3) {
                    sender.sendMessage(miniMessage.deserialize("<yellow>Uso: /" + label + " hologram delete <id></yellow>"));
                    return true;
                }

                String id = args[2];
                if (!selector.deleteHologram(id)) {
                    sender.sendMessage(miniMessage.deserialize("<red>Holograma '<white>" + id + "</white>' nao encontrado."));
                    return true;
                }

                sender.sendMessage(miniMessage.deserialize(
                        "<#b3ffae><bold>MineSkyLobby</bold></#b3ffae> <dark_gray>|</dark_gray> <gray>Holograma <white>"
                                + id.toLowerCase(Locale.ROOT) + "</white> removido!</gray>"
                ));
                return true;
            }

            case "tp", "teleport" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(miniMessage.deserialize("<red>Apenas jogadores podem se teleportar."));
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage(miniMessage.deserialize("<yellow>Uso: /" + label + " hologram tp <id></yellow>"));
                    return true;
                }

                HologramDefinition def = selector.getDefinition(args[2]);
                if (def == null) {
                    sender.sendMessage(miniMessage.deserialize("<red>Holograma nao encontrado."));
                    return true;
                }

                player.teleportAsync(def.location());
                sender.sendMessage(miniMessage.deserialize("<gray>Teleportado para o holograma <white>" + def.id() + "</white>.</gray>"));
                return true;
            }

            case "setpos", "setlocation" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(miniMessage.deserialize("<red>Apenas jogadores podem definir posicao."));
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage(miniMessage.deserialize("<yellow>Uso: /" + label + " hologram setpos <id></yellow>"));
                    return true;
                }

                HologramDefinition def = selector.getDefinition(args[2]);
                if (def == null) {
                    sender.sendMessage(miniMessage.deserialize("<red>Holograma nao encontrado."));
                    return true;
                }

                Location loc = player.getLocation();
                selector.updateDefinition(def.withLocation(loc));
                sender.sendMessage(miniMessage.deserialize("<gray>Posicao do holograma <white>" + def.id() + "</white> atualizada!</gray>"));
                return true;
            }

            case "setrotation", "setrot" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(miniMessage.deserialize("<red>Apenas jogadores podem definir rotacao."));
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage(miniMessage.deserialize("<yellow>Uso: /" + label + " hologram setrotation <id></yellow>"));
                    return true;
                }

                HologramDefinition def = selector.getDefinition(args[2]);
                if (def == null) {
                    sender.sendMessage(miniMessage.deserialize("<red>Holograma nao encontrado."));
                    return true;
                }

                float yaw = player.getLocation().getYaw();
                float pitch = player.getLocation().getPitch();
                selector.updateDefinition(def.withRotation(yaw, pitch));
                sender.sendMessage(miniMessage.deserialize(
                        "<gray>Rotacao do holograma <white>" + def.id() + "</white> definida para "
                                + "<white>yaw=" + String.format(Locale.US, "%.1f", yaw)
                                + "</white>, <white>pitch=" + String.format(Locale.US, "%.1f", pitch) + "</white></gray>"
                ));
                return true;
            }

            case "edit", "set" -> {
                if (args.length < 5) {
                    sender.sendMessage(miniMessage.deserialize(
                            "<yellow>Uso: /" + label + " hologram edit <id> <propriedade> <valor></yellow>"
                    ));
                    sender.sendMessage(miniMessage.deserialize(
                            "<gray>Propriedades: tipo, material, yaw, pitch, rotacao, display-scale, display-offset, "
                                    + "interaction-scale, interaction-offset, animation, animation-speed, "
                                    + "interpolation-delay, interpolation-duration, teleport-duration, "
                                    + "left-command, right-command</gray>"
                    ));
                    return true;
                }

                String id = args[2];
                HologramDefinition def = selector.getDefinition(id);
                if (def == null) {
                    sender.sendMessage(miniMessage.deserialize("<red>Holograma nao encontrado."));
                    return true;
                }

                String property = args[3].toLowerCase(Locale.ROOT);
                String value = String.join(" ", java.util.Arrays.copyOfRange(args, 4, args.length));

                HologramDefinition updated = applyEdit(def, property, value);
                if (updated == null) {
                    sender.sendMessage(miniMessage.deserialize("<red>Propriedade ou valor invalido."));
                    return true;
                }

                selector.updateDefinition(updated);
                sender.sendMessage(miniMessage.deserialize(
                        "<#b3ffae><bold>MineSkyLobby</bold></#b3ffae> <dark_gray>|</dark_gray> <gray>"
                                + "Holograma <white>" + def.id() + "</white>: <white>" + property
                                + "</white> -> <white>" + value + "</white></gray>"
                ));
                return true;
            }

            default -> {
                sendUsage(sender, label);
                return true;
            }
        }
    }

    private HologramDefinition applyEdit(HologramDefinition def, String property, String value) {
        return switch (property) {
            case "type", "tipo" -> def.withType(HologramDefinition.DisplayType.fromString(value));

            case "material", "item", "block" -> {
                Material mat = Material.matchMaterial(value);
                yield mat != null ? def.withMaterial(mat) : null;
            }

            case "display-scale", "scale" -> {
                Vector3f scale = parseVector3(value, 1f);
                yield scale != null ? def.withDisplayScale(scale) : null;
            }

            case "display-offset", "offset-display", "height", "altura" -> {
                Vector3f offset = parseVector3(value, 0f);
                yield offset != null ? def.withDisplayOffset(offset) : null;
            }

            case "interaction-scale", "interaction-size" -> {
                String[] parts = value.split(",");
                if (parts.length < 1) {
                    yield null;
                }
                float w = parseFloat(parts[0], 1f);
                float h = parts.length > 1 ? parseFloat(parts[1], w) : w;
                yield def.withInteractionScale(w, h);
            }

            case "interaction-offset", "offset" -> {
                Vector3f offset = parseVector3(value, 0f);
                yield offset != null ? def.withInteractionOffset(offset) : null;
            }

            case "animation", "animacao" -> {
                HologramAnimation anim = HologramAnimation.fromString(value);
                yield def.withAnimation(anim, def.animationSpeed());
            }

            case "animation-speed", "speed", "velocidade" -> {
                float speed = parseFloat(value, 1f);
                yield def.withAnimation(def.animation(), speed);
            }

            case "yaw" -> def.withYaw(parseFloat(value, def.displayYaw()));

            case "pitch" -> def.withPitch(parseFloat(value, def.displayPitch()));

            case "rotation", "rotacao", "rot" -> {
                String[] parts = value.split(",");
                if (parts.length < 2) {
                    yield null;
                }
                float yaw = parseFloat(parts[0], def.displayYaw());
                float pitch = parseFloat(parts[1], def.displayPitch());
                yield def.withRotation(yaw, pitch);
            }

            case "interpolation-delay", "interp-delay", "delay" ->
                    def.withInterpolation(parseInt(value, def.interpolationDelay()), def.interpolationDuration());

            case "interpolation-duration", "interp-duration", "interp" ->
                    def.withInterpolation(def.interpolationDelay(), parseInt(value, def.interpolationDuration()));

            case "teleport-duration", "teleport" ->
                    def.withTeleportDuration(parseInt(value, def.teleportDuration()));

            case "left-command", "left", "comando-esquerdo" ->
                    def.withLeftCommands(HologramSelector.parseCommandList(value));

            case "right-command", "right", "comando-direito" ->
                    def.withRightCommands(HologramSelector.parseCommandList(value));

            default -> null;
        };
    }

    public List<String> tabComplete(CommandSender sender, String label, String[] args) {
        HologramSelector selector = plugin.getHologramSelector();
        if (selector == null) {
            return List.of();
        }

        if (args.length == 2) {
            return filter(List.of("reload", "list", "create", "delete", "edit", "setpos", "setrotation", "tp"), args[1]);
        }

        String sub = args[1].toLowerCase(Locale.ROOT);

        if (args.length == 3) {
            return switch (sub) {
                case "delete", "remove", "edit", "set", "setpos", "setlocation", "setrotation", "setrot", "tp", "teleport" ->
                        filter(new ArrayList<>(selector.getHologramIds()), args[2]);
                case "create" -> List.of();
                default -> List.of();
            };
        }

        if (args.length == 4 && "create".equals(sub)) {
            return filter(List.of("item", "block"), args[3]);
        }

        if (args.length == 5 && "create".equals(sub)) {
            return List.of();
        }

        if (args.length == 4 && ("edit".equals(sub) || "set".equals(sub))) {
            return filter(List.of(
                    "tipo", "material", "yaw", "pitch", "rotacao", "display-scale", "display-offset", "interaction-scale",
                    "interaction-offset", "animation", "animation-speed",
                    "interpolation-delay", "interpolation-duration", "teleport-duration",
                    "left-command", "right-command"
            ), args[3]);
        }

        if (args.length == 5 && ("edit".equals(sub) || "set".equals(sub))) {
            String prop = args[3].toLowerCase(Locale.ROOT);
            if ("animation".equals(prop) || "animacao".equals(prop)) {
                return filter(HologramSelector.animationSuggestions(), args[4]);
            }
            if ("tipo".equals(prop) || "type".equals(prop)) {
                return filter(List.of("item", "block"), args[4]);
            }
        }

        return List.of();
    }

    private void sendUsage(CommandSender sender, String label) {
        sender.sendMessage(miniMessage.deserialize("<yellow>Comandos de holograma:</yellow>"));
        sender.sendMessage(miniMessage.deserialize("<gray>/" + label + " hologram reload</gray>"));
        sender.sendMessage(miniMessage.deserialize("<gray>/" + label + " hologram list</gray>"));
        sender.sendMessage(miniMessage.deserialize("<gray>/" + label + " hologram create <id> [item|block] [material]</gray>"));
        sender.sendMessage(miniMessage.deserialize("<gray>/" + label + " hologram delete <id></gray>"));
        sender.sendMessage(miniMessage.deserialize("<gray>/" + label + " hologram setpos <id></gray>"));
        sender.sendMessage(miniMessage.deserialize("<gray>/" + label + " hologram setrotation <id></gray>"));
        sender.sendMessage(miniMessage.deserialize("<gray>/" + label + " hologram edit <id> <propriedade> <valor></gray>"));
        sender.sendMessage(miniMessage.deserialize("<gray>/" + label + " hologram tp <id></gray>"));
    }

    private static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return options.stream()
                .filter(s -> s.toLowerCase(Locale.ROOT).startsWith(lower))
                .collect(Collectors.toList());
    }

    private static Vector3f parseVector3(String raw, float uniformDefault) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length == 1) {
            float v = parseFloat(parts[0], uniformDefault);
            return new Vector3f(v, v, v);
        }
        float x = parseFloat(parts[0], uniformDefault);
        float y = parts.length > 1 ? parseFloat(parts[1], uniformDefault) : uniformDefault;
        float z = parts.length > 2 ? parseFloat(parts[2], uniformDefault) : uniformDefault;
        return new Vector3f(x, y, z);
    }

    private static float parseFloat(String raw, float fallback) {
        try {
            return Float.parseFloat(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}