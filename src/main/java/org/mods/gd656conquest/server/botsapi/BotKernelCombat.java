package org.mods.gd656conquest.server.botsapi;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;
import org.mods.gd656conquest.server.room.gameplay.RoomSoloGameplaySupport;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;
import org.mods.gd656conquest.server.room.model.RoomTeamId;

/** Authoritative, fail-closed combat eligibility for two room participants. */
final class BotKernelCombat {
    private BotKernelCombat() {
    }

    static boolean canAttack(MinecraftServer server, UUID attackerId, UUID targetId) {
        if (server == null || attackerId == null || targetId == null || attackerId.equals(targetId)) {
            return false;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.findPlayerRoomId(attackerId).orElse(null);
            if (roomId == null || !manager.findPlayerRoomId(targetId).filter(roomId::equalsIgnoreCase).isPresent()) {
                return false;
            }
            RoomDefinition room = manager.findRoom(roomId).orElse(null);
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            ServerPlayer attacker = server.getPlayerList().getPlayer(attackerId);
            ServerPlayer target = server.getPlayerList().getPlayer(targetId);
            if (room == null || room.lifecycleState() != RoomLifecycleState.RUNNING || state == null
                    || !active(attacker, state) || !active(target, state)
                    || attacker.serverLevel() != target.serverLevel()) {
                return false;
            }
            // Match the same friendly-fire guard used by the damage event, including solo rooms.
            if (manager.isSameCampPlayer(attacker, target)) {
                return false;
            }
            if (RoomSoloGameplaySupport.isSoloFreeForAll(room)) {
                return true;
            }
            RoomTeamId left = state.getRoomTeams().get(attackerId);
            RoomTeamId right = state.getRoomTeams().get(targetId);
            return (left == RoomTeamId.CAMP_A || left == RoomTeamId.CAMP_B)
                    && (right == RoomTeamId.CAMP_A || right == RoomTeamId.CAMP_B) && left != right;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static boolean active(ServerPlayer player, RunningRuntimeState state) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return false;
        }
        UUID id = player.getUUID();
        return state.getRoomPlayers().contains(id) && !state.isPlayerDowned(id)
                && !state.isPlayerPendingDowned(id) && !state.isInRespawnFlow(id);
    }
}
