package org.mods.gd656conquest.server.room.runtime;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * GD656Mods: 阵营内小队(squad)分配规则的回归。
 *
 * <p>锁定两条约定:
 * <ul>
 *     <li>整组(party)必须找到"剩余空位 &ge; 组人数"的小队 —— 已满的小队不算空位;
 *         已知小队都放不下时会开一个全新的空小队; 只有"组人数超过单队上限"才返回空串
 *         (由调用方退化为逐个落位), 绝不把整组塞进半满小队造成超员;</li>
 *     <li>单人落位挑第一个未满的小队。</li>
 * </ul>
 */
class RoomSquadAssignmentServiceTest {
    private static Map<String, Integer> counts(Object... pairs) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put((String) pairs[i], (Integer) pairs[i + 1]);
        }
        return map;
    }

    @Test
    void groupSkipsSquadWithoutEnoughFreeSlots() {
        // 复现原始问题: A 满 4、B 有 3, 4 人组必须去 C, 而不是塞进 B 变成 7 人
        assertEquals("C", RoomSquadAssignmentService.chooseGroupSquadLabel(counts("A", 4, "B", 3), 4));
    }

    @Test
    void groupTakesFirstSquadWithEnoughRoom() {
        assertEquals("A", RoomSquadAssignmentService.chooseGroupSquadLabel(counts(), 4));
        assertEquals("A", RoomSquadAssignmentService.chooseGroupSquadLabel(counts("A", 0), 4));
        assertEquals("A", RoomSquadAssignmentService.chooseGroupSquadLabel(counts("A", 2), 2), "刚好放得下");
        assertEquals("B", RoomSquadAssignmentService.chooseGroupSquadLabel(counts("A", 2), 3), "A 只剩 2 个位置");
        assertEquals("B", RoomSquadAssignmentService.chooseGroupSquadLabel(counts("A", 4), 3), "A 已满则顺延");
    }

    @Test
    void groupOpensFreshSquadWhenKnownOnesAreFull() {
        // 已满的小队不算"空闲位置"; A/B 满时用新的空小队 C
        assertEquals("C", RoomSquadAssignmentService.chooseGroupSquadLabel(counts("A", 4, "B", 4), 1));
        assertEquals("D", RoomSquadAssignmentService.chooseGroupSquadLabel(counts("A", 4, "B", 4, "C", 4), 4));
    }

    @Test
    void groupReturnsEmptyOnlyWhenGroupExceedsSquadCapacity() {
        assertEquals("", RoomSquadAssignmentService.chooseGroupSquadLabel(counts(), 5), "组人数超过单队上限");
        assertEquals("", RoomSquadAssignmentService.chooseGroupSquadLabel(counts("A", 3), 5));
        assertEquals("A", RoomSquadAssignmentService.chooseGroupSquadLabel(counts(), 0), "非法组人数按 1 处理");
    }

    @Test
    void singleTakesFirstSquadWithAnyFreeSlot() {
        assertEquals("A", RoomSquadAssignmentService.chooseSingleSquadLabel(counts()));
        assertEquals("A", RoomSquadAssignmentService.chooseSingleSquadLabel(counts("A", 1, "C", 1)), "未满优先");
        assertEquals("B", RoomSquadAssignmentService.chooseSingleSquadLabel(counts("A", 4, "B", 3)));
        assertEquals("C", RoomSquadAssignmentService.chooseSingleSquadLabel(counts("A", 4, "B", 4)));
        assertEquals("B", RoomSquadAssignmentService.chooseSingleSquadLabel(counts("A", 4, "C", 4)), "label 稀疏时用空档 B");
    }

    @Test
    void singleOpensNewLabelWhenEverythingIsFull() {
        assertEquals("E", RoomSquadAssignmentService.chooseSingleSquadLabel(counts("A", 4, "B", 4, "C", 4, "D", 4)));
    }

    @Test
    void squadSizeIsFour() {
        assertEquals(4, RoomSquadAssignmentService.SQUAD_SIZE);
    }
}
