package org.mods.gd656conquest.server.botsapi;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.mods.gd656conquest.server.room.entry.RoomCoreRuntimeManager;

/**
 * 面向"外部驱动者"（bot 模组）的对局门面。
 *
 * <p>存在意义：bot 模组只能看到这一个类，不需要知道 {@code RoomCoreRuntimeManager}、
 * {@code RunningRuntimeState}、{@code RoomPlayerLoadoutService} 等内部结构；
 * 内核改这些内部实现时，只需要保证本类的签名不变。
 *
 * <p>本类只做转发，实现按职责拆在同包的几个类里：
 * <ul>
 *   <li>{@link BotKernelQuery}：只读查询（房间、阵营、人数、运行态事实、维度）；</li>
 *   <li>{@link BotKernelLifecycle}：进场 / 离场 / 等级；</li>
 *   <li>{@link BotKernelDeploy}：部署点、选点、确认落点、部署流程状态、倒地加速；</li>
 *   <li>{@link BotKernelMatch}：对局结算。</li>
 * </ul>
 *
 * <p>契约：
 * <ul>
 *   <li>所有方法只表达意图，失败返回 {@code false} / {@code Optional.empty()}，<b>不抛异常</b>；</li>
 *   <li>不改变任何"对局规则"（不判胜负、不改据点、不动计分）；</li>
 *   <li>只做三件事：登记参与者、发放配装、驱动部署流程。</li>
 * </ul>
 */
public final class BotKernelSupport {

