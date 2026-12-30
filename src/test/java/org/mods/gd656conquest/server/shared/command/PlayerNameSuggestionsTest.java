package org.mods.gd656conquest.server.shared.command;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: 玩家名补全里"剔除 UUID 条目"这条规则的回归。
 *
 * <p>背景: 玩家没有名字记录时, 写入端会用 UUID 字符串兜底, 于是补全列表里会混进 UUID。
 * UUID 是数据键不是玩家名, 出现在补全里只会让管理员误选。
 */
class PlayerNameSuggestionsTest {
    private static final String UUID_LOWER = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
    private static final String UUID_UPPER = "069A79F4-44E9-4726-A5BE-FCA90E38AAF5";

    @Test
    void recognisesUuidFormats() {
        assertTrue(PlayerNameSuggestions.isUuidLike(UUID_LOWER));
        assertTrue(PlayerNameSuggestions.isUuidLike(UUID_UPPER));
        assertTrue(PlayerNameSuggestions.isUuidLike("  " + UUID_LOWER + "  "), "带空白也应识别(内部 trim)");
    }

    @Test
    void doesNotMistakeShortNamesForUuid() {
        // 关键: 不能用 UUID.fromString 试探 —— 它对 1-1-1-1-1 也会"解析成功"(自动补零)
        assertFalse(PlayerNameSuggestions.isUuidLike("1-1-1-1-1"));
        assertFalse(PlayerNameSuggestions.isUuidLike("Notch"));
        assertFalse(PlayerNameSuggestions.isUuidLike("Steve_01"));
        assertFalse(PlayerNameSuggestions.isUuidLike(""));
        assertFalse(PlayerNameSuggestions.isUuidLike(null));
        assertFalse(PlayerNameSuggestions.isUuidLike("069a79f444e94726a5befca90e38aaf5"), "无连字符不算");
    }

    @Test
    void sanitizeDropsUuidBlankAndNull() {
        List<String> sanitized = PlayerNameSuggestions.sanitize(List.of(
            "Notch",
            UUID_LOWER,
            "   ",
            "  Steve  ",
            UUID_UPPER
        ));

        assertEquals(List.of("Notch", "Steve"), sanitized);
    }

    @Test
    void sanitizeHandlesEmptyInput() {
        assertTrue(PlayerNameSuggestions.sanitize(null).isEmpty());
        assertTrue(PlayerNameSuggestions.sanitize(List.of()).isEmpty());
        assertTrue(PlayerNameSuggestions.sanitize(List.of(UUID_LOWER, " ")).isEmpty());
    }
}
