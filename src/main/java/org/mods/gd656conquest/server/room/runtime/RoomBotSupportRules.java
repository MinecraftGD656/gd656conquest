package org.mods.gd656conquest.server.room.runtime;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.mods.gd656conquest.common.entity.AmmoBoxEntity;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;

/** Conservative checks for a selected thrown box; permanent points are handled separately. */
final class RoomBotSupportRules {
    private RoomBotSupportRules() {
    }

    static boolean canUseBox(MinecraftServer server, ServerPlayer player, AmmoBoxEntity box) {
        UUID ownerId = box.getOwnerUuid();
        ServerPlayer owner = ownerId == null ? null : server.getPlayerList().getPlayer(ownerId);
        if (owner == null) {
            return false;
        }
        RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
        String room = manager.findPlayerRoomId(player.getUUID()).orElse("");
        return !room.isEmpty()
                && manager.findPlayerRoomId(ownerId).filter(room::equalsIgnoreCase).isPresent()
                && (player.getUUID().equals(ownerId) || manager.isSameCampPlayer(player, owner));
    }
}
