package org.mods.gd656conquest.server.room.runtime;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InitialMovementTimelineTest {
    @Test
    void lateJoinDoesNotRestartTheOpeningTimeline() {
        RunningRuntimeState state = new RunningRuntimeState();
        UUID player = UUID.randomUUID();
        state.beginNewMatchInstance(100L);
        state.initializeInitialMovementUnlockTick(900L);
        state.getInitialMovementLockedPlayers().add(player);
        state.getInitialMovementLockLastShownSeconds().put(player, 1);

        assertTrue(state.isInitialMovementLockActive(player, 899L));
        assertFalse(state.isInitialMovementLockActive(player, 900L));
        state.finishInitialMovementLock();
        state.initializeInitialMovementUnlockTick(1900L);

        assertEquals(900L, state.getInitialMovementUnlockTick());
        assertTrue(state.getInitialMovementLockedPlayers().isEmpty());
        assertTrue(state.getInitialMovementLockLastShownSeconds().isEmpty());
        assertFalse(state.isInitialMovementLockActive(1000L));
    }

    @Test
    void newMatchGetsItsOwnOpeningTimeline() {
        RunningRuntimeState state = new RunningRuntimeState();
        state.beginNewMatchInstance(100L);
        state.initializeInitialMovementUnlockTick(900L);
        state.finishInitialMovementLock();

        state.beginNewMatchInstance(2000L);
        state.initializeInitialMovementUnlockTick(2800L);

        assertEquals(2800L, state.getInitialMovementUnlockTick());
    }
}
