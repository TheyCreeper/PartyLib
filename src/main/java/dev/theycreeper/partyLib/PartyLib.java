package dev.theycreeper.partyLib;

import dev.theycreeper.partyLib.commands.MakePartyCommand;
import dev.theycreeper.partyLib.commands.PartyCommand;
import dev.theycreeper.partyLib.manager.PartyManager;
import dev.theycreeper.partyLib.manager.PartyRepository;
import dev.theycreeper.partyLib.manager.SQLHandler;
import dev.theycreeper.partyLib.utils.ConfigHandler;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;
import java.sql.SQLException;
import java.util.logging.Level;

public final class PartyLib extends JavaPlugin {
    private static PartyLib instance;
    private PartyManager partyManager;


    public static PartyLib getInstance() {
        return instance;
    }
    @Override
    public void onEnable() {
        // Plugin startup logic
        instance = this;
        saveDefaultConfig();
        handleConfig();
        PartyRepository repository = SQLHandler.getInstance().parties();
        partyManager = new PartyManager(repository);
        registerCommands();
        getServer().getPluginManager().registerEvents(partyManager, this);
    }

    @Override
    public void onDisable() {
        try {
            SQLHandler.getInstance().close();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to close the database connection", e);
        }
    }

    private void handleConfig() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        ConfigHandler.getInstance().loadConfigValues();
    }

    private void registerCommands() {
        Objects.requireNonNull(this.getCommand("party")).setExecutor(new PartyCommand(partyManager));
        Objects.requireNonNull(this.getCommand("testparty")).setExecutor(new MakePartyCommand());
    }
}
