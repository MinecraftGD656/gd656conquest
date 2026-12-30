package org.mods.gd656conquest.server.social.party.application;

import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.social.party.domain.PartyAggregate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartyMembershipServiceTest {
    @Test
    void createPartyCreatesSingleLeaderIdleParty() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        PartyMembershipService service = new PartyMembershipService(repository, () -> 42L);
        UUID leaderId = UUID.randomUUID();

        PartyAggregate party = service.createParty(leaderId);

        assertEquals(leaderId, party.leaderId());
        assertEquals(1, party.memberCount());
        assertTrue(party.isMember(leaderId));
        assertEquals(42L, party.createdTick());
        assertEquals(42L, party.updatedTick());
        assertEquals(1L, party.version());
        assertEquals("IDLE", party.status().name());
        assertEquals("NONE", party.lockState().name());
        assertTrue(repository.findByPlayerId(leaderId).isPresent());
    }

    @Test
    void leavingAsMemberOnlyRemovesThatMember() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        PartyMembershipService service = new PartyMembershipService(repository, () -> 99L);
        UUID leaderId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        PartyAggregate initial = PartyAggregate.restore(
            "party-alpha",
            leaderId,
            new java.util.LinkedHashSet<>(java.util.List.of(leaderId, memberId)),
            10L,
            10L,
            1L,
            org.mods.gd656conquest.server.social.party.domain.PartyStatus.IDLE,
            org.mods.gd656conquest.server.social.party.domain.PartyLockState.NONE,
            org.mods.gd656conquest.server.social.party.domain.PartyRoomActionState.NONE
        );
        repository.save(initial);

        PartyMembershipService.LeavePartyResult result = service.leaveParty(memberId);
        PartyAggregate updated = repository.findByPartyId("party-alpha").orElseThrow();

        assertFalse(result.disbanded());
        assertEquals("party-alpha", result.partyId());
        assertEquals(1, updated.memberCount());
        assertTrue(updated.isMember(leaderId));
        assertFalse(updated.isMember(memberId));
        assertEquals(99L, updated.updatedTick());
        assertEquals(2L, updated.version());
    }

    @Test
    void leavingAsLeaderDisbandsParty() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        PartyMembershipService service = new PartyMembershipService(repository, () -> 123L);
        UUID leaderId = UUID.randomUUID();
        PartyAggregate initial = PartyAggregate.createNew("party-leader", leaderId, 5L);
        repository.save(initial);

        PartyMembershipService.LeavePartyResult result = service.leaveParty(leaderId);

        assertTrue(result.disbanded());
        assertTrue(repository.findByPartyId("party-leader").isEmpty());
        assertTrue(repository.findByPlayerId(leaderId).isEmpty());
    }
}
