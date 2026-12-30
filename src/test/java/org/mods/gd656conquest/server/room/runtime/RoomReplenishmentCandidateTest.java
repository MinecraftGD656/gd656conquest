package org.mods.gd656conquest.server.room.runtime;

import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.data.equipment.EquipmentDataModel;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoomReplenishmentCandidateTest {
    @Test
    void skipsOnlyEntriesWithoutActiveReplenishment() {
        EquipmentDataModel.EquipmentEntry entry = new EquipmentDataModel.EquipmentEntry();
        assertFalse(RoomReplenishmentCandidate.eligible(null));
        entry.setReplenishSeconds(0);
        assertFalse(RoomReplenishmentCandidate.eligible(entry));
        entry.setReplenishSeconds(5);
        assertTrue(RoomReplenishmentCandidate.eligible(entry));
        entry.setAutoReplenish(false);
        assertFalse(RoomReplenishmentCandidate.eligible(entry));
        entry.setAutoReplenish(true);
        assertTrue(RoomReplenishmentCandidate.eligible(entry));
    }
}
