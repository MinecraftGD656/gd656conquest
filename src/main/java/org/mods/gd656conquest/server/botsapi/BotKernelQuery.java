package org.mods.gd656conquest.server.botsapi;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;
import org.mods.gd656conquest.server.room.matching.MatchingRuntimeState;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;
import org.mods.gd656conquest.server.room.model.RoomTeamId;
import org.mods.gd656conquest.server.loadout.application.CustomLoadoutService;
import org.mods.gd656conquest.server.loadout.domain.PlayerClassType;
import org.mods.gd656conquest.server.data.ConquestDataManager;

/**
 * 门面的只读查询部分：房间、阵营、人数、运行态事实、维度。
 *
 * <p>全部方法都不改任何状态——外部驱动者每 tick 都会问，不能有副作用。
 */
final class BotKernelQuery {

    /** 可加入的对局状态：匹配中、运行中。ENDING 及以后不允许加入。 */
    private static final List<RoomLifecycleState> JOINABLE =
            List.of(RoomLifecycleState.MATCHING, RoomLifecycleState.RUNNING);

    /** 已经为"取不到运行态"打过 WARN 的对局，避免每次补齐都刷一条。 */
    private static final Set<String> WARNED_NAV_MAP_ROOMS = new HashSet<>();

    private BotKernelQuery() {
    }

    /** 该房间此刻是否还接受新玩家（匹配中 / 运行中）。 */
    static boolean isJoinable(RoomDefinition room) {
        return room != null && JOINABLE.contains(room.lifecycleState());
    }

