package org.mods.gd656conquest.server.room.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * GD656Mods: 对局结算「分数加成 / 额外加成」行尾的倍率后缀文本（纯文本，不含颜色）。
 *
 * <p>两个倍率部分用竖线 {@code |} 分隔，整段后缀由调用方统一按金色渲染，
 * 因此分隔符与括号颜色一致。
 * 房间倍率小于 1 时前缀为「对局限制」，大于 1 时为「对局加成」，等于 1 时不显示。
 */
final class ExperienceBonusText {
    /** 房间倍率小于 1 时的后缀前缀。 */
    static final String ROOM_LIMIT_LABEL = "对局限制";
    /** 房间倍率大于 1 时的后缀前缀。 */
    static final String ROOM_BONUS_LABEL = "对局加成";
    /** 两个倍率部分之间的分隔符（竖线，前后各一个空格）。 */
    static final String SEPARATOR = " | ";

    private ExperienceBonusText() {
    }

    /**
     * 生成不带括号、不带颜色的后缀文本。
     * 活动倍率、房间倍率都为 1 时返回空串（调用方据此不显示任何附加内容）。
     */
    static String suffix(String activityDescription, double activityMultiplier, double roomMultiplier) {
        List<String> parts = new ArrayList<>(2);
        if (isEffective(activityMultiplier)) {
            String factor = formatMultiplier(activityMultiplier);
            parts.add(activityDescription == null || activityDescription.isBlank()
                ? "×" + factor
                : activityDescription.trim() + " ×" + factor);
        }
        if (isEffective(roomMultiplier)) {
            parts.add(roomMultiplierLabel(roomMultiplier) + " ×" + formatMultiplier(roomMultiplier));
        }
        return String.join(SEPARATOR, parts);
    }

    /** 房间倍率文案：小于 1 为「对局限制」，大于 1 为「对局加成」（等于 1 时不显示，见 isEffective）。 */
    static String roomMultiplierLabel(double roomMultiplier) {
        return roomMultiplier < 1.0D ? ROOM_LIMIT_LABEL : ROOM_BONUS_LABEL;
    }

    /** 倍率等于 1（含浮点误差）时不产生可见内容。 */
    static boolean isEffective(double multiplier) {
        return Math.abs(multiplier - 1.0D) >= 1.0E-6D;
    }

    /** 倍率显示：整数不带小数点，否则保留两位小数。 */
    static String formatMultiplier(double multiplier) {
        if (Math.abs(multiplier - Math.rint(multiplier)) < 1.0E-6D) {
            return String.valueOf((long) Math.rint(multiplier));
        }
        return String.format(Locale.ROOT, "%.2f", multiplier);
    }
}
