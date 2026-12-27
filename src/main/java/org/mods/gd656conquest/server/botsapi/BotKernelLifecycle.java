package org.mods.gd656conquest.server.botsapi;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.mods.gd656conquest.server.player.level.PlayerLevelService;
import org.mods.gd656conquest.server.room.core.RoomCoreService;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;
import org.mods.gd656conquest.server.room.matching.MatchingRuntimeState;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;
import org.mods.gd656conquest.server.room.model.RoomTeamId;

/**
 * 门面的进场/离场部分：把"没有真实客户端的玩家"登记进对局、摘出去、写等级。
 *
 * <p>只做登记与配装，不做任何对局规则判断（不判胜负、不改据点）。
 */
final class BotKernelLifecycle {

    private BotKernelLifecycle() {
    }

    /**
     * 让一个已经存在于玩家列表里的玩家进入对局。
     *
     * <p>顺序固定（与内核自己的进房路径一致）：绑定房间 → 登记参与者 → 发配装 → 启动部署 → 同步计分板。
     *
     * <p>匹配中：登记到匹配队列（内核靠它计人数、决定开局）。
     * 运行中：登记到对局参与者，并摘掉可能残留的队列条目（残留会让内核判定其无敌）。
     */
    static boolean join(MinecraftServer server, ServerPlayer player, String roomId, String teamRaw) {
        if (server == null || player == null || roomId == null) {
            return false;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            RoomDefinition room = manager.findRoom(roomId).orElse(null);
            if (!BotKernelQuery.isJoinable(room)) {
                return false;
            }
            UUID playerId = player.getUUID();
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            MatchingRuntimeState matching = manager.findMatchingState(roomId).orElse(null);
            if (room.lifecycleState() == RoomLifecycleState.MATCHING ? matching == null : state == null) {
                return false;
            }

            RoomTeamId team = BotKernelTeams.parseTeam(teamRaw);
            if (team == null) {
                // 未指定阵营：由内核按"在线真人少的阵营"分配（相等时取配置里靠前的 CAMP_A）
                team = BotKernelFill.pickTeamForBot(server, room, state, matching);
                if (team == null) {
                    return false;
                }
            }
            if (!room.commonConfig().matchingConfig().enabledTeams().contains(team)) {
                return false;
            }

            RoomCoreService core = manager.coreService();
            core.bindPlayerToRoom(playerId, roomId);

            if (room.lifecycleState() == RoomLifecycleState.MATCHING) {
                if (matching != null) {
                    matching.getQueuePlayers().add(playerId);
                    matching.getQueueTeams().put(playerId, team);
                    RoomTeamId assignedTeam = team;
                    manager.findRuntime(roomId).ifPresent(runtime ->
                        BotKernelFill.assignSquadForBot(runtime, playerId, assignedTeam));
                }
            } else {
                if (matching != null) {
                    matching.getQueuePlayers().remove(playerId);
                    matching.getQueueTeams().remove(playerId);
                }
                if (state != null) {
                    state.addRoomPlayer(playerId, team);
                    BotKernelFill.assignSquadForBot(state, playerId, team);
                    state.getDeployAutoStartOnReadyPlayers().add(playerId);
                    state.getDeployAllowFallbackOnMissingSelectionPlayers().add(playerId);
                }
            }

            if (state != null) {
                core.playerLoadoutService().applySpawnLoadout(state, player);
            }

            if (room.lifecycleState() == RoomLifecycleState.RUNNING && state != null) {
                core.playerRespawnService().beginInitialDeploy(room, state, player, server.getTickCount());
            }

            if (state != null) {
                core.nametagVisibilityService().syncRunningRoom(room, state);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 让玩家离开当前对局（队列与参与者表都摘干净）。玩家实体本身由调用方移除。 */
    static boolean leave(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return false;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.coreService().findPlayerRoomId(playerId).orElse(null);
            if (roomId == null) {
                return false;
            }
            MatchingRuntimeState matching = manager.findMatchingState(roomId).orElse(null);
            if (matching != null) {
                matching.getQueuePlayers().remove(playerId);
                matching.getQueueTeams().remove(playerId);
            }
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            if (state != null) {
                BotKernelFill.clearSquadLabel(state, playerId);
                state.clearRespawnFlow(playerId);
                state.removeRoomPlayer(playerId);
            }
            manager.coreService().clearBotRoomBinding(playerId, roomId);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 把玩家等级写成指定值（按 UUID 查在线玩家）。 */
    static boolean setLevel(MinecraftServer server, UUID playerId, int level) {
        if (server == null || playerId == null) {
            return false;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        return player != null && setLevel(player, level);
    }

    /** 把玩家等级写成指定值；内核会按房间上限截断。 */
    static boolean setLevel(ServerPlayer player, int level) {
        if (player == null) {
            return false;
        }
        try {
            PlayerLevelService.setPlayerLevel(player, level);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
