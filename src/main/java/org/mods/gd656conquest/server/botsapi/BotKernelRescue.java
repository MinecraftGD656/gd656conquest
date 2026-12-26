package org.mods.gd656conquest.server.botsapi;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomGameplayId;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;
import org.mods.gd656conquest.server.room.runtime.RoomPlayerRespawnService;

/** Narrow server-side bridge to the same revive implementation used by players. */
final class BotKernelRescue {
    private record Context(RoomDefinition room, RunningRuntimeState state,
                           RoomPlayerRespawnService service, ServerPlayer rescuer, ServerPlayer target) {
    }

    private BotKernelRescue() {
    }

    private static Context context(MinecraftServer server, UUID rescuerId, UUID targetId) {
        if (server == null || rescuerId == null || targetId == null) {
            return null;
        }
        RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
        if (!manager.isInitialized()) {
            return null;
        }
        String id = manager.findPlayerRoomId(rescuerId).orElse(null);
        if (id == null || !manager.findPlayerRoomId(targetId).filter(id::equals).isPresent()) {
            return null;
        }
        RoomDefinition room = manager.findRoom(id).orElse(null);
        RunningRuntimeState state = manager.findRunningState(id).orElse(null);
        ServerPlayer rescuer = server.getPlayerList().getPlayer(rescuerId);
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (room == null || state == null || rescuer == null || target == null
                || room.lifecycleState() != RoomLifecycleState.RUNNING
                || !RoomGameplayId.CONQUEST.equals(room.gameplayId())) {
            return null;
        }
        return new Context(room, state, manager.coreService().playerRespawnService(), rescuer, target);
    }

    static int eligible(MinecraftServer server, UUID rescuer, UUID target) {
        Context c = context(server, rescuer, target);
        if (c == null || !c.service().canBotRevive(c.state(), c.rescuer(), c.target())) {
            return 0;
        }
        return c.service().botReviverIsAssault(c.rescuer()) ? 2 : 1;
    }

    static long remaining(MinecraftServer server, UUID rescuer, UUID target) {
        Context c = context(server, rescuer, target);
        if (c == null || !c.state().isPlayerDowned(target)) {
            return -1L;
        }
        return Math.max(0L, c.state().getDownedExpireTicks().getOrDefault(target, 0L) - server.getTickCount());
    }

    static boolean notify(MinecraftServer server, UUID rescuer, UUID target) {
        Context c = context(server, rescuer, target);
        if (c == null || !c.service().canBotRevive(c.state(), c.rescuer(), c.target())) {
            return false;
        }
        RoomCoreRuntimeManager.of(server).coreService().markerRuntimeService()
                .showBotRescueRequest(c.rescuer(), c.target());
        return true;
    }

    static boolean start(MinecraftServer server, UUID rescuer, UUID target) {
        Context c = context(server, rescuer, target);
        return c != null && c.service().startBotRevive(c.room(), c.state(), c.rescuer(), c.target(),
                server.getTickCount());
    }

    /** -1 unavailable, 0 not active, 1 in progress, 2 target is active again. */
    static int status(MinecraftServer server, UUID rescuer, UUID target) {
        Context c = context(server, rescuer, target);
        if (c == null) {
            return -1;
        }
        if (target.equals(c.state().getReviveTargetByReviver().get(rescuer))) {
            return 1;
        }
        if (!c.state().isPlayerDowned(target) && !c.state().isPlayerPendingDowned(target)
                && !c.state().isInRespawnFlow(target) && c.target().isAlive() && !c.target().isSpectator()) {
            return 2;
        }
        return 0;
    }

    static boolean stop(MinecraftServer server, UUID rescuer, UUID target) {
        Context c = context(server, rescuer, target);
        return c != null && c.service().stopBotRevive(c.state(), rescuer, target);
    }

    static boolean beingRescued(MinecraftServer server, UUID target) {
        if (server == null || target == null) {
            return false;
        }
        RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
        if (!manager.isInitialized()) {
            return false;
        }
        String id = manager.findPlayerRoomId(target).orElse(null);
        return id != null && manager.findRunningState(id)
                .map(state -> state.isPlayerDowned(target) && state.isPlayerBeingRevived(target)).orElse(false);
    }
}
