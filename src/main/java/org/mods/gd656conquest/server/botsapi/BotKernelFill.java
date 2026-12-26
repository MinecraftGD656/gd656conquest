package org.mods.gd656conquest.server.botsapi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.core.RoomRuntimeState;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;
import org.mods.gd656conquest.server.room.model.RoomConquestConfig;
import org.mods.gd656conquest.server.room.model.RoomGameplayId;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;
import org.mods.gd656conquest.server.room.model.RoomTeamId;

/**
 * 门面的“补齐缺口”部分：告诉外部驱动者每个阵营还缺多少 bot。
 *
 * <p>为什么把分摊算在这里而不是暴露“目标人数 + 每阵营上限 + 真人数”三个原始值：
 * 分摊依赖内核的阵营上限规范化规则（填 0 抬到 1、总数不足最少开局人数时自动抬高、
 * 只启用单阵营时不除以 2）。这些规则只在内核里，暴露原始值必然导致两边算法漂移。
 *
 * <p>返回值的语义：阵营名 → 缺口（正数 = 还缺这么多 bot；负数 = 超编这么多；0 = 刚好）。
 * 目标人数未启用（&lt;= 0）时返回空表，调用方据此不补也不退。
 */
final class BotKernelFill {

    /** 已经为“目标人数超过上限之和”打过 WARN 的房间，避免每次读取都刷一条。 */
    private static final Set<String> WARNED_ROOMS = new java.util.HashSet<>();
    private static final Set<String> WARNED_FAILURES = new java.util.HashSet<>();

    private BotKernelFill() {
    }

    static Map<String, Integer> botFillNeeds(MinecraftServer server, String matchId) {
        if (server == null || matchId == null || matchId.isBlank()) {
            return Map.of();
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            RoomDefinition room = manager.findRoom(matchId).orElse(null);
            RunningRuntimeState state = manager.findRunningState(matchId).orElse(null);
            var matching = manager.findMatchingState(matchId).orElse(null);
            if (room == null || state == null) {
                return Map.of();
            }
            boolean matchingBots = room.lifecycleState() == RoomLifecycleState.MATCHING
                    && RoomGameplayId.BREAKTHROUGH.equals(room.gameplayId())
                    && room.breakthroughConfig().botConfig().allowNoHumanMatch()
                    && matching != null;
            if (room.lifecycleState() != RoomLifecycleState.RUNNING && !matchingBots) {
                return Map.of();
            }
            int target;
            if (room.gameplayConfig() instanceof RoomConquestConfig conquest) {
                target = conquest.botFillTarget();
            } else if (RoomGameplayId.BREAKTHROUGH.equals(room.gameplayId())) {
                target = matchingBots ? room.breakthroughConfig().botConfig().fillTarget()
                        : state.getGameplayRuntime()
                            .filter(org.mods.gd656conquest.server.room.gameplay.breakthrough.BreakthroughGameplayRuntime.class::isInstance)
                            .map(org.mods.gd656conquest.server.room.gameplay.breakthrough.BreakthroughGameplayRuntime.class::cast)
                            .filter(runtime -> runtime.botMatchStartedTick() >= 0L)
                            .map(org.mods.gd656conquest.server.room.gameplay.breakthrough.BreakthroughGameplayRuntime::botFillTarget)
                            .orElse(0);
            } else {
                return Map.of();
            }
            if (target <= 0) {
                return Map.of();
            }
            Set<RoomTeamId> teams = room.commonConfig().matchingConfig().enabledTeams();
            if (teams == null || teams.isEmpty()) {
                return Map.of();
            }
            List<RoomTeamId> ordered = new ArrayList<>();
            if (teams.contains(RoomTeamId.CAMP_A)) {
                ordered.add(RoomTeamId.CAMP_A);
            }
            if (teams.contains(RoomTeamId.CAMP_B)) {
                ordered.add(RoomTeamId.CAMP_B);
            }
            if (ordered.isEmpty()) {
                return Map.of();
            }
            int capacitySum = 0;
            for (RoomTeamId team : ordered) {
                capacitySum += room.commonConfig().matchingConfig().maxPlayersForTeam(team);
            }
            if (capacitySum <= 0) {
                return Map.of();
            }
            if (target > capacitySum) {
                warnOnce(server, room, target, capacitySum);
            }
            int effectiveTarget = Math.min(target, capacitySum);
            int remaining = effectiveTarget;
            Map<String, Integer> needs = new LinkedHashMap<>();
            for (int index = 0; index < ordered.size(); index++) {
                RoomTeamId team = ordered.get(index);
                int capacity = room.commonConfig().matchingConfig().maxPlayersForTeam(team);
                int share;
                if (index == ordered.size() - 1) {
                    share = Math.min(remaining, capacity);
                } else {
                    share = Math.min(capacity, (int) ((long) effectiveTarget * capacity / capacitySum));
                    if (RoomGameplayId.BREAKTHROUGH.equals(room.gameplayId())
                            && ordered.size() == 2 && effectiveTarget >= 2) {
                        int otherCapacity = room.commonConfig().matchingConfig().maxPlayersForTeam(ordered.get(1));
                        share = Math.max(Math.max(1, effectiveTarget - otherCapacity),
                                Math.min(share, effectiveTarget - 1));
                    }
                    remaining -= share;
                }
                int current = matchingBots ? countMatchingMembers(matching, server, team)
                        : countMembers(state, server, team);
                needs.put(team.name(), share - current);
            }
            WARNED_FAILURES.remove(matchId);
            return needs;
        } catch (Throwable t) {
            if (WARNED_FAILURES.add(matchId)) {
                org.slf4j.LoggerFactory.getLogger("GD656Conquest")
                        .warn("读取对局 {} 的 Bot 补齐人数失败", matchId, t);
            }
            return Map.of();
        }
    }

