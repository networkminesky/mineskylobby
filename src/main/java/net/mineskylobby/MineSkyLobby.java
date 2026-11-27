package net.mineskylobby;

import net.mineskylobby.commands.MineSkyLobbyCommand;
import net.mineskylobby.events.MiscEvents;
import net.mineskylobby.hologram.HologramSelector;
import net.mineskylobby.hook.MineSkyLobbyExpansion;
import net.mineskylobby.selector.ServerSelector;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class MineSkyLobby extends JavaPlugin {

    private static MineSkyLobby instance;
    private MiscEvents miscEvents;
    private ServerSelector serverSelector;
    private HologramSelector hologramSelector;
    private volatile Location spawnLocation;
    private MineSkyLobbyExpansion papiExpansion;

    public static MineSkyLobby getInstance() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        reloadSpawn();

        getServer().getMessenger().registerOutgoingPluginChannel(this, "minesky:network");

        miscEvents = new MiscEvents(this);
        getServer().getPluginManager().registerEvents(miscEvents, this);

        serverSelector = new ServerSelector(this);
        getServer().getPluginManager().registerEvents(serverSelector, this);
        getServer().getMessenger().registerIncomingPluginChannel(this, "minesky:network", serverSelector);
        serverSelector.startCountTask();

        hologramSelector = new HologramSelector(this);
        getServer().getPluginManager().registerEvents(hologramSelector, this);

        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            papiExpansion = new MineSkyLobbyExpansion(this, serverSelector);
            papiExpansion.register();
            getLogger().info("Expansão do PlaceholderAPI (%mineskylobby_...%) registrada!");
        }

        PluginCommand mainCommand = getCommand("mineskylobby");
        if (mainCommand != null) {
            MineSkyLobbyCommand executor = new MineSkyLobbyCommand(this);
            mainCommand.setExecutor(executor);
            mainCommand.setTabCompleter(executor);
        }

        getLogger().info("MineSkyLobby v" + getPluginMeta().getVersion() + " habilitado!");
    }

    public void reloadPlugin() {
        reloadConfig();
        reloadSpawn();
        if (miscEvents != null) {
            miscEvents.reload();
        }
        if (serverSelector != null) {
            serverSelector.reload();
        }
        if (hologramSelector != null) {
            hologramSelector.reload();
        }
    }

    public HologramSelector getHologramSelector() {
        return hologramSelector;
    }

    public void reloadSpawn() {
        this.spawnLocation = deserializeLocation(getConfig().getString("spawn"));
    }

    public Location getSpawnLocation() {
        return spawnLocation;
    }

    public void setSpawnLocation(Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return;
        }
        this.spawnLocation = loc.clone();
        getConfig().set("spawn", serializeLocation(loc));
        saveConfig();
    }

    public static String serializeLocation(Location l) {
        if (l == null || l.getWorld() == null) return null;
        return l.getWorld().getName() + ','
                + l.getX() + ','
                + l.getY() + ','
                + l.getZ() + ','
                + l.getYaw() + ','
                + l.getPitch();
    }

    public static Location deserializeLocation(String s) {
        if (s == null || s.isBlank()) return null;
        String[] location = s.split(",");
        if (location.length < 6) return null;

        World world = Bukkit.getWorld(location[0].trim());
        if (world == null) return null;

        try {
            return new Location(
                    world,
                    Double.parseDouble(location[1]),
                    Double.parseDouble(location[2]),
                    Double.parseDouble(location[3]),
                    Float.parseFloat(location[4]),
                    Float.parseFloat(location[5])
            );
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    @Override
    public void onDisable() {
        if (serverSelector != null) {
            serverSelector.stopCountTask();
            getServer().getMessenger().unregisterIncomingPluginChannel(this, "minesky:network", serverSelector);
        }
        if (hologramSelector != null) {
            hologramSelector.shutdown();
            hologramSelector = null;
        }

        if (papiExpansion != null) {
            papiExpansion.unregister();
            papiExpansion = null;
        }
        getServer().getMessenger().unregisterOutgoingPluginChannel(this, "minesky:network");
        getLogger().info("MineSkyLobby desabilitado.");
        instance = null;
    }
}
