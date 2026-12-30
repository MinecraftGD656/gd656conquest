package org.mods.gd656conquest.server.player.level;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * GD656Mods: 对局结算加分公式的倍率语义锁定。
 *
 * <p>房间配置 {@code commonConfig.settlementScoreMultiplier} 在服务器活动倍率基础上再乘一次;
 * 为 1.0 时与旧公式完全一致, 且只做一次四舍五入。
 */
class PlayerLevelServiceRewardTest {

    @Test
    void 房间倍率为1时与现有效果一致() {
        PlayerLevelService.Formula formula = PlayerLevelService.previewFormula(
            new PlayerLevelService.MatchStats(137, 0, 0, 0, 600, 0),
            PlayerLevelService.MatchOutcome.WIN,
            1.0D,
            1.0D
        );
        assertEquals(137, formula.score());
        assertEquals(0.685D, formula.scoreFactorPart(), 1.0E-9D);
        assertEquals(7, formula.extraPart());
        assertEquals(7.685D, formula.rawTotal(), 1.0E-9D);
        assertEquals(8, formula.total());
        assertEquals(1.0D, formula.activityMultiplier(), 0.0D);
        assertEquals(1.0D, formula.roomMultiplier(), 0.0D);
    }

    @Test
    void 房间倍率在活动倍率基础上再乘且只取整一次() {
        // base = 137 * 0.005 = 0.685; extra = 7(胜利) + 10(名次附加) = 17
        // rawTotal = (0.685 + 17) * 2.0 * 1.5 = 53.055 -> total = 53
        PlayerLevelService.Formula formula = PlayerLevelService.previewFormula(
            new PlayerLevelService.MatchStats(137, 0, 0, 0, 600, 10),
            PlayerLevelService.MatchOutcome.WIN,
            2.0D,
            1.5D
        );
        assertEquals(0.685D, formula.scoreFactorPart(), 1.0E-9D);
        assertEquals(17, formula.extraPart());
        assertEquals(53.055D, formula.rawTotal(), 1.0E-9D);
        assertEquals(53, formula.total());
        assertEquals(2.0D, formula.activityMultiplier(), 0.0D);
        assertEquals(1.5D, formula.roomMultiplier(), 0.0D);
    }

    @Test
    void 房间倍率非法时回落到1() {
        PlayerLevelService.MatchStats stats = new PlayerLevelService.MatchStats(200, 0, 0, 0, 600, 0);
        for (double roomMultiplier : new double[] { 0.0D, -5.0D, Double.NaN, Double.POSITIVE_INFINITY }) {
            PlayerLevelService.Formula formula = PlayerLevelService.previewFormula(
                stats,
                PlayerLevelService.MatchOutcome.WIN,
                1.0D,
                roomMultiplier
            );
            // base = 200 * 0.005 = 1.0; extra = 7; rawTotal = 8.0
            assertEquals(8.0D, formula.rawTotal(), 1.0E-9D);
            assertEquals(8, formula.total());
            assertEquals(1.0D, formula.roomMultiplier(), 0.0D);
        }
    }

    @Test
    void 失败与平局额外分为4胜利为7() {
        PlayerLevelService.MatchStats stats = new PlayerLevelService.MatchStats(0, 0, 0, 0, 600, 0);
        assertEquals(7, PlayerLevelService.previewFormula(
            stats, PlayerLevelService.MatchOutcome.WIN, 1.0D, 1.0D).extraPart());
        assertEquals(4, PlayerLevelService.previewFormula(
            stats, PlayerLevelService.MatchOutcome.LOSE, 1.0D, 1.0D).extraPart());
        assertEquals(4, PlayerLevelService.previewFormula(
            stats, PlayerLevelService.MatchOutcome.DRAW, 1.0D, 1.0D).extraPart());
    }

    @Test
    void 极大房间倍率不会使结算经验溢出为负数() {
        PlayerLevelService.Formula formula = PlayerLevelService.previewFormula(
            new PlayerLevelService.MatchStats(137, 0, 0, 0, 600, 0),
            PlayerLevelService.MatchOutcome.WIN,
            1.0D,
            1.0E30D
        );
        assertEquals(Integer.MAX_VALUE, formula.total());
    }
}
