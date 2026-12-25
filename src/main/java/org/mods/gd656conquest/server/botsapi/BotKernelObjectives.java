package org.mods.gd656conquest.server.botsapi;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;
import org.mods.gd656conquest.server.room.gameplay.conquest.ConquestCaptureRuntimeState;
import org.mods.gd656conquest.server.room.gameplay.conquest.ConquestGameplayRuntime;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomGameplayId;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;
import org.mods.gd656conquest.server.room.model.RoomPosition;
import org.mods.gd656conquest.server.room.model.RoomTeamId;
import org.mods.gd656conquest.server.room.objective.RoomObjectiveSupport;
import org.mods.gd656conquest.server.room.objective.RoomObjectiveBlockAreaResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Read-only bridge. Never publishes the mutable gameplay state itself. */
final class BotKernelObjectives {
    private static final Logger LOG = LoggerFactory.getLogger("GD656Conquest");
    private static final RoomObjectiveBlockAreaResolver AREA = new RoomObjectiveBlockAreaResolver();

    private BotKernelObjectives() {
    }

    static Optional<BotKernelObjectiveSnapshot> snapshot(MinecraftServer server, String roomId) {
        if (server == null || roomId == null || roomId.isBlank()) {
            return Optional.empty();
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            RoomDefinition room = manager.findRoom(roomId).orElse(null);
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            if (room == null || state == null || room.lifecycleState() != RoomLifecycleState.RUNNING
                    || !RoomGameplayId.CONQUEST.equals(room.gameplayId())) {
                return Optional.empty();
            }
            ConquestGameplayRuntime runtime = state.getGameplayRuntime()
                    .filter(ConquestGameplayRuntime.class::isInstance)
                    .map(ConquestGameplayRuntime.class::cast).orElse(null);
            if (runtime == null || runtime.getEnteredTick() < 0L) {
                return Optional.empty();
            }
            ConquestCaptureRuntimeState capture = runtime.getCaptureState();
            List<BotKernelObjectiveSnapshot.Point> points =
                    RoomObjectiveSupport.activePoints(room.conquestConfig().captureConfig()).stream()
                            .sorted(Comparator.comparing(point -> point.code()))
                            .map(point -> {
                                String code = point.code();
                                RoomPosition pos = point.centerPosition();
                                RoomTeamId owner = capture.getOwnerByCode().get(code);
                                return new BotKernelObjectiveSnapshot.Point(code, point.displayName(),
                                        pos.x(), pos.y(), pos.z(), owner == null ? "" : owner.name(),
                                        capture.getProgressByCode().getOrDefault(code, 50.0D),
                                        capture.getCampACountByCode().getOrDefault(code, 0),
                                        capture.getCampBCountByCode().getOrDefault(code, 0));
                            }).toList();
            return Optional.of(new BotKernelObjectiveSnapshot(room.roomId(), runtime.getEnteredTick(),
                    room.gameplayId().value(), state.botNavMap(), points));
        } catch (RuntimeException error) {
            LOG.warn("读取房间 {} 的 Bot 据点快照失败", roomId, error);
            return Optional.empty();
        }
    }

    static Optional<String> playerObjective(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return Optional.empty();
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.findPlayerRoomId(playerId).orElse(null);
            RoomDefinition room = roomId == null ? null : manager.findRoom(roomId).orElse(null);
            RunningRuntimeState state = roomId == null ? null : manager.findRunningState(roomId).orElse(null);
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (room == null || state == null || player == null
                    || room.lifecycleState() != RoomLifecycleState.RUNNING
                    || !RoomGameplayId.CONQUEST.equals(room.gameplayId())) {
                return Optional.empty();
            }
            ConquestGameplayRuntime runtime = state.getGameplayRuntime()
                    .filter(ConquestGameplayRuntime.class::isInstance)
                    .map(ConquestGameplayRuntime.class::cast).orElse(null);
            return runtime == null ? Optional.empty() : Optional.ofNullable(runtime.resolveActiveCaptureCode(room, player));
        } catch (RuntimeException error) {
            LOG.warn("读取玩家 {} 所在据点失败", playerId, error);
            return Optional.empty();
        }
    }

    static Optional<String> playerObjectiveAt(MinecraftServer server, UUID playerId, Vec3 position) {
        if (server == null || playerId == null || position == null
                || !Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)) {
            return Optional.empty();
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.findPlayerRoomId(playerId).orElse(null);
            RoomDefinition room = roomId == null ? null : manager.findRoom(roomId).orElse(null);
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (room == null || player == null || room.lifecycleState() != RoomLifecycleState.RUNNING
                    || !RoomGameplayId.CONQUEST.equals(room.gameplayId())
                    || manager.findRunningState(roomId).isEmpty()) {
                return Optional.empty();
            }
            AABB box = player.getBoundingBox().move(position.subtract(player.position()));
            AABB bounds = box.inflate(0.001D);
            if (!player.serverLevel().hasChunkAt(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ))
                    || !player.serverLevel().hasChunkAt(BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ))
                    || !player.serverLevel().hasChunkAt(BlockPos.containing(bounds.minX, bounds.minY, bounds.maxZ))
                    || !player.serverLevel().hasChunkAt(BlockPos.containing(bounds.maxX, bounds.maxY, bounds.minZ))) {
                return Optional.empty();
            }
            String code = AREA.resolveBoxInsideObjectiveCode(player.serverLevel(), box, room.conquestConfig().captureConfig());
            return Optional.ofNullable(code);
        } catch (RuntimeException error) {
            LOG.warn("读取玩家 {} 的目标位置据点失败", playerId, error);
            return Optional.empty();
        }
    }
}
