package dev.theycreeper.partyLib.utils;

import dev.theycreeper.partyLib.PartyLib;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public class ConfigHandler {

    private static ConfigHandler instance;

    private boolean mysql;
    private String ip, name, username, password, serverType;

    public static ConfigHandler getInstance() {
        if (instance == null) instance = new ConfigHandler();
        return instance;
    }

    public void loadConfigValues() {
        PartyLib.getInstance().reloadConfig();
        FileConfiguration config = PartyLib.getInstance().getConfig();
        // general game settings
        // mysql config
        mysql = config.getBoolean("mysql.enabled", false);
        ip = config.getString("mysql.ip");
        name = config.getString("mysql.name");
        username = config.getString("mysql.username");
        password = config.getString("mysql.password");
        serverType = config.getString("server-type");
    }

    public String getIp() {
        return ip;
    }

    public String getName() {
        return name;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public String getServerType() {
        return serverType;
    }

    public boolean isUsingMysql() {
        return mysql;
    }
}
