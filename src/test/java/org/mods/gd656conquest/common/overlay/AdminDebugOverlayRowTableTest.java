package org.mods.gd656conquest.common.overlay;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: debug overlay 行表协议(分片/增量)的纯逻辑回归。
 * 覆盖"点太多导致传不到客户端"的修复要点: 分片不丢条目、增量可正确表达增删改。
 */
class AdminDebugOverlayRowTableTest {
    private static final String ROW_A = "C,A,100,64,-200,N,N,50.0,5o6N54K5";
    private static final String ROW_B = "D,CFG_ROOM_01_SPAWN_1,10,70,20,T,N,100.0,5o6N54K5#1";

    @Test
    void emptyTableFallsBackToLegacyPlaceholder() {
        assertEquals("-", AdminDebugOverlayRowTable.toPayload(new LinkedHashMap<>()));
        assertEquals("-", AdminDebugOverlayRowTable.toPayload(null));
    }

    @Test
    void payloadKeepsRowOrderAndExpandsMultiRowValues() {
        Map<String, String> table = new LinkedHashMap<>();
        table.put("B|N|poly", ROW_A + ";" + ROW_B);
        table.put("C|A", ROW_A);

        assertEquals(ROW_A + ";" + ROW_B + ";" + ROW_A, AdminDebugOverlayRowTable.toPayload(table));
    }

    @Test
    void entriesRoundTripInOrder() {
        Map<String, String> table = new LinkedHashMap<>();
        table.put("C|A", ROW_A);
        table.put("B|N|poly", ROW_A + ";" + ROW_B);
        table.put("D|CFG_X", ROW_B);

        Map<String, String> decoded = AdminDebugOverlayRowTable.decodeEntries(AdminDebugOverlayRowTable.encodeEntries(table));

        assertEquals(List.copyOf(table.keySet()), List.copyOf(decoded.keySet()));
        assertEquals(table, decoded);
    }

    @Test
    void duplicateKeysAreKeptAsSeparateEntries() {
        Map<String, String> table = new LinkedHashMap<>();
        AdminDebugOverlayRowTable.putRow(table, "C|A", ROW_A);
        AdminDebugOverlayRowTable.putRow(table, "C|A", ROW_B);
        AdminDebugOverlayRowTable.putRow(table, "C|A", ROW_A);

        assertEquals(3, table.size(), "同一键重复写入必须保留为独立条目, 否则重叠点会在客户端被合并掉");
        assertEquals(ROW_A, table.get("C|A"));
        assertEquals(ROW_B, table.get("C|A#2"));
        assertEquals(ROW_A, table.get("C|A#3"));
    }

    @Test
    void chunkingKeepsEveryEntryAndRespectsByteLimit() {
        Map<String, String> table = new LinkedHashMap<>();
        for (int index = 0; index < 400; index++) {
            table.put("D|CFG_" + index, "D,CFG_" + index + ",1000,64,2000,N,N,100.0,5o6N54K5#1");
        }
        String blob = AdminDebugOverlayRowTable.encodeEntries(table);
        int limit = 2048;

        List<String> chunks = AdminDebugOverlayRowTable.chunk(blob, limit);

        assertTrue(chunks.size() > 1, "超过单片上限时应分片");
        for (String chunk : chunks) {
            assertTrue(AdminDebugOverlayRowTable.utf8Length(chunk) <= limit, "单片不得超过上限: " + AdminDebugOverlayRowTable.utf8Length(chunk));
        }
        StringBuilder merged = new StringBuilder();
        for (String chunk : chunks) {
            if (merged.length() > 0 && !chunk.isEmpty()) {
                merged.append(AdminDebugOverlayRowTable.ENTRY_SEPARATOR);
            }
            merged.append(chunk);
        }
        assertEquals(table, AdminDebugOverlayRowTable.decodeEntries(merged.toString()), "分片重组后必须与原行表完全一致(不丢点)");
    }

    @Test
    void emptyTableStillProducesOneChunkSoClientCanClearItsRows() {
        List<String> chunks = AdminDebugOverlayRowTable.chunk("", AdminDebugOverlayProtocol.DEFAULT_CHUNK_BYTES);

        assertEquals(1, chunks.size());
        assertEquals("", chunks.get(0));
        assertTrue(AdminDebugOverlayRowTable.decodeEntries(chunks.get(0)).isEmpty());
    }

    @Test
    void diffReportsUpsertsAndRemovals() {
        Map<String, String> previous = new LinkedHashMap<>();
        previous.put("C|A", ROW_A);
        previous.put("C|B", ROW_B);
        Map<String, String> next = new LinkedHashMap<>();
        next.put("C|A", ROW_A);
        next.put("C|B", ROW_A);
        next.put("C|C", ROW_B);

        AdminDebugOverlayRowTable.Diff diff = AdminDebugOverlayRowTable.diff(previous, next);

        assertFalse(diff.isEmpty());
        assertEquals(Set.of("C|B", "C|C"), diff.upserts().keySet());
        assertTrue(diff.removed().isEmpty());
        assertEquals(ROW_A, diff.upserts().get("C|B"));
    }

    @Test
    void diffReportsRemovedKeysAndEmptiness() {
        Map<String, String> previous = new LinkedHashMap<>();
        previous.put("C|A", ROW_A);
        previous.put("B|N|poly", ROW_B);
        Map<String, String> next = new LinkedHashMap<>();
        next.put("C|A", ROW_A);

        AdminDebugOverlayRowTable.Diff diff = AdminDebugOverlayRowTable.diff(previous, next);

        assertEquals(Set.of("B|N|poly"), diff.removed());
        assertTrue(diff.upserts().isEmpty());
        assertTrue(AdminDebugOverlayRowTable.diff(previous, new LinkedHashMap<>(previous)).isEmpty());
    }

    @Test
    void diffByteSizeCountsUpsertsAndRemovedKeys() {
        Map<String, String> previous = new LinkedHashMap<>();
        previous.put("C|A", ROW_A);
        Map<String, String> next = new LinkedHashMap<>();
        next.put("C|B", ROW_B);

        AdminDebugOverlayRowTable.Diff diff = AdminDebugOverlayRowTable.diff(previous, next);
        int expected = AdminDebugOverlayRowTable.utf8Length(AdminDebugOverlayRowTable.encodeEntries(diff.upserts()))
            + AdminDebugOverlayRowTable.utf8Length("C|A")
            + 1;

        assertEquals(expected, diff.byteSize());
        assertEquals(6, AdminDebugOverlayRowTable.utf8Length("据点"));
        assertEquals(2, AdminDebugOverlayRowTable.utf8Length("ab"));
    }
}
