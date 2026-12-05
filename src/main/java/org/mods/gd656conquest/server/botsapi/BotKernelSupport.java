package org.mods.gd656conquest.server.botsapi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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
 * 面向"外部驱动者"（bot 模组）的对局门面。
 *
 * <p>存在意义：bot 模组只能看到这一个类，不需要知道 {@code RoomCoreRuntimeManager}、
 * {@code RunningRuntimeState}、{@code RoomPlayerLoadoutService} 等内部结构；
 * 内核改这些内部实现时，只需要保证本类的签名不变。
 *
 * <p>契约：
 * <ul>
 *   <li>所有方法只表达意图，失败返回 {@code false} / {@code Optional.empty()}，<b>不抛异常</b>；</li>
 *   <li>不改变任何"对局规则"（不判胜负、不改据点、不动计分）；</li>
 *   <li>只做三件事：登记参与者、发放配装、驱动部署流程。</li>
 * </ul>
 */
public final class BotKernelSupport {

    /** 可加入的对局状态：匹配中、运行中。ENDING 及以后不允许加入。 */
    private static final List<RoomLifecycleState> JOINABLE =
            List.of(RoomLifecycleState.MATCHING, RoomLifecycleState.RUNNING);

    private BotKernelSupport() {
    }

    /**
     * 一个可选的部署点。
     *
     * @param id    稳定标识，交给 {@link #deploy} 使用（例如 {@code team:CAMP_A}）
     * @param kind  粗分类：{@code BASE} / {@code POINT} / {@code SQUADMATE} / {@code VEHICLE}
     * @param label 给日志与调试用的展示名
     */
    public record DeployOption(String id, String kind, String label) {
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /** 当前可加入的对局 id（匹配中 / 运行中）。 */
    public static List<String> joinableRoomIds(MinecraftServer server) {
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
    public static Optional<String> roomOf(MinecraftServer server, UUID playerId) {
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
    public static String phaseOf(MinecraftServer server, String roomId) {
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
    public static Optional<String> teamOf(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return Optional.empty();
        }
        try {
            return RoomCoreRuntimeManager.of(server).findCurrentTeam(playerId).map(Enum::name);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    // ------------------------------------------------------------------
    // 进场 / 离场
    // ------------------------------------------------------------------

    /**
     * 让一个已经存在于玩家列表里的玩家进入对局。
     *
     * <p>顺序固定（与内核自己的进房路径一致）：绑定房间 → 登记参与者 → 发配装 → 启动部署 → 同步计分板。
     *
     * <p>匹配中：登记到匹配队列（内核靠它计人数、决定开局）。
     * 运行中：登记到对局参与者，并摘掉可能残留的队列条目（残留会让内核判定其无敌）。
     */
    public static boolean join(MinecraftServer server, ServerPlayer player, String roomId, String teamRaw) {
        if (server == null || player == null || roomId == null) {
            return false;
        }
        try {
            RoomCoreRuntimeManager manager = RoomCoreRuntimeManager.of(server);
            RoomDefinition room = manager.findRoom(roomId).orElse(null);
            if (room == null || !JOINABLE.contains(room.lifecycleState())) {
                return false;
            }
            RoomTeamId team = parseTeam(teamRaw);
            if (team == null) {
                return false;
            }
            if (!room.commonConfig().matchingConfig().enabledTeams().contains(team)) {
                return false;
            }

            UUID playerId = player.getUUID();
            RoomCoreService core = manager.coreService();
            core.bindPlayerToRoom(playerId, roomId);

            RunningRuntimeState state = manager.findRunningState(roomId).orElse(null);
            MatchingRuntimeState matching = manager.findMatchingState(roomId).orElse(null);

            if (room.lifecycleState() == RoomLifecycleState.MATCHING) {
                if (matching != null) {
                    matching.getQueuePlayers().add(playerId);
                    matching.getQueueTeams().put(playerId, team);
                }
            } else {
                if (matching != null) {
                    matching.getQueuePlayers().remove(playerId);
                    matching.getQueueTeams().remove(playerId);
                }
                if (state != null) {
                    state.addRoomPlayer(playerId, team);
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
    public static boolean leave(MinecraftServer server, UUID playerId) {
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
                state.clearRespawnFlow(playerId);
                state.removeRoomPlayer(playerId);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // 部署
    // ------------------------------------------------------------------

    /**
     * 当前可选的部署点。
     *
     * <p>M1 只返回本阵营大本营；据点、队友、载具等类型在后续阶段加入，
     * 调用方不需要改（只多出几个 {@link DeployOption}）。
     */
    public static List<DeployOption> deployOptions(MinecraftServer server, UUID playerId) {
        List<DeployOption> out = new ArrayList<>();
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
            String label = team == RoomTeamId.CAMP_A
                    ? room.commonConfig().campADisplayName()
                    : room.commonConfig().campBDisplayName();
            out.add(new DeployOption("team:" + team.name(), "BASE", label + " 大本营"));
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 按 {@link DeployOption#id()} 执行部署（例如 {@code team:CAMP_A}）。 */
    public static boolean deploy(MinecraftServer server, UUID playerId, String optionId) {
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

    // ------------------------------------------------------------------
    // 等级（外部驱动者用来绕开装备等级限制）
    // ------------------------------------------------------------------

    /** 对局所在维度；查不到返回空。bot 实体必须在正确维度里创建。 */
    public static Optional<net.minecraft.server.level.ServerLevel> levelOf(MinecraftServer server, String roomId) {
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

    /** 玩家当前的运行态事实（供外部驱动者推导自己的状态机）。 */
    public record PlayerFacts(
            String roomId,
            String phase,
            boolean inDeploy,
            boolean downed,
            boolean alive,
            boolean spectator
    ) {
        public static final PlayerFacts NONE = new PlayerFacts("", "", false, false, false, false);
    }

    /**
     * 玩家当前运行态事实。
     *
     * <p>{@code inDeploy} 覆盖"在复活/部署流程里"与"旁观中"两种情况——对 bot 来说
     * 这两种都意味着"还没上场"。
     */
    public static PlayerFacts factsOf(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return PlayerFacts.NONE;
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
            return new PlayerFacts(roomId, phase, inDeploy || spectator || player == null, downed, alive, spectator);
        } catch (Throwable t) {
            return PlayerFacts.NONE;
        }
    }

    /** 把玩家等级写成指定值（按 UUID 查在线玩家）。 */
    public static boolean setLevel(MinecraftServer server, UUID playerId, int level) {
        if (server == null || playerId == null) {
            return false;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        return player != null && setLevel(player, level);
    }

    /** 把玩家等级写成指定值；内核会按房间上限截断。 */
    public static boolean setLevel(ServerPlayer player, int level) {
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

    // ------------------------------------------------------------------

    private static RoomTeamId parseTeam(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim().toUpperCase(Locale.ROOT);
        if (v.equals("A") || v.equals("CAMPA") || v.equals("CAMP_A") || v.equals("RED")) {
            return RoomTeamId.CAMP_A;
        }
        if (v.equals("B") || v.equals("CAMPB") || v.equals("CAMP_B") || v.equals("BLUE")) {
            return RoomTeamId.CAMP_B;
        }
        return null;
    }
}
