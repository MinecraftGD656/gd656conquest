package org.mods.gd656conquest.server.social.party.application;

import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.social.party.domain.PartyAggregate;
import org.mods.gd656conquest.server.social.party.domain.PartyError;
import org.mods.gd656conquest.server.social.party.domain.PartyLockState;
import org.mods.gd656conquest.server.social.party.domain.PartyRequest;
import org.mods.gd656conquest.server.social.party.domain.PartyRequestType;
import org.mods.gd656conquest.server.social.party.domain.PartyRoomActionState;
import org.mods.gd656conquest.server.social.party.domain.PartyStatus;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartyInviteServiceTest {
    @Test
    void createInviteGeneratesStableRequestIdAndListsPendingForTarget() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(10L);
        PartyInviteService service = new PartyInviteService(repository, tick::get, 200L);
        UUID leaderId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        PartyAggregate party = PartyAggregate.createNew("party-invite", leaderId, tick.get());
        repository.save(party);

        PartyRequest first = service.createInvite(leaderId, targetId);
        PartyRequest second = service.createInvite(leaderId, UUID.randomUUID());

        assertNotEquals(first.requestId(), second.requestId());
        assertEquals(PartyRequestType.INVITE, first.type());
        assertEquals("party-invite", first.partyId());
        assertEquals(1, service.listPendingRequestsForPlayer(targetId).size());
    }

    @Test
    void acceptInviteAddsTargetPlayerIntoParty() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(30L);
        PartyInviteService service = new PartyInviteService(repository, tick::get, 200L);
        UUID leaderId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        repository.save(PartyAggregate.createNew("party-accept-invite", leaderId, tick.get()));

        PartyRequest request = service.createInvite(leaderId, targetId);
        tick.set(45L);
        service.acceptRequest(targetId, request.requestId());

        PartyAggregate updated = repository.findByPartyId("party-accept-invite").orElseThrow();
        assertTrue(updated.isMember(targetId));
        assertEquals(2, updated.memberCount());
        assertEquals(2L, updated.version());
    }

    @Test
    void acceptJoinApplicationAddsApplicantIntoParty() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(50L);
        PartyInviteService service = new PartyInviteService(repository, tick::get, 200L);
        UUID leaderId = UUID.randomUUID();
        UUID applicantId = UUID.randomUUID();
        repository.save(PartyAggregate.createNew("party-join-apply", leaderId, tick.get()));

        PartyRequest request = service.createJoinApplication(applicantId, "party-join-apply");
        tick.set(70L);
        service.acceptRequest(leaderId, request.requestId());

        PartyAggregate updated = repository.findByPartyId("party-join-apply").orElseThrow();
        assertTrue(updated.isMember(applicantId));
        assertEquals(2, updated.memberCount());
    }

    @Test
    void staleInviteCannotBeAcceptedAfterLeaderChanges() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(90L);
        PartyInviteService service = new PartyInviteService(repository, tick::get, 200L);
        PartyLeaderTransferService transferService = new PartyLeaderTransferService(repository, tick::get);
        UUID oldLeaderId = UUID.randomUUID();
        UUID newLeaderId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        repository.save(PartyAggregate.restore(
            "party-stale-invite",
            oldLeaderId,
            new LinkedHashSet<>(List.of(oldLeaderId, newLeaderId)),
            10L,
            10L,
            1L,
            PartyStatus.IDLE,
            PartyLockState.NONE,
            PartyRoomActionState.NONE
        ));
        PartyRequest request = service.createInvite(oldLeaderId, targetId);
        transferService.transferLeader(oldLeaderId, newLeaderId);

        PartyError error = assertThrows(PartyError.class, () -> service.acceptRequest(targetId, request.requestId()));

        assertEquals("该请求已过期", error.getMessage());
        assertTrue(service.listPendingRequestsForPlayer(targetId).isEmpty());
        assertTrue(repository.findByPlayerId(targetId).isEmpty());
    }

    @Test
    void transferredLeaderMakesOldInviteDisappearFromPendingList() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(95L);
        PartyInviteService service = new PartyInviteService(repository, tick::get, 200L);
        PartyLeaderTransferService transferService = new PartyLeaderTransferService(repository, tick::get);
        UUID oldLeaderId = UUID.randomUUID();
        UUID newLeaderId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        repository.save(PartyAggregate.restore(
            "party-transfer-pending",
            oldLeaderId,
            new LinkedHashSet<>(List.of(oldLeaderId, newLeaderId)),
            10L,
            10L,
            1L,
            PartyStatus.IDLE,
            PartyLockState.NONE,
            PartyRoomActionState.NONE
        ));
        service.createInvite(oldLeaderId, targetId);

        transferService.transferLeader(oldLeaderId, newLeaderId);

        assertTrue(service.listPendingRequestsForPlayer(targetId).isEmpty());
    }

    @Test
    void expireRequestsMarksTimedOutRequestsUnavailable() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(100L);
        PartyInviteService service = new PartyInviteService(repository, tick::get, 5L);
        UUID leaderId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        repository.save(PartyAggregate.createNew("party-expire", leaderId, tick.get()));
        PartyRequest request = service.createInvite(leaderId, targetId);

        tick.set(106L);
        int expiredCount = service.expireRequests();
        PartyError error = assertThrows(PartyError.class, () -> service.acceptRequest(targetId, request.requestId()));

        assertEquals(1, expiredCount);
        assertEquals("该请求已过期", error.getMessage());
    }

    @Test
    void membershipLockBlocksCreatingInvite() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(110L);
        PartyInviteService service = new PartyInviteService(repository, tick::get, 50L);
        UUID leaderId = UUID.randomUUID();
        PartyAggregate party = PartyAggregate.createNew("party-lock-invite", leaderId, tick.get());
        party.lockMembership(tick.get());
        repository.save(party);

        PartyError error = assertThrows(PartyError.class, () -> service.createInvite(leaderId, UUID.randomUUID()));

        assertEquals("当前队伍成员结构已锁定，暂时不能修改", error.getMessage());
    }

    @Test
    void roomTransitionLockBlocksAcceptingInvite() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(120L);
        PartyInviteService service = new PartyInviteService(repository, tick::get, 50L);
        UUID leaderId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        PartyAggregate party = PartyAggregate.createNew("party-lock-accept", leaderId, tick.get());
        repository.save(party);
        PartyRequest request = service.createInvite(leaderId, targetId);
        party.lockRoomTransition(tick.get() + 1L);
        repository.save(party);

        PartyError error = assertThrows(PartyError.class, () -> service.acceptRequest(targetId, request.requestId()));

        assertEquals("当前队伍成员结构已锁定，暂时不能修改", error.getMessage());
    }

    @Test
    void fullPartyCannotCreateNewInvite() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(130L);
        PartyInviteService service = new PartyInviteService(repository, tick::get, 50L);
        UUID leaderId = UUID.randomUUID();
        UUID member2 = UUID.randomUUID();
        UUID member3 = UUID.randomUUID();
        UUID member4 = UUID.randomUUID();
        repository.save(PartyAggregate.restore(
            "party-full-invite",
            leaderId,
            new LinkedHashSet<>(List.of(leaderId, member2, member3, member4)),
            10L,
            10L,
            1L,
            PartyStatus.IDLE,
            PartyLockState.NONE,
            PartyRoomActionState.NONE
        ));

        PartyError error = assertThrows(PartyError.class, () -> service.createInvite(leaderId, UUID.randomUUID()));

        assertEquals("当前队伍人数已达上限 4 人", error.getMessage());
    }

    @Test
    void acceptInviteFailsWhenPartyBecomesFullBeforeConfirmation() {
        InMemoryTestPartyRepository repository = new InMemoryTestPartyRepository();
        AtomicLong tick = new AtomicLong(140L);
        PartyInviteService service = new PartyInviteService(repository, tick::get, 50L);
        UUID leaderId = UUID.randomUUID();
        UUID member2 = UUID.randomUUID();
        UUID member3 = UUID.randomUUID();
        UUID member4 = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        repository.save(PartyAggregate.restore(
            "party-fill-before-accept",
            leaderId,
            new LinkedHashSet<>(List.of(leaderId, member2, member3)),
            10L,
            10L,
            1L,
            PartyStatus.IDLE,
            PartyLockState.NONE,
            PartyRoomActionState.NONE
        ));
        PartyRequest request = service.createInvite(leaderId, targetId);
        repository.save(PartyAggregate.restore(
            "party-fill-before-accept",
            leaderId,
            new LinkedHashSet<>(List.of(leaderId, member2, member3, member4)),
            10L,
            20L,
            2L,
            PartyStatus.IDLE,
            PartyLockState.NONE,
            PartyRoomActionState.NONE
        ));

        PartyError error = assertThrows(PartyError.class, () -> service.acceptRequest(targetId, request.requestId()));

        assertEquals("当前队伍人数已达上限 4 人", error.getMessage());
    }
}
