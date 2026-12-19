package dev.theycreeper.partyLib;

import dev.theycreeper.partyLib.commands.MakePartyCommand;
import dev.theycreeper.partyLib.commands.PartyCommand;
import dev.theycreeper.partyLib.manager.PartyManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;

public final class PartyLib extends JavaPlugin {
    private static PartyLib instance;
    private PartyManager partyManager;


    public static PartyLib getInstance() {
        return instance;
    }
    @Override
    public void onEnable() {
        instance = this;
        registerCommands();
        partyManager = new PartyManager();
        getServer().getPluginManager().registerEvents(partyManager, this);
        // Plugin startup logic
    }

    @Override
    public void onDisable() {
        // Plugin shutdown logic
    }

    private void registerCommands() {
        Objects.requireNonNull(this.getCommand("party")).setExecutor(new PartyCommand(partyManager));
        Objects.requireNonNull(this.getCommand("testparty")).setExecutor(new MakePartyCommand());
    }
}
