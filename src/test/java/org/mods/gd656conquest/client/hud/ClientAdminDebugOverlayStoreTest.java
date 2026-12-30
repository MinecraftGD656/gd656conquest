package org.mods.gd656conquest.client.hud;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.common.overlay.AdminDebugOverlayProtocol;
import org.mods.gd656conquest.common.overlay.AdminDebugOverlayRowTable;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: 客户端行表(基线分片 + 增量)的回归。
 * 这里只依赖纯逻辑类, 不触碰任何 MC 类型, 因此可以脱离游戏运行。
 */
class ClientAdminDebugOverlayStoreTest {
    private static final String ROW_CAPTURE_A = "C,A,100,64,-200,N,N,50.0,5o6N54K5";
    private static final String ROW_CAPTURE_B = "C,B,300,64,-200,T,N,50.0,5o6N54K5";
    private static final String ROW_BOUNDARY = "B,N,1,64,2,N,N,0.0,cG9seQ";

    @BeforeEach
    void resetStore() {
        ClientAdminDebugOverlayStore.reset();
        ClientHudDebugState.reset();
    }

    @Test
    void baselineChunksAreReassembledInOrder() {
        Map<String, String> table = new LinkedHashMap<>();
        table.put("C|A", ROW_CAPTURE_A);
        table.put("C|B", ROW_CAPTURE_B);
        table.put("B|N|poly", ROW_BOUNDARY + ";" + ROW_BOUNDARY);
        String blob = AdminDebugOverlayRowTable.encodeEntries(table);
        int limit = 40;
        java.util.List<String> chunks = AdminDebugOverlayRowTable.chunk(blob, limit);
        assertTrue(chunks.size() > 1, "测试前提: 该行表必须被切成多片");

        for (int index = 0; index < chunks.size(); index++) {
            ClientAdminDebugOverlayStore.handle(
                AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK,
                7,
                index,
                chunks.size(),
                chunks.get(index),
                ""
            );
        }

        assertEquals(table, ClientAdminDebugOverlayStore.currentRows());
        assertEquals(AdminDebugOverlayRowTable.toPayload(table), ClientAdminDebugOverlayStore.currentPayload());
        assertEquals(ClientAdminDebugOverlayStore.currentPayload(), ClientHudDebugState.getAdminDebugOverlay());
        assertEquals(ROW_CAPTURE_A + ";" + ROW_CAPTURE_B + ";" + ROW_BOUNDARY + ";" + ROW_BOUNDARY, ClientHudDebugState.getAdminDebugOverlay());
    }

    @Test
    void incompleteBaselineNeverPublishesPartialState() {
        Map<String, String> table = new LinkedHashMap<>();
        table.put("C|A", ROW_CAPTURE_A);
        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, 3, 0, 1, AdminDebugOverlayRowTable.encodeEntries(table), "");
        assertEquals(table, ClientAdminDebugOverlayStore.currentRows());

