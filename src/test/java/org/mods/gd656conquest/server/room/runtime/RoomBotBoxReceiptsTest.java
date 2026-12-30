package org.mods.gd656conquest.server.room.runtime;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RoomBotBoxReceiptsTest {
    @Test
    void tracksSpecificThrowBoxAndReceiver() {
        RoomBotBoxReceipts receipts = new RoomBotBoxReceipts();
        UUID owner = UUID.randomUUID();
        UUID receiver = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID item = UUID.randomUUID();
        UUID box = UUID.randomUUID();
        receipts.thrown(owner, "ammo_box", item, 10L);
        assertEquals(item, receipts.latest(owner, "ammo_box", 10L));
        assertEquals(0, receipts.status(owner, receiver, "ammo_box", item, 10L));
        receipts.used(box, receiver, 11L);
        assertEquals(0, receipts.status(owner, receiver, "ammo_box", item, 11L));
        receipts.placed(item, box, 12L);
        assertEquals(1, receipts.status(owner, receiver, "ammo_box", item, 12L));
        receipts.used(box, other, 13L);
        assertEquals(1, receipts.status(owner, receiver, "ammo_box", item, 13L));
        receipts.used(box, receiver, 14L);
        assertEquals(2, receipts.status(owner, receiver, "ammo_box", item, 14L));
        assertEquals(-1, receipts.status(other, receiver, "ammo_box", item, 14L));
        assertEquals(-1, receipts.status(owner, receiver, "medical_box", item, 14L));
    }

    @Test
    void repeatedThrowsAndExpiryRemainDistinct() {
        RoomBotBoxReceipts receipts = new RoomBotBoxReceipts();
        UUID owner = UUID.randomUUID();
        UUID receiver = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID firstBox = UUID.randomUUID();
        receipts.thrown(owner, "medical_box", first, 0L);
        receipts.placed(first, firstBox, 1L);
        receipts.thrown(owner, "medical_box", second, 2L);
        receipts.used(firstBox, receiver, 3L);
        assertEquals(second, receipts.latest(owner, "medical_box", 3L));
        assertEquals(2, receipts.status(owner, receiver, "medical_box", first, 3L));
        assertEquals(0, receipts.status(owner, receiver, "medical_box", second, 3L));
        assertEquals(-1, receipts.status(owner, receiver, "medical_box", first, 1200L));
        assertNull(receipts.latest(owner, "medical_box", 1202L));
    }
}
