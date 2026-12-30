package org.mods.gd656conquest.network.packet;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.common.overlay.AdminDebugOverlayProtocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GD656Mods: debug overlay 同步包的编解码对称性。
 * 旧实现正是在这一层撞上 writeUtf 上限后静默截断丢点, 因此这里同时锁定"超长不丢数据"的兜底行为。
 */
class AdminDebugOverlaySyncPacketTest {
    @Test
    void baselineChunkRoundTripsAllFields() {
        AdminDebugOverlaySyncPacket source = AdminDebugOverlaySyncPacket.baselineChunk(42, 1, 3, "C|A\u0002C,A,100,64,-200,N,N,50.0,5o6N54K5");

        AdminDebugOverlaySyncPacket decoded = roundTrip(source);

        assertEquals(AdminDebugOverlayProtocol.MODE_BASELINE_CHUNK, decoded.mode());
        assertEquals(42, decoded.sessionId());
        assertEquals(1, decoded.batchIndex());
        assertEquals(3, decoded.batchCount());
        assertEquals("C|A\u0002C,A,100,64,-200,N,N,50.0,5o6N54K5", decoded.payload());
        assertEquals("", decoded.removedKeys());
    }

    @Test
    void deltaRoundTripsUpsertsAndRemovedKeys() {
        AdminDebugOverlaySyncPacket source = AdminDebugOverlaySyncPacket.delta(7, "C|B\u0002C,B,1,2,3,T,N,50.0", "C|A\u0001B|N|poly");

        AdminDebugOverlaySyncPacket decoded = roundTrip(source);

        assertEquals(AdminDebugOverlayProtocol.MODE_DELTA, decoded.mode());
        assertEquals(7, decoded.sessionId());
        assertEquals("C|B\u0002C,B,1,2,3,T,N,50.0", decoded.payload());
        assertEquals("C|A\u0001B|N|poly", decoded.removedKeys());
    }

    @Test
    void oversizedPayloadIsInvalidatedInsteadOfTruncated() {
        StringBuilder oversized = new StringBuilder();
        while (oversized.length() <= AdminDebugOverlayProtocol.MAX_PAYLOAD_CHARS) {
            oversized.append("D,CFG_X,1000,64,2000,N,N,100.0,5o6N54K5#1\u0001");
        }

        AdminDebugOverlaySyncPacket decoded = roundTrip(AdminDebugOverlaySyncPacket.baselineChunk(1, 0, 1, oversized.toString()));

        assertEquals(AdminDebugOverlayProtocol.INVALID_BATCH_COUNT, decoded.batchCount(), "超长负载必须作废本轮, 而不是被截断成半张点表");
        assertEquals("", decoded.payload());
    }

    @Test
    void baselineChunkWithinLimitsIsNotInvalidated() {
        AdminDebugOverlaySyncPacket decoded = roundTrip(
            AdminDebugOverlaySyncPacket.baselineChunk(1, 0, 1, AdminDebugOverlayRowTableFixture.LARGE_BUT_LEGAL_CHUNK)
        );

        assertEquals(1, decoded.batchCount());
        assertTrue(decoded.payload().length() <= AdminDebugOverlayProtocol.MAX_PAYLOAD_CHARS);
        assertEquals(AdminDebugOverlayRowTableFixture.LARGE_BUT_LEGAL_CHUNK, decoded.payload());
    }

    private static AdminDebugOverlaySyncPacket roundTrip(AdminDebugOverlaySyncPacket source) {        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            AdminDebugOverlaySyncPacket.encode(source, buffer);
            return AdminDebugOverlaySyncPacket.decode(buffer);
        } finally {
            buffer.release();
        }
    }

    /** GD656Mods: 测试数据夹具(仅本测试使用)。 */
    private static final class AdminDebugOverlayRowTableFixture {
        private static final String LARGE_BUT_LEGAL_CHUNK;

        static {
            StringBuilder builder = new StringBuilder();
            while (builder.length() + 64 <= AdminDebugOverlayProtocol.MAX_PAYLOAD_CHARS) {
                builder.append("D,CFG_X,1000,64,2000,N,N,100.0,5o6N54K5#1\u0001");
            }
            LARGE_BUT_LEGAL_CHUNK = builder.toString();
        }
    }
}
