package dev.theycreeper.partyLib.manager;

import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Set;
import java.util.UUID;

class PartyRepositoryTest {
    @Test
    void managesPartiesAndRollsBackFailures() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
            }
            PartyRepository repository = new PartyRepository(() -> connection);
            repository.init();
            repository.init();

            UUID leader = UUID.randomUUID();
            UUID member = UUID.randomUUID();
            UUID other = UUID.randomUUID();
            UUID invitee = UUID.randomUUID();
            UUID party = repository.createParty(leader);
            check(repository.findParty(leader).members().equals(java.util.List.of(leader)));
            repository.invite(party, leader, member);
            check(repository.findInvitations(member).equals(java.util.List.of(
                    new PartyRepository.Invitation(party, leader))));
            repository.acceptInvitation(party, member);
            check(repository.findInvitations(member).isEmpty());
            check(Set.copyOf(repository.findParty(member).members()).equals(Set.of(leader, member)));

            UUID otherParty = repository.createParty(other);
            expectFailure(() -> repository.addMember(otherParty, member));
            check(repository.findParty(member).id().equals(party));
            expectFailure(() -> repository.removeMember(party, leader, null));
            check(repository.findParty(leader).leader().equals(leader));
            repository.invite(party, leader, invitee);
            repository.removeMember(party, leader, member);
            check(repository.findParty(leader) == null);
            check(repository.findParty(member).leader().equals(member));
            check(repository.findInvitations(invitee).isEmpty());
            repository.removeMember(party, member, null);
            check(repository.findParty(member) == null);

            repository.invite(otherParty, other, leader);
            expectFailure(() -> repository.acceptInvitation(otherParty, member));
            check(repository.findInvitations(leader).size() == 1);
            repository.addMember(otherParty, leader);
            expectFailure(() -> repository.acceptInvitation(otherParty, leader));
            check(repository.findInvitations(leader).size() == 1);
            repository.disbandParty(otherParty);
            check(repository.findInvitations(leader).isEmpty());
            check(repository.findParty(other) == null);

            connection.setAutoCommit(false);
            UUID uncommitted = repository.createParty(leader);
            check(repository.findParty(leader).id().equals(uncommitted));
            connection.rollback();
            check(repository.findParty(leader) == null);
        }
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static void expectFailure(Runnable action) {
        try {
            action.run();
        } catch (IllegalStateException expected) {
            return;
        }
        throw new AssertionError("Expected operation to fail");
    }
}