    /** 当前可加入的对局 id（匹配中 / 运行中）。 */
    static List<String> joinableRoomIds(MinecraftServer server) {
        List<String> out = new ArrayList<>();
        if (server == null) {
            return out;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            if (!manager.isInitialized()) {
                return out;
            }
            for (RoomDefinition room : manager.listRooms()) {
                if (room != null && JOINABLE.contains(room.lifecycleState())) {
                    out.add(room.roomId());
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 玩家当前所在的对局；不在任何对局时返回空。 */
    static Optional<String> roomOf(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return Optional.empty();
        }
        try {
            return RoomCoreRuntimeManager.of(server).coreService().findPlayerRoomId(playerId);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /** 对局生命周期名（{@code MATCHING} / {@code RUNNING} / {@code ENDING} / ...）；查不到返回空串。 */
    static String phaseOf(MinecraftServer server, String roomId) {
        if (server == null || roomId == null) {
            return "";
        }
        try {
            return RoomCoreRuntimeManager.of(server).findRoom(roomId)
                    .map(room -> room.lifecycleState().name())
                    .orElse("");
        } catch (Throwable t) {
            return "";
        }
    }

    /** 玩家当前阵营（队列或对局内）；都没有时返回空。 */
    static Optional<String> teamOf(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return Optional.empty();
        }
        try {
            return RoomCoreRuntimeManager.of(server).findCurrentTeam(playerId).map(Enum::name);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    static Optional<String> playerClassOf(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return Optional.empty();
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.coreService().findPlayerRoomId(playerId).orElse("");
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            PlayerClassType classType = CustomLoadoutService.resolveCurrentClass(
                ConquestDataManager.of(server).playerData().getPlayerData(playerId), state, playerId);
            return classType == null ? Optional.empty() : Optional.of(classType.getKey());
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /** 对局所在维度；查不到返回空。bot 实体必须在正确维度里创建。 */
    static Optional<ServerLevel> levelOf(MinecraftServer server, String roomId) {
        if (server == null || roomId == null || roomId.isBlank()) {
            return Optional.empty();
        }
        try {
            RoomDefinition room = RoomCoreRuntimeManager.of(server).findRoom(roomId).orElse(null);
            if (room == null) {
                return Optional.empty();
            }
            String dimId = room.commonConfig().dimensionId();
            if (dimId == null || dimId.isBlank()) {
                return Optional.empty();
            }
            net.minecraft.resources.ResourceLocation location =
                    net.minecraft.resources.ResourceLocation.tryParse(dimId);
            if (location == null) {
                return Optional.empty();
            }
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> key =
                    net.minecraft.resources.ResourceKey.create(
                            net.minecraft.core.registries.Registries.DIMENSION, location);
            return Optional.ofNullable(server.getLevel(key));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /**
     * 玩家当前运行态事实。
     *
     * <p>{@code inDeploy} 覆盖"在复活/部署流程里"与"旁观中"两种情况——对 bot 来说
     * 这两种都意味着"还没上场"。
     */
    static BotKernelPlayerFacts factsOf(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return BotKernelPlayerFacts.NONE;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.coreService().findPlayerRoomId(playerId).orElse("");
            RoomDefinition room = roomId.isEmpty() ? null : manager.findRoom(roomId).orElse(null);
            String phase = room == null ? "" : room.lifecycleState().name();
            RunningRuntimeState state = roomId.isEmpty() ? null : manager.findRunningState(roomId).orElse(null);

            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            boolean alive = player != null && player.isAlive();
            boolean spectator = player != null && player.isSpectator();
            boolean downed = state != null
                    && (state.isPlayerDowned(playerId) || state.isPlayerPendingDowned(playerId));
            boolean inDeploy = state != null && state.isInRespawnFlow(playerId);
            return new BotKernelPlayerFacts(roomId, phase, inDeploy || spectator || player == null, downed, alive, spectator);
        } catch (Throwable t) {
            return BotKernelPlayerFacts.NONE;
        }
    }

    /** 该对局该阵营的人数上限（配置值）。查不到返回 0。 */
    static int capacityOf(MinecraftServer server, String roomId, String teamRaw) {
        if (server == null || roomId == null) {
            return 0;
        }
        try {
            RoomDefinition room = RoomCoreRuntimeManager.of(server).findRoom(roomId).orElse(null);
            RoomTeamId team = BotKernelTeams.parseTeam(teamRaw);
            if (room == null || team == null) {
                return 0;
            }
            return Math.max(0, room.commonConfig().matchingConfig().maxPlayersForTeam(team));
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * 该对局该阵营当前占位人数（真人与 bot 都算）。
     *
     * <p>匹配阶段读队列，运行中读对局参与者——与内核判定"能不能开局/怎么分队"用的是同一份数据。
     */
    static int countInMatch(MinecraftServer server, String roomId, String teamRaw) {
        if (server == null || roomId == null) {
            return 0;
        }
        RoomTeamId team = BotKernelTeams.parseTeam(teamRaw);
        if (team == null) {
            return 0;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            if (state != null && !state.getRoomPlayers().isEmpty()) {
                int count = 0;
                for (UUID id : state.getRoomPlayers()) {
                    if (state.getRoomTeams().get(id) == team) {
                        count++;
                    }
                }
                return count;
            }
            MatchingRuntimeState matching = manager.findMatchingState(roomId).orElse(null);
            if (matching != null) {
                int count = 0;
                for (UUID id : matching.getQueuePlayers()) {
                    if (matching.getQueueTeams().get(id) == team) {
                        count++;
                    }
                }
                return count;
            }
            return 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * 某阵营内<b>在线真实玩家</b>的数量（bot 不计，掉线待重连不计）。
     */
    static int countHumans(MinecraftServer server, String roomId, String teamRaw) {
        if (server == null || roomId == null) {
            return 0;
        }
        RoomTeamId team = BotKernelTeams.parseTeam(teamRaw);
        if (team == null) {
            return 0;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            RoomDefinition room = manager.findRoom(roomId).orElse(null);
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            if (room != null && room.lifecycleState() != RoomLifecycleState.MATCHING && state != null) {
                return countHumansIn(state, server, team);
            }
            MatchingRuntimeState matching = manager.findMatchingState(roomId).orElse(null);
            if (matching != null) {
                int count = 0;
                for (UUID id : matching.getQueuePlayers()) {
                    if (matching.getQueueTeams().get(id) != team) {
                        continue;
                    }
                    ServerPlayer player = server.getPlayerList().getPlayer(id);
                    if (player != null && !SyntheticPlayers.isSynthetic(player)) {
                        count++;
                    }
                }
                return count;
            }
            return 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    private static int countHumansIn(RunningRuntimeState state, MinecraftServer server, RoomTeamId team) {
        int count = 0;
        for (UUID id : state.getRoomPlayers()) {
            if (state.getRoomTeams().get(id) != team) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && !SyntheticPlayers.isSynthetic(player)) {
                count++;
            }
        }
        return count;
    }

    /**
     * 该对局内<b>在线真实玩家</b>的数量。
     *
     * <p>口径是"在线"而不是"仍在参与者列表里"：掉线待重连的人不计，
     * 否则"真人全掉线"永远不会触发收局。
     */
    static int countHumans(MinecraftServer server, String roomId) {
        if (server == null || roomId == null) {
            return 0;
        }
        try {
            RunningRuntimeState state = RoomCoreRuntimeManager.of(server).findRunningState(roomId).orElse(null);
            if (state == null) {
                return 0;
            }
            int count = 0;
            for (UUID id : state.getRoomPlayers()) {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null && !SyntheticPlayers.isSynthetic(player)) {
                    count++;
                }
            }
            return count;
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * 该对局开局快照的 AI 导航图文件名（含 {@code .json}）；空串表示未配置。
     *
     * <p>查不到房间/运行态、或任何异常一律返回空串（不抛异常、不改状态）。
     * 这一处必须打 WARN 一次 —— 静默返回空串会让"所有房间都不补 bot"变成无声故障。
     */
    static String navMapOf(MinecraftServer server, String roomId) {
        if (server == null || roomId == null || roomId.isBlank()) {
            return "";
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            RoomDefinition room = manager.findRoom(roomId).orElse(null);
            if (room != null && room.lifecycleState() == RoomLifecycleState.MATCHING
                    && room.gameplayId().equals(org.mods.gd656conquest.server.room.model.RoomGameplayId.BREAKTHROUGH)
                    && room.breakthroughConfig().botConfig().allowNoHumanMatch()) {
                return room.commonConfig().botNavMap();
            }
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            if (state == null) {
                warnMissingState(roomId);
                return "";
            }
            String value = state.botNavMap();
            return value == null ? "" : value;
        } catch (Throwable t) {
            warnMissingState(roomId);
            return "";
        }
    }

    private static void warnMissingState(String roomId) {
        if (!WARNED_NAV_MAP_ROOMS.add(roomId)) {
            return;
        }
        org.slf4j.LoggerFactory.getLogger("GD656Conquest")
                .warn("取不到对局 {} 的运行态，导航图按未配置处理", roomId);
    }
}
