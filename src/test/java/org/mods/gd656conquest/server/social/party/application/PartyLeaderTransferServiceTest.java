package org.mods.gd656conquest.server.social.party.application;

import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.social.party.domain.PartyAggregate;
import org.mods.gd656conquest.server.social.party.domain.PartyError;
import org.mods.gd656conquest.server.social.party.domain.PartyLockState;
import org.mods.gd656conquest.server.social.party.domain.PartyRoomActionState;
import org.mods.gd656conquest.server.social.party.domain.PartyStatus;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartyLeaderTransferServiceTest {
    @Test
    void transferLeaderChangesLeaderAndUpdatesVersion() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(200L);
        PartyLeaderTransferService service = new PartyLeaderTransferService(repository, tick::get);
        UUID leaderId = UUID.randomUUID();
        UUID nextLeaderId = UUID.randomUUID();
        repository.save(PartyAggregate.restore(
            "party-transfer",
            leaderId,
            new LinkedHashSet<>(List.of(leaderId, nextLeaderId)),
            10L,
            20L,
            1L,
            PartyStatus.IDLE,
            PartyLockState.NONE,
            PartyRoomActionState.NONE
        ));

        PartyAggregate updated = service.transferLeader(leaderId, nextLeaderId);

        assertEquals(nextLeaderId, updated.leaderId());
        assertTrue(updated.isLeader(nextLeaderId));
        assertEquals(200L, updated.updatedTick());
        assertEquals(2L, updated.version());
    }

    @Test
    void validateTransferTargetRejectsNonMember() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        PartyLeaderTransferService service = new PartyLeaderTransferService(repository, () -> 1L);
        UUID leaderId = UUID.randomUUID();
        UUID outsiderId = UUID.randomUUID();
        PartyAggregate party = PartyAggregate.createNew("party-transfer-validate", leaderId, 1L);

        PartyError error = assertThrows(PartyError.class, () -> service.validateTransferTarget(party, outsiderId));

        assertEquals("只能把队长转移给当前队伍中的成员", error.getMessage());
    }
}
