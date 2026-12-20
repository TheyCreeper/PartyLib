package dev.theycreeper.partyLib.manager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class PartyRepository {
    @FunctionalInterface
    interface ConnectionProvider {
        Connection get() throws SQLException;
    }

    @FunctionalInterface
    private interface Operation {
        void run(Connection connection) throws SQLException;
    }

    public record StoredParty(UUID id, UUID leader, List<UUID> members) {
        public StoredParty {
            members = List.copyOf(members);
        }
    }

    public record Invitation(UUID partyId, UUID leader) {
    }

    private final ConnectionProvider connections;

    PartyRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public synchronized void init() {
        try (Statement statement = connections.get().createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS party (
                        id VARCHAR(36) NOT NULL PRIMARY KEY,
                        leader_uuid VARCHAR(36) NOT NULL
                    )""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS party_member (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        party_id VARCHAR(36) NOT NULL,
                        FOREIGN KEY (party_id) REFERENCES party(id)
                    )""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS party_invitation (
                        party_id VARCHAR(36) NOT NULL,
                        uuid VARCHAR(36) NOT NULL,
                        PRIMARY KEY (party_id, uuid),
                        FOREIGN KEY (party_id) REFERENCES party(id)
                    )""");
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize party tables", e);
        }
    }

    public synchronized UUID createParty(UUID leader) {
        Objects.requireNonNull(leader, "leader");
        UUID id = UUID.randomUUID();
        transact("create party", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO party (id, leader_uuid) VALUES (?, ?)")) {
                insert.setString(1, id.toString());
                insert.setString(2, leader.toString());
                insert.executeUpdate();
            }
            insertMember(connection, id, leader);
        });
        return id;
    }

    public synchronized void addMember(UUID partyId, UUID player) {
        Objects.requireNonNull(player, "player");
        transact("add party member", connection -> {
            lockParty(connection, partyId);
            insertMember(connection, partyId, player);
        });
    }

    public synchronized void invite(UUID partyId, UUID leader, UUID player) {
        Objects.requireNonNull(leader, "leader");
        Objects.requireNonNull(player, "player");
        transact("invite party member", connection -> {
            lockParty(connection, partyId);
            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO party_invitation (party_id, uuid)
                    SELECT id, ? FROM party
                    WHERE id = ? AND leader_uuid = ? AND leader_uuid <> ?
                    AND NOT EXISTS (SELECT 1 FROM party_member WHERE uuid = ?)
                    """)) {
                insert.setString(1, player.toString());
                insert.setString(2, partyId.toString());
                insert.setString(3, leader.toString());
                insert.setString(4, player.toString());
                insert.setString(5, player.toString());
                if (insert.executeUpdate() != 1) throw new SQLException("Invalid invitation or party leader");
            }
        });
    }

    public synchronized void acceptInvitation(UUID partyId, UUID player) {
        Objects.requireNonNull(player, "player");
        transact("accept party invitation", connection -> {
            lockParty(connection, partyId);
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM party_invitation WHERE party_id = ? AND uuid = ?")) {
                delete.setString(1, partyId.toString());
                delete.setString(2, player.toString());
                if (delete.executeUpdate() != 1) throw new SQLException("Party invitation does not exist");
            }
            insertMember(connection, partyId, player);
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM party_invitation WHERE uuid = ?")) {
                delete.setString(1, player.toString());
                delete.executeUpdate();
            }
        });
    }

    public synchronized void declineInvitation(UUID partyId, UUID player) {
        Objects.requireNonNull(player, "player");
        transact("decline party invitation", connection -> {
            lockParty(connection, partyId);
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM party_invitation WHERE party_id = ? AND uuid = ?")) {
                delete.setString(1, partyId.toString());
                delete.setString(2, player.toString());
                if (delete.executeUpdate() != 1) throw new SQLException("Party invitation does not exist");
            }
        });
    }

    public synchronized void removeInvitations(UUID player) {
        Objects.requireNonNull(player, "player");
        transact("remove party invitations", connection -> {
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM party_invitation WHERE uuid = ?")) {
                delete.setString(1, player.toString());
                delete.executeUpdate();
            }
        });
    }

    public synchronized void removeMember(UUID partyId, UUID player, UUID newLeader) {
        Objects.requireNonNull(player, "player");
        transact("remove party member", connection -> {
            lockParty(connection, partyId);
            UUID leader;
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT leader_uuid FROM party WHERE id = ?")) {
                query.setString(1, partyId.toString());
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) throw new SQLException("Party does not exist: " + partyId);
                    leader = UUID.fromString(row.getString(1));
                }
            }
            if (leader.equals(player) && newLeader != null) {
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE party SET leader_uuid = ?
                        WHERE id = ? AND EXISTS (
                            SELECT 1 FROM party_member WHERE party_id = ? AND uuid = ?
                        )""")) {
                    update.setString(1, newLeader.toString());
                    update.setString(2, partyId.toString());
                    update.setString(3, partyId.toString());
                    update.setString(4, newLeader.toString());
                    if (newLeader.equals(player) || update.executeUpdate() != 1) {
                        throw new SQLException("New leader must be another party member");
                    }
                }
            } else if (!leader.equals(player) && newLeader != null) {
                throw new SQLException("Cannot change leader when removing another member");
            }
            if (leader.equals(player)) deleteInvitations(connection, partyId);
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM party_member WHERE party_id = ? AND uuid = ?")) {
                delete.setString(1, partyId.toString());
                delete.setString(2, player.toString());
                if (delete.executeUpdate() != 1) throw new SQLException("Player is not in this party");
            }
            if (leader.equals(player) && newLeader == null) {
                try (PreparedStatement delete = connection.prepareStatement("""
                        DELETE FROM party WHERE id = ?
                        AND NOT EXISTS (SELECT 1 FROM party_member WHERE party_id = ?)""")) {
                    delete.setString(1, partyId.toString());
                    delete.setString(2, partyId.toString());
                    if (delete.executeUpdate() != 1) throw new SQLException("A remaining party needs a leader");
                }
            }
        });
    }

    public synchronized void disbandParty(UUID partyId) {
        transact("disband party", connection -> {
            lockParty(connection, partyId);
            deleteInvitations(connection, partyId);
            try (PreparedStatement delete = connection.prepareStatement("DELETE FROM party_member WHERE party_id = ?")) {
                delete.setString(1, partyId.toString());
                delete.executeUpdate();
            }
            try (PreparedStatement delete = connection.prepareStatement("DELETE FROM party WHERE id = ?")) {
                delete.setString(1, partyId.toString());
                delete.executeUpdate();
            }
        });
    }

    public synchronized StoredParty findParty(UUID player) {
        Objects.requireNonNull(player, "player");
        try (PreparedStatement query = connections.get().prepareStatement("""
                SELECT p.id, p.leader_uuid, members.uuid
                FROM party p
                JOIN party_member membership ON membership.party_id = p.id
                JOIN party_member members ON members.party_id = p.id
                WHERE membership.uuid = ?
                ORDER BY members.uuid""")) {
            query.setString(1, player.toString());
            try (ResultSet rows = query.executeQuery()) {
                if (!rows.next()) return null;
                UUID id = UUID.fromString(rows.getString(1));
                UUID leader = UUID.fromString(rows.getString(2));
                List<UUID> members = new ArrayList<>();
                do {
                    members.add(UUID.fromString(rows.getString(3)));
                } while (rows.next());
                return new StoredParty(id, leader, members);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to find party", e);
        }
    }

    public synchronized List<Invitation> findInvitations(UUID player) {
        Objects.requireNonNull(player, "player");
        try (PreparedStatement query = connections.get().prepareStatement("""
                SELECT p.id, p.leader_uuid FROM party p
                JOIN party_invitation i ON i.party_id = p.id WHERE i.uuid = ?
                """)) {
            query.setString(1, player.toString());
            try (ResultSet rows = query.executeQuery()) {
                List<Invitation> invitations = new ArrayList<>();
                while (rows.next()) {
                    invitations.add(new Invitation(UUID.fromString(rows.getString(1)),
                            UUID.fromString(rows.getString(2))));
                }
                return List.copyOf(invitations);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to find party invitations", e);
        }
    }

    private void insertMember(Connection connection, UUID partyId, UUID player) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO party_member (uuid, party_id) VALUES (?, ?)")) {
            insert.setString(1, player.toString());
            insert.setString(2, partyId.toString());
            insert.executeUpdate();
        }
    }

    private void deleteInvitations(Connection connection, UUID partyId) throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement("DELETE FROM party_invitation WHERE party_id = ?")) {
            delete.setString(1, partyId.toString());
            delete.executeUpdate();
        }
    }

    private void lockParty(Connection connection, UUID partyId) throws SQLException {
        Objects.requireNonNull(partyId, "partyId");
        if (connection.getMetaData().getDatabaseProductName().equalsIgnoreCase("SQLite")) {
            try (PreparedStatement lock = connection.prepareStatement("UPDATE party SET id = id WHERE id = ?")) {
                lock.setString(1, partyId.toString());
                if (lock.executeUpdate() != 1) throw new SQLException("Party does not exist: " + partyId);
            }
        } else {
            try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM party WHERE id = ? FOR UPDATE")) {
                lock.setString(1, partyId.toString());
                try (ResultSet row = lock.executeQuery()) {
                    if (!row.next()) throw new SQLException("Party does not exist: " + partyId);
                }
            }
        }
    }

    private void transact(String description, Operation operation) {
        try {
            Connection connection = connections.get();
            boolean autoCommit = connection.getAutoCommit();
            Savepoint savepoint = null;
            if (autoCommit) connection.setAutoCommit(false);
            else savepoint = connection.setSavepoint();
            try {
                operation.run(connection);
                if (autoCommit) connection.commit();
                else connection.releaseSavepoint(savepoint);
            } catch (SQLException | RuntimeException e) {
                try {
                    if (autoCommit) connection.rollback();
                    else connection.rollback(savepoint);
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            } finally {
                if (autoCommit) connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to " + description, e);
        }
    }
}
