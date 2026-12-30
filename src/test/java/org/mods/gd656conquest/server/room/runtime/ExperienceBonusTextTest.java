package org.mods.gd656conquest.server.room.runtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * GD656Mods: 对局结算加成后缀文本的语义锁定。
 *
 * <p>两个倍率都为 1 时不显示任何附加内容; 同时生效时用竖线 {@code |} 分隔,
 * 整段后缀(含括号与分隔符)由调用方统一按金色渲染。
 */
class ExperienceBonusTextTest {

    @Test
    void 两个倍率都为1时不显示附加内容() {
        assertEquals("", ExperienceBonusText.suffix("双倍经验活动", 1.0D, 1.0D));
        assertEquals("", ExperienceBonusText.suffix(null, 1.0D, 1.0D));
    }

    @Test
    void 仅活动倍率时保持现有文案() {
        assertEquals("双倍经验活动 ×2", ExperienceBonusText.suffix("双倍经验活动", 2.0D, 1.0D));
        assertEquals("×2", ExperienceBonusText.suffix("   ", 2.0D, 1.0D));
    }

    @Test
    void 仅房间倍率时按大小显示对局加成或对局限制() {
        assertEquals("对局加成 ×1.50", ExperienceBonusText.suffix("双倍经验活动", 1.0D, 1.5D));
        assertEquals("对局加成 ×2", ExperienceBonusText.suffix("双倍经验活动", 1.0D, 2.0D));
        assertEquals("对局限制 ×0.50", ExperienceBonusText.suffix("双倍经验活动", 1.0D, 0.5D));
    }

    @Test
    void 房间倍率文案边界() {
        assertEquals("对局限制", ExperienceBonusText.roomMultiplierLabel(0.99D));
        assertEquals("对局限制", ExperienceBonusText.roomMultiplierLabel(0.5D));
        assertEquals("对局加成", ExperienceBonusText.roomMultiplierLabel(1.01D));
        assertEquals("对局加成", ExperienceBonusText.roomMultiplierLabel(2.0D));
    }

    @Test
    void 两个倍率同时生效时用竖线分隔() {
        assertEquals(
            "双倍经验活动 ×2 | 对局加成 ×1.50",
            ExperienceBonusText.suffix("双倍经验活动", 2.0D, 1.5D)
        );
        assertEquals(
            "×2 | 对局限制 ×0.50",
            ExperienceBonusText.suffix("", 2.0D, 0.5D)
        );
        assertEquals('|', ExperienceBonusText.SEPARATOR.charAt(1));
    }

    @Test
    void 倍率显示整数不带小数点小数保留两位() {
        assertEquals("2", ExperienceBonusText.formatMultiplier(2.0D));
        assertEquals("1.50", ExperienceBonusText.formatMultiplier(1.5D));
        assertEquals("1.33", ExperienceBonusText.formatMultiplier(1.333D));
    }
}
