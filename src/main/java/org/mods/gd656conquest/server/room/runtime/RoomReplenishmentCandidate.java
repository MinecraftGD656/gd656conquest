package org.mods.gd656conquest.server.room.runtime;

import org.mods.gd656conquest.server.data.equipment.EquipmentDataModel;

final class RoomReplenishmentCandidate {
    private RoomReplenishmentCandidate() {
    }

    static boolean eligible(EquipmentDataModel.EquipmentEntry entry) {
        return entry != null && entry.getReplenishSeconds() > 0;
    }
}