    private static int countMatchingMembers(org.mods.gd656conquest.server.room.matching.MatchingRuntimeState state,
                                            MinecraftServer server, RoomTeamId team) {
        int count = 0;
        for (UUID playerId : state.getQueuePlayers()) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (state.getQueueTeams().get(playerId) == team && player != null) {
                count++;
            }
        }
        return count;
    }

    /** 该阵营当前占用（在线真人 + 在线 bot）。 */
    private static int countMembers(RunningRuntimeState state, MinecraftServer server, RoomTeamId team) {
        int count = 0;
        for (UUID playerId : state.getRoomPlayers()) {
            if (state.getRoomTeams().get(playerId) != team) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                count++;
            }
        }
        return count;
    }

    private static void warnOnce(MinecraftServer server, RoomDefinition room, int target, int capacity) {
        String key = room.roomId();
        if (!WARNED_ROOMS.add(key)) {
            return;
        }
        org.slf4j.LoggerFactory.getLogger("GD656Conquest")
                .warn("对局 {} 的目标补齐人数 {} 超过两阵营人数上限之和 {}，已按上限处理",
                        room.roomId(), target, capacity);
    }

    /** 供测试与诊断：当前服务器实例（未就绪时为空）。 */
    static MinecraftServer currentServer() {
        return ServerLifecycleHooks.getCurrentServer();
    }

    // ------------------------------------------------------------------
    // 阵营与小队
    // ------------------------------------------------------------------

    /**
     * 未指定阵营时的分配：取"在线真人数"更少的阵营，相等时优先 CAMP_A。
     *
     * <p>只看真人，bot 不参与比较——这样"把 bot 全拿掉"时的分配结果完全一致。
     */
    static RoomTeamId pickTeamForBot(MinecraftServer server, RoomDefinition room, RunningRuntimeState state,
                                     Object matching) {
        if (server == null || room == null) {
            return null;
        }
        RoomTeamId best = null;
        int bestCount = Integer.MAX_VALUE;
        for (RoomTeamId team : new RoomTeamId[]{RoomTeamId.CAMP_A, RoomTeamId.CAMP_B}) {
            if (!room.commonConfig().matchingConfig().enabledTeams().contains(team)) {
                continue;
            }
            int humans = countTeamHumans(server, team, state, matching);
            if (humans < bestCount) {
                bestCount = humans;
                best = team;
            }
        }
        return best;
    }

    /** 统计某阵营在线真人数（对局期读参与者表，匹配期读队列）。 */
    private static int countTeamHumans(MinecraftServer server, RoomTeamId team, RunningRuntimeState state, Object matchingRaw) {
        int count = 0;
        if (state != null && !state.getRoomPlayers().isEmpty()) {
            for (UUID playerId : state.getRoomPlayers()) {
                if (state.getRoomTeams().get(playerId) != team) {
                    continue;
                }
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                if (player != null && player.isAlive() && !SyntheticPlayers.isSynthetic(player)) {
                    count++;
                }
            }
            return count;
        }
        if (matchingRaw instanceof org.mods.gd656conquest.server.room.matching.MatchingRuntimeState matching) {
            for (UUID playerId : matching.getQueuePlayers()) {
                if (matching.getQueueTeams().get(playerId) != team) {
                    continue;
                }
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                if (player != null && player.isAlive() && !SyntheticPlayers.isSynthetic(player)) {
                    count++;
                }
            }
        }
        return count;
    }

    /** 给 bot 分配一个小队位置（与真人同一套 label 规则）。 */
    static void assignSquadForBot(RunningRuntimeState state, UUID botId, RoomTeamId team) {
        if (state == null || botId == null || team == null) {
            return;
        }
        Map<String, Integer> counts = countSquadMembers(state, team);
        String label = org.mods.gd656conquest.server.room.runtime.RoomSquadAssignmentService
                .chooseSingleSquadLabel(counts);
        if (label != null && !label.isBlank()) {
            state.getSquadLabelsByPlayer().put(botId, label);
        }
    }

    static void assignSquadForBot(RoomRuntimeState state, UUID botId, RoomTeamId team) {
        if (state == null || botId == null || team == null) {
            return;
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (UUID playerId : state.getMatchingState().getQueuePlayers()) {
            if (state.getMatchingState().getQueueTeams().get(playerId) != team) {
                continue;
            }
            String label = state.getSquadLabelsByPlayer().get(playerId);
            if (label != null && !label.isBlank()) {
                counts.merge(label, 1, Integer::sum);
            }
        }
        String label = org.mods.gd656conquest.server.room.runtime.RoomSquadAssignmentService
                .chooseSingleSquadLabel(counts);
        if (label != null && !label.isBlank()) {
            state.getSquadLabelsByPlayer().put(botId, label);
        }
    }

    /** 玩家离开对局时把 squad 归属一起清掉，避免留下无主小队。 */
    static void clearSquadLabel(RunningRuntimeState state, UUID playerId) {
        if (state == null || playerId == null) {
            return;
        }
        state.getSquadLabelsByPlayer().remove(playerId);
    }

    private static Map<String, Integer> countSquadMembers(RunningRuntimeState state, RoomTeamId team) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (UUID playerId : state.getRoomPlayers()) {
            if (state.getRoomTeams().get(playerId) != team) {
                continue;
            }
            String label = state.getSquadLabelsByPlayer().get(playerId);
            if (label == null || label.isBlank()) {
                continue;
            }
            counts.merge(label, 1, Integer::sum);
        }
        return counts;
    }

    /** 找一个完全没有成员的 label（A..Z 依次，找不到就用 A1、A2…… 之外的顺序号）。 */
    private static String firstEmptySquadLabel(Map<String, Integer> counts) {
        for (int index = 0; index < 2048; index++) {
            String label = index < 26 ? String.valueOf((char) ('A' + index)) : String.valueOf(index + 1);
            if (!counts.containsKey(label)) {
                return label;
            }
        }
        return "A";
    }
}
