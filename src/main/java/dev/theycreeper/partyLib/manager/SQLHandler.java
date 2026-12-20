package dev.theycreeper.partyLib.manager;

import dev.theycreeper.partyLib.PartyLib;
import dev.theycreeper.partyLib.utils.ConfigHandler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class SQLHandler {
    private static SQLHandler instance;

    private Connection connection;
    private final PartyRepository parties = new PartyRepository(this::getConnection);

    private SQLHandler() {
    }

    public static SQLHandler getInstance() {
        if (instance == null) instance = new SQLHandler();
        return instance;
    }

    public PartyRepository parties() {
        return parties;
    }

    public void init() {
        parties.init();
    }

    public void close() throws SQLException {
        if (connection != null && !connection.isClosed()) connection.close();
    }

    private Connection getConnection() throws SQLException {
        if (connection == null || connection.isClosed() || !connection.isValid(2)) {
            connection = openConnection();
        }
        return connection;
    }

    private Connection openConnection() throws SQLException {
        if (ConfigHandler.getInstance().isUsingMysql()) {
            return DriverManager.getConnection(
                    "jdbc:mysql://" + ConfigHandler.getInstance().getIp() + "/" + ConfigHandler.getInstance().getName(),
                    ConfigHandler.getInstance().getUsername(), ConfigHandler.getInstance().getPassword());
        }

        Path dataFolder = PartyLib.getInstance().getDataFolder().toPath();
        try {
            Files.createDirectories(dataFolder);
        } catch (IOException e) {
            throw new SQLException("Failed to create the plugin data folder", e);
        }
        return DriverManager.getConnection("jdbc:sqlite:" + dataFolder.resolve("parties.db"));
    }
}
