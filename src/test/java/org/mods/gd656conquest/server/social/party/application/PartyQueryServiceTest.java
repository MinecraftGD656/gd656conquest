package org.mods.gd656conquest.server.social.party.application;

import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.social.party.domain.PartyAggregate;
import org.mods.gd656conquest.server.social.party.domain.PartyLockState;
import org.mods.gd656conquest.server.social.party.domain.PartyRoomActionState;
import org.mods.gd656conquest.server.social.party.domain.PartyStatus;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartyQueryServiceTest {
    @Test
    void describePartyReturnsOrderedMembersAndResolvedNames() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        UUID leaderId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID memberId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        PartyAggregate party = PartyAggregate.restore(
            "party-query",
            leaderId,
            new LinkedHashSet<>(List.of(leaderId, memberId)),
            20L,
            25L,
            3L,
            PartyStatus.IDLE,
            PartyLockState.NONE,
            PartyRoomActionState.NONE
        );
        repository.save(party);
        PartyQueryService service = new PartyQueryService(repository, playerId -> {
            if (leaderId.equals(playerId)) {
                return "Leader";
            }
            if (memberId.equals(playerId)) {
                return "Member";
            }
            return "";
        });

        PartyQueryService.PartyDescription description = service.describeParty("party-query");

        assertEquals("party-query", description.partyId());
        assertEquals(leaderId, description.leaderId());
        assertEquals("Leader", description.leaderName());
        assertEquals(2, description.memberCount());
        assertEquals(2, description.members().size());
        assertEquals("Leader", description.members().get(0).displayName());
        assertEquals("LEADER", description.members().get(0).role().name());
        assertEquals("Member", description.members().get(1).displayName());
        assertEquals("MEMBER", description.members().get(1).role().name());
    }

    @Test
    void findPartyByPlayerAndIdReturnsStoredParty() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        UUID leaderId = UUID.randomUUID();
        PartyAggregate party = PartyAggregate.createNew("party-find", leaderId, 7L);
        repository.save(party);
        PartyQueryService service = new PartyQueryService(repository, UUID::toString);

        assertTrue(service.findPartyById("party-find").isPresent());
        assertTrue(service.findPartyByPlayer(leaderId).isPresent());
    }
}