        // 新一轮基线只到一半: 必须保持上一轮发布的点集, 而不是显示"半张表"
        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, 4, 0, 2, "C|A\u0002" + ROW_CAPTURE_B, "");

        assertFalse(ClientAdminDebugOverlayStore.currentRows().containsKey("C|A"), "新会话基线未收齐前不得混入残片数据");
        assertEquals(
            AdminDebugOverlayRowTable.toPayload(table),
            ClientHudDebugState.getAdminDebugOverlay(),
            "基线未收齐时必须保持上一轮已发布的 payload 不变"
        );
    }

    @Test
    void invalidatedBaselineIsDiscarded() {
        Map<String, String> table = new LinkedHashMap<>();
        table.put("C|A", ROW_CAPTURE_A);
        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, 1, 0, 1, AdminDebugOverlayRowTable.encodeEntries(table), "");

        ClientAdminDebugOverlayStore.handle(
            AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK,
            2,
            0,
            AdminDebugOverlayProtocol.INVALID_BATCH_COUNT,
            "",
            ""
        );

        assertEquals(table, ClientAdminDebugOverlayStore.currentRows(), "作废的基线不得改动本地行表");
    }

    @Test
    void deltaAppliesUpsertsAndRemovals() {
        Map<String, String> baseline = new LinkedHashMap<>();
        baseline.put("C|A", ROW_CAPTURE_A);
        baseline.put("C|B", ROW_CAPTURE_B);
        baseline.put("B|N|poly", ROW_BOUNDARY);
        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, 1, 0, 1, AdminDebugOverlayRowTable.encodeEntries(baseline), "");

        Map<String, String> upserts = new LinkedHashMap<>();
        upserts.put("C|A", "C,A,100,64,-200,T,T,80.0,5o6N54K5");
        upserts.put("D|CFG_NEW", "D,CFG_NEW,5,70,5,N,N,100.0,5o6N54K5");
        ClientAdminDebugOverlayStore.handle(
            AdminDebugOverlayProtocol.MODE_DELTA,
            1,
            0,
            1,
            AdminDebugOverlayRowTable.encodeEntries(upserts),
            "C|B\u0001B|N|poly"
        );

        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("C|A", "C,A,100,64,-200,T,T,80.0,5o6N54K5");
        expected.put("D|CFG_NEW", "D,CFG_NEW,5,70,5,N,N,100.0,5o6N54K5");
        assertEquals(expected, ClientAdminDebugOverlayStore.currentRows());
        assertEquals(
            "C,A,100,64,-200,T,T,80.0,5o6N54K5;D,CFG_NEW,5,70,5,N,N,100.0,5o6N54K5",
            ClientHudDebugState.getAdminDebugOverlay()
        );
    }

    @Test
    void deltaFromUnknownSessionIsIgnoredUntilBaselineArrives() {
        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, 5, 0, 1, "C|A\u0002" + ROW_CAPTURE_A, "");

        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_DELTA, 6, 0, 1, "C|B\u0002" + ROW_CAPTURE_B, "");

        assertEquals(1, ClientAdminDebugOverlayStore.currentRows().size());
        assertFalse(ClientAdminDebugOverlayStore.currentRows().containsKey("C|B"));
    }

    @Test
    void newSessionBaselineReplacesOldRowsEntirely() {
        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, 1, 0, 1, "C|A\u0002" + ROW_CAPTURE_A + "\u0001C|B\u0002" + ROW_CAPTURE_B, "");
        assertEquals(2, ClientAdminDebugOverlayStore.currentRows().size());

        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, 2, 0, 1, "C|A\u0002" + ROW_CAPTURE_A, "");

        assertEquals(1, ClientAdminDebugOverlayStore.currentRows().size(), "新会话基线必须整体替换旧点集");
        assertEquals(ROW_CAPTURE_A, ClientHudDebugState.getAdminDebugOverlay());
    }

    @Test
    void clearEmptiesRowsButKeepsFollowingDeltaUsable() {
        Map<String, String> baseline = new LinkedHashMap<>();
        baseline.put("C|A", ROW_CAPTURE_A);
        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, 9, 0, 1, AdminDebugOverlayRowTable.encodeEntries(baseline), "");

        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_CLEAR, 9, 0, 1, "", "");
        assertEquals("-", ClientHudDebugState.getAdminDebugOverlay());
        assertTrue(ClientAdminDebugOverlayStore.currentRows().isEmpty());

        // 同一会话下空点表后继续走增量(玩家重新进入房间维度): 必须仍能生效
        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_DELTA, 9, 0, 1, "C|B\u0002" + ROW_CAPTURE_B, "");

        assertEquals(1, ClientAdminDebugOverlayStore.currentRows().size());
        assertEquals(ROW_CAPTURE_B, ClientHudDebugState.getAdminDebugOverlay());
    }

    @Test
    void emptyBaselineClearsRowsInsteadOfKeepingStalePoints() {
        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, 1, 0, 1, "C|A\u0002" + ROW_CAPTURE_A, "");

        ClientAdminDebugOverlayStore.handle(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, 1, 0, 1, "", "");

        assertTrue(ClientAdminDebugOverlayStore.currentRows().isEmpty());
        assertEquals("-", ClientHudDebugState.getAdminDebugOverlay());
    }
}