    private BotKernelSupport() {
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /** 当前可加入的对局 id（匹配中 / 运行中）。 */
    public static List<String> joinableRoomIds(MinecraftServer server) {
        return BotKernelQuery.joinableRoomIds(server);
    }

    /** 玩家当前所在的对局；不在任何对局时返回空。 */
    public static Optional<String> roomOf(MinecraftServer server, UUID playerId) {
        return BotKernelQuery.roomOf(server, playerId);
    }

    /** 对局生命周期名（{@code MATCHING} / {@code RUNNING} / {@code ENDING} / ...）；查不到返回空串。 */
    public static String phaseOf(MinecraftServer server, String roomId) {
        return BotKernelQuery.phaseOf(server, roomId);
    }

    /** 玩家当前阵营（队列或对局内）；都没有时返回空。 */
    public static Optional<String> teamOf(MinecraftServer server, UUID playerId) {
        return BotKernelQuery.teamOf(server, playerId);
    }

    public static Optional<String> playerClassOf(MinecraftServer server, UUID playerId) {
        return BotKernelQuery.playerClassOf(server, playerId);
    }

    /** 对局所在维度；查不到返回空。bot 实体必须在正确维度里创建。 */
    public static Optional<ServerLevel> levelOf(MinecraftServer server, String roomId) {
        return BotKernelQuery.levelOf(server, roomId);
    }

    /** 玩家当前的运行态事实（供外部驱动者推导自己的状态机）。 */
    public static BotKernelPlayerFacts factsOf(MinecraftServer server, UUID playerId) {
        return BotKernelQuery.factsOf(server, playerId);
    }

    /** 该对局该阵营的人数上限（配置值）。查不到返回 0。 */
    public static int capacityOf(MinecraftServer server, String roomId, String teamRaw) {
        return BotKernelQuery.capacityOf(server, roomId, teamRaw);
    }

    /** 该对局该阵营当前占位人数（真人与 bot 都算）。 */
    public static int countInMatch(MinecraftServer server, String roomId, String teamRaw) {
        return BotKernelQuery.countInMatch(server, roomId, teamRaw);
    }

    /** 某阵营内在线真实玩家数量（不含 bot）。 */
    public static int countHumans(MinecraftServer server, String matchId, String teamRaw) {
        return BotKernelQuery.countHumans(server, matchId, teamRaw);
    }

    /** 该对局内在线真实玩家数量（不含 bot、不含掉线待重连的人）。 */
    public static int countHumans(MinecraftServer server, String roomId) {
        return BotKernelQuery.countHumans(server, roomId);
    }

    /**
     * 该对局<b>开局快照</b>的 AI 导航图文件名（含 {@code .json}）；空串表示未配置。
     *
     * <p>快照在对局进入 RUNNING 的瞬间取一次，此后房间配置再改也不影响已在进行的对局。
     * 查不到房间/运行态时返回空串（不抛异常）。
     */
    public static String navMapOf(MinecraftServer server, String roomId) {
        return BotKernelQuery.navMapOf(server, roomId);
    }

    /** Running conquest objective data; absent for unsupported modes or unavailable matches. */
    public static Optional<BotKernelObjectiveSnapshot> objectiveSnapshot(MinecraftServer server, String roomId) {
        return BotKernelObjectives.snapshot(server, roomId);
    }

    public static Optional<BotKernelBreakthroughSnapshot> breakthroughSnapshot(MinecraftServer server, String roomId) {
        return BotKernelObjectives.breakthrough(server, roomId);
    }

    /** The actual capture block occupied by the player, if any. */
    public static Optional<String> playerObjective(MinecraftServer server, UUID playerId) {
        return BotKernelObjectives.playerObjective(server, playerId);
    }

    /** The objective that would contain this player's bounding box at the requested position. */
    public static Optional<String> playerObjectiveAt(MinecraftServer server, UUID playerId,
                                                     net.minecraft.world.phys.Vec3 position) {
        return BotKernelObjectives.playerObjectiveAt(server, playerId, position);
    }

    public static boolean canAttack(MinecraftServer server, UUID attackerId, UUID targetId) {
        return BotKernelCombat.canAttack(server, attackerId, targetId);
    }

    public static int findSupply(MinecraftServer server, UUID playerId, String kind) {
        return BotKernelSupplies.find(server, playerId, kind);
    }

    public static boolean useSupply(MinecraftServer server, UUID playerId, String kind) {
        return BotKernelSupplies.use(server, playerId, kind);
    }

    public static boolean hasUsableSquadBeacon(MinecraftServer server, UUID playerId) {
        ServerPlayer player = server == null || playerId == null
                ? null : server.getPlayerList().getPlayer(playerId);
        return player != null && RoomCoreRuntimeManager.of(server).hasUsableSquadBeacon(player);
    }

    public static boolean canSupport(MinecraftServer server, UUID giverId, UUID receiverId) {
        return BotKernelSupplies.canSupport(server, giverId, receiverId);
    }

    public static boolean giveSupply(MinecraftServer server, UUID giverId, UUID receiverId, String kind) {
        return BotKernelSupplies.give(server, giverId, receiverId, kind);
    }

    public static UUID latestBoxThrow(MinecraftServer server, UUID ownerId, String kind) {
        return BotKernelSupplies.latestBoxThrow(server, ownerId, kind);
    }

    public static int boxStatus(MinecraftServer server, UUID ownerId, UUID receiverId, String kind, UUID item) {
        return BotKernelSupplies.boxStatus(server, ownerId, receiverId, kind, item);
    }

    public static boolean useNearbyAmmoBox(MinecraftServer server, UUID playerId) {
        return BotKernelSupplies.nearbyAmmo(server, playerId);
    }

    /** 0 = ineligible, 1 = squad rescue, 2 = assault rescue. */
    public static int rescueEligibility(MinecraftServer server, UUID rescuer, UUID target) {
        return BotKernelRescue.eligible(server, rescuer, target);
    }

    public static long rescueRemaining(MinecraftServer server, UUID rescuer, UUID target) {
        return BotKernelRescue.remaining(server, rescuer, target);
    }

    public static boolean notifyRescue(MinecraftServer server, UUID rescuer, UUID target) {
        return BotKernelRescue.notify(server, rescuer, target);
    }

    public static boolean startRescue(MinecraftServer server, UUID rescuer, UUID target) {
        return BotKernelRescue.start(server, rescuer, target);
    }

    public static int rescueStatus(MinecraftServer server, UUID rescuer, UUID target) {
        return BotKernelRescue.status(server, rescuer, target);
    }

    public static boolean stopRescue(MinecraftServer server, UUID rescuer, UUID target) {
        return BotKernelRescue.stop(server, rescuer, target);
    }

    public static boolean isBeingRescued(MinecraftServer server, UUID target) {
        return BotKernelRescue.beingRescued(server, target);
    }

    // ------------------------------------------------------------------
    // 进场 / 离场 / 等级
    // ------------------------------------------------------------------

    /**
     * 让一个已经存在于玩家列表里的玩家进入对局。
     *
     * <p>内核负责：阵营登记、配装发放、部署流程、计分板队伍同步。
     * 调用方只保证"这个玩家实体存在且在世界里"。
     *
     * @return true 表示已进入；false 表示对局不存在/已满/阶段不允许，且未改变任何状态
     */
    public static boolean join(MinecraftServer server, ServerPlayer player, String roomId, String teamRaw) {
        return BotKernelLifecycle.join(server, player, roomId, teamRaw);
    }

    /** 让玩家离开当前对局（队列与参与者表都摘干净）。玩家实体本身由调用方移除。 */
    public static boolean leave(MinecraftServer server, UUID playerId) {
        return BotKernelLifecycle.leave(server, playerId);
    }

    /** 把玩家等级写成指定值（按 UUID 查在线玩家）；内核按自己的上限截断。 */
    public static boolean setLevel(MinecraftServer server, UUID playerId, int level) {
        return BotKernelLifecycle.setLevel(server, playerId, level);
    }

    /** 把玩家等级写成指定值；内核会按房间上限截断。 */
    public static boolean setLevel(ServerPlayer player, int level) {
        return BotKernelLifecycle.setLevel(player, level);
    }

    /**
     * 强制按随机兵种重发配装（不看房间的 {@code enableRandomLoadout} 开关）。
     *
     * <p>给没有客户端的驱动者用：每次重生后调一次，就能拿到"随机兵种 + 按限制随机抽满槽位"的装备。
     * 抽取规则与房间随机完全一致，不在这里另算一套。
     *
     * @return true 表示已重发；false 表示不在对局内/拿不到实体，未改变任何状态
     */
    public static boolean forceRandomLoadout(MinecraftServer server, UUID playerId) {
        return BotKernelLoadout.forceRandomLoadout(server, playerId);
    }

    /**
     * 该对局每个阵营还缺多少 bot（正数 = 缺、负数 = 超编、0 = 刚好）。
     *
     * <p>目标人数未启用、对局未在运行、或不是征服房间时返回空表——调用方据此不补也不退。
     */
    public static java.util.Map<String, Integer> botFillNeeds(MinecraftServer server, String matchId) {
        return BotKernelFill.botFillNeeds(server, matchId);
    }

    // ------------------------------------------------------------------
    // 部署
    // ------------------------------------------------------------------

    /**
     * 当前可选的部署点。
     *
     * <p>"选哪个"是 bot 的决策（后续按战况挑最佳），内核只负责给出选项。
     * M1 只有大本营；据点、队友、载具等在后续阶段由实现自行补上，调用方无需改动。
     */
    public static List<BotKernelDeployOption> deployOptions(MinecraftServer server, UUID playerId) {
        return BotKernelDeploy.deployOptions(server, playerId);
    }

    /**
     * 选择部署点：把 {@link BotKernelDeployOption#id()} 交给内核<b>记录下来</b>。
     *
     * <p>只表达意图，不会让玩家真的上场——真部署见 {@link #confirmDeploy}。
     */
    public static boolean selectDeploy(MinecraftServer server, UUID playerId, String optionId) {
        return BotKernelDeploy.selectDeploy(server, playerId, optionId);
    }

    /**
     * 确认部署：让内核按当前选择真正落点（等价于真人在部署界面按下"部署"）。
     *
     * @return true 表示内核这次真的开始落点/传送；false 表示条件不满足，
     *         或内核只把这次调用当成"记录选择"（需要按自己的节奏重试）
     */
    public static boolean confirmDeploy(MinecraftServer server, UUID playerId) {
        return BotKernelDeploy.confirmDeploy(server, playerId);
    }

    /**
     * 该玩家的"可部署时刻"（部署冷却到期的 tick）。
     *
     * @return 空表示当前不在"等待可部署"这一段；有值时与服务器当前 tick 比较，
     *         {@code <=} 当前 tick 即表示可以部署
     */
    public static OptionalLong deployReadyTick(MinecraftServer server, UUID playerId) {
        return BotKernelDeploy.deployReadyTick(server, playerId);
    }

    /**
     * 玩家是否处于死亡/重生/部署流程中（确认死亡倒计时、等待可部署、落点传送，三段任一）。
     *
     * <p>{@link #deployReadyTick} 只在"等待可部署"那一段有值；光看它会把另外两段
     * （还没到可部署时刻、已经落点正在传送）误判成流程断了。
     */
    public static boolean inRespawnFlow(MinecraftServer server, UUID playerId) {
        return BotKernelDeploy.inRespawnFlow(server, playerId);
    }

    /**
     * 缩短倒地剩余时间（bot 用它放弃救援、尽快重新部署）。
     *
     * @param multiplier 0 = 立刻到期，1 = 不变
     * @return true 表示该玩家确实在倒地中且已被调整
     */
    public static boolean shortenDowned(MinecraftServer server, UUID playerId, double multiplier) {
        return BotKernelDeploy.shortenDowned(server, playerId, multiplier);
    }

    // ------------------------------------------------------------------
    // 结算
    // ------------------------------------------------------------------

    /** 请求结束一局对局；必须走内核的结算入口，否则房间会卡在运行中。 */
    public static boolean endMatch(MinecraftServer server, String roomId, String reason) {
        return BotKernelMatch.endMatch(server, roomId, reason);
    }
}
