package org.mods.gd656conquest.server.botsapi;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.mods.gd656conquest.server.room.core.RunningRuntimeState;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomGameplayId;
import org.mods.gd656conquest.server.room.model.RoomTeamId;

/**
 * 门面的部署部分：部署点选项、选点、确认落点、部署流程状态、倒地加速。
 *
 * <p>部署在内核里是"选点"与"确认落点"两步：真人先在界面上选、再按确认；
 * 没有客户端的驱动者只能分两次调用。{@link #selectDeploy} 只写选择，
 * {@link #confirmDeploy} 才会真的把玩家送到场上。
 */
final class BotKernelDeploy {

    private BotKernelDeploy() {
    }

    /**
     * 当前可选的部署点。
     *
     * <p>突破模式优先返回当前前线的合法据点；没有合适据点时回退到其他合法据点或大本营。
     */
    static List<BotKernelDeployOption> deployOptions(MinecraftServer server, UUID playerId) {
        List<BotKernelDeployOption> out = new ArrayList<>();
        if (server == null || playerId == null) {
            return out;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.coreService().findPlayerRoomId(playerId).orElse(null);
            if (roomId == null) {
                return out;
            }
            RoomDefinition room = manager.findRoom(roomId).orElse(null);
            RoomTeamId team = manager.findCurrentTeam(playerId).orElse(null);
            if (room == null || team == null) {
                return out;
            }
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (RoomGameplayId.BREAKTHROUGH.equals(room.gameplayId()) && state != null && player != null) {
                var runtime = state.getGameplayRuntime()
                        .filter(org.mods.gd656conquest.server.room.gameplay.breakthrough.BreakthroughGameplayRuntime.class::isInstance)
                        .map(org.mods.gd656conquest.server.room.gameplay.breakthrough.BreakthroughGameplayRuntime.class::cast)
                        .orElse(null);
                var evaluator = new org.mods.gd656conquest.server.room.objective.RoomObjectiveSpawnSelectionService(server);
                List<BotKernelDeployOption> fallback = new ArrayList<>();
                for (var point : room.breakthroughConfig().allActivePoints()) {
                    if (runtime == null || team == RoomTeamId.CAMP_B && runtime.botInTransition()
                            && point.stageIndex() <= runtime.botCurrentStage()) {
                        continue;
                    }
                    if (evaluator.assessObjectiveSpawn(room, state, player, team, point.code()).success()) {
                        var option = new BotKernelDeployOption("capture:" + point.code(), "CAPTURE", point.displayName());
                        int preferredStage = team == RoomTeamId.CAMP_B && runtime.botInTransition()
                                ? runtime.botCurrentStage() + 1 : runtime.botCurrentStage();
                        (point.stageIndex() == preferredStage ? out : fallback).add(option);
                    }
                }
                if (out.isEmpty()) out.addAll(fallback);
            }
            String label = team == RoomTeamId.CAMP_A
                    ? room.commonConfig().campADisplayName()
                    : room.commonConfig().campBDisplayName();
            out.add(new BotKernelDeployOption("team:" + team.name(), "BASE", label + " 大本营"));
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 按 {@link BotKernelDeployOption#id()} 选择部署点（例如 {@code team:CAMP_A}）。<b>只记录选择，不执行部署。</b> */
    static boolean selectDeploy(MinecraftServer server, UUID playerId, String optionId) {
        if (server == null || playerId == null || optionId == null) {
            return false;
        }
        int sep = optionId.indexOf(':');
        if (sep <= 0 || sep >= optionId.length() - 1) {
            return false;
        }
        String kind = optionId.substring(0, sep).trim();
        String target = optionId.substring(sep + 1).trim();
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.coreService().findPlayerRoomId(playerId).orElse(null);
            if (roomId == null) {
                return false;
            }
            RoomDefinition room = manager.findRoom(roomId).orElse(null);
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            RoomTeamId team = manager.findCurrentTeam(playerId).orElse(null);
            if (room == null || state == null || team == null) {
                return false;
            }
            return manager.coreService().deploySelectionService()
                    .updateSelection(room, state, playerId, team, kind, target);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 确认部署：把当前部署点选择交给内核执行，等价于真人在部署界面按下"部署"。
     *
     * <p>与 {@link #selectDeploy} 的分工：选择只写意图，本方法才会真正落点。没有客户端的外部驱动者
     * （bot）靠它回到场上。
     *
     * <p>返回值只说"这次真的开始落点了"：内核的 {@code handleDeploySelection} 在
     * "请再次确认"与"冷却未到期"两种情况下也会返回 {@code true}，但那两种并没有落点，
     * 这里统一折成 {@code false}，让调用方按自己的节奏重试。
     *
     * @return true 表示已进入落点/传送流程；false 表示条件不满足或只是记录了选择
     */
    static boolean confirmDeploy(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return false;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.coreService().findPlayerRoomId(playerId).orElse(null);
            if (roomId == null) {
                return false;
            }
            RoomDefinition room = manager.findRoom(roomId).orElse(null);
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            RoomTeamId team = manager.findCurrentTeam(playerId).orElse(null);
            if (room == null || state == null || player == null || team == null) {
                return false;
            }
            // 没有选择时先补默认（与内核自己的进房路径一致），否则 confirm 只会被当成"选点"
            if (!state.getDeploySelectionKinds().containsKey(playerId)
                    || !state.getDeploySelectionTargetIds().containsKey(playerId)) {
                manager.coreService().deploySelectionService().applyInitialDefaultSelection(room, state, player, team);
            }
            String kind = state.getDeploySelectionKinds().get(playerId);
            String target = state.getDeploySelectionTargetIds().get(playerId);
            if (kind == null || kind.isBlank() || target == null || target.isBlank()) {
                return false;
            }
            manager.coreService().playerRespawnService().handleDeploySelection(
                    room, state, player, "confirm", kind, target, server.getTickCount());
            // 真落点的判据：进入传送收尾流程，或部署冷却条目已被消费
            return state.getRespawnFinalizeTicks().containsKey(playerId)
                    || !state.getDeployReadyTicks().containsKey(playerId);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 该玩家的"可部署时刻"（内核的部署冷却到期 tick）。
     *
     * @return 空表示当前不在"等待可部署"这一段；有值时与 {@code server.getTickCount()} 比较，
     *         已经 {@code <=} 当前 tick 即可部署
     */
    static OptionalLong deployReadyTick(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return OptionalLong.empty();
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.coreService().findPlayerRoomId(playerId).orElse(null);
            if (roomId == null) {
                return OptionalLong.empty();
            }
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            if (state == null) {
                return OptionalLong.empty();
            }
            Long ready = state.getDeployReadyTicks().get(playerId);
            return ready == null ? OptionalLong.empty() : OptionalLong.of(ready);
        } catch (Throwable t) {
            return OptionalLong.empty();
        }
    }

    /**
     * 玩家是否处于死亡/重生/部署流程中（确认死亡倒计时、等待可部署、落点传送，三段任一即为真）。
     *
     * <p>外部驱动者靠它区分"流程正在推进，等着就好"与"根本不在流程里"：只有后者才需要告警
     * 或重新发起流程。{@link #deployReadyTick} 只覆盖中间那一段，缺了这个方法会把
     * "倒计时中"和"已经落点、正在传送"误判成卡死。
     */
    static boolean inRespawnFlow(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return false;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.coreService().findPlayerRoomId(playerId).orElse(null);
            if (roomId == null) {
                return false;
            }
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            return state != null && state.isInRespawnFlow(playerId);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 缩短倒地剩余时间（bot 用于"放弃救援、尽快重新部署"）。
     *
     * @param multiplier 0 表示立即到期；1 表示不改变
     * @return true 表示该玩家当前确实在倒地中且已被调整
     */
    static boolean shortenDowned(MinecraftServer server, UUID playerId, double multiplier) {
        if (server == null || playerId == null) {
            return false;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            String roomId = manager.coreService().findPlayerRoomId(playerId).orElse(null);
            if (roomId == null) {
                return false;
            }
            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            if (state == null) {
                return false;
            }
            Long expire = state.getDownedExpireTicks().get(playerId);
            if (expire == null) {
                return false;
            }
            long now = server.getTickCount();
            long remaining = Math.max(0L, expire - now);
            double factor = Math.max(0.0D, Math.min(1.0D, multiplier));
            long shortened = now + (long) Math.floor(remaining * factor);
            state.getDownedExpireTicks().put(playerId, Math.max(now, shortened));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
