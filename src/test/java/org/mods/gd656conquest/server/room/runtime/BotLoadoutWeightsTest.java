package org.mods.gd656conquest.server.room.runtime;

import com.google.gson.Gson;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.network.packet.LoadoutUiOpenPacket;
import org.mods.gd656conquest.server.data.equipment.EquipmentDataModel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class BotLoadoutWeightsTest {
    private final Gson gson = new Gson();

    @Test
    void selectsByRelativeWeightAtEveryBoundary() {
        List<String> candidates = List.of("disabled", "normal", "box");
        Map<String, Integer> weights = Map.of("disabled", 0, "normal", 1, "box", 3);
        assertEquals("normal", BotLoadoutWeights.select(candidates, weights::get, at(0, 4)));
        for (int index = 1; index < 4; index++) {
            assertEquals("box", BotLoadoutWeights.select(candidates, weights::get, at(index, 4)));
        }
    }

    @Test
    void allZeroAndEmptyCandidatesReturnNoSelection() {
        assertNull(BotLoadoutWeights.select(List.of("a", "b"), id -> 0, at(0, 1)));
        assertNull(BotLoadoutWeights.select(List.of(), id -> 1, at(0, 1)));
    }

    @Test
    void weightSumDoesNotOverflowAnInt() {
        List<String> candidates = List.of("a", "b", "c");
        assertEquals("c", BotLoadoutWeights.select(candidates, id -> Integer.MAX_VALUE,
                at(2L * Integer.MAX_VALUE, 3L * Integer.MAX_VALUE)));
    }

    @Test
    void markerDoesNotTreatHumanSelectionsAsDisabled() {
        Map<String, String> selection = new LinkedHashMap<>();
        selection.put("gadget", BotLoadoutWeights.NO_CANDIDATE);
        assertFalse(BotLoadoutWeights.isBotSelection(selection));
        assertFalse(BotLoadoutWeights.isDisabledSlot(selection, "gadget"));
        BotLoadoutWeights.mark(selection);
        assertTrue(BotLoadoutWeights.isBotSelection(selection));
        assertTrue(BotLoadoutWeights.isDisabledSlot(selection, "gadget"));
        assertFalse(BotLoadoutWeights.isDisabledSlot(selection, "other"));
    }

    @Test
    void oldAndNullJsonWeightsDefaultToOne() {
        assertEquals(1, gson.fromJson("{}", EquipmentDataModel.EquipmentEntry.class).getBotWeight());
        assertEquals(1, gson.fromJson("{\"botWeight\":null}", EquipmentDataModel.EquipmentEntry.class).getBotWeight());
        assertEquals(1, new EquipmentDataModel.EquipmentEntry().getBotWeight());
    }

    @Test
    void weightRoundTripsAndBoundsAreEnforced() {
        EquipmentDataModel.EquipmentEntry entry = new EquipmentDataModel.EquipmentEntry();
        entry.setBotWeight(12);
        assertEquals(12, gson.fromJson(gson.toJson(entry), EquipmentDataModel.EquipmentEntry.class).getBotWeight());
        entry.setBotWeight(0);
        assertEquals(0, entry.getBotWeight());
        entry.setBotWeight(-1);
        assertEquals(0, entry.getBotWeight());
        entry.setBotWeight(Integer.MAX_VALUE);
        assertEquals(EquipmentDataModel.EquipmentEntry.MAX_BOT_WEIGHT, entry.getBotWeight());
        entry.setBotWeight(null);
        assertEquals(1, entry.getBotWeight());
        assertEquals(0, gson.fromJson("{\"botWeight\":-1}", EquipmentDataModel.EquipmentEntry.class).getBotWeight());
        assertEquals(EquipmentDataModel.EquipmentEntry.MAX_BOT_WEIGHT,
                gson.fromJson("{\"botWeight\":2147483647}", EquipmentDataModel.EquipmentEntry.class).getBotWeight());
    }

    @Test
    void equipmentWeightAndFollowingPacketFieldsRoundTrip() {
        var equipment = new LoadoutUiOpenPacket.AdminEquipmentPayload(
                "box", 4, "gadget", "Box", 7, 0, 1234, "{}", 5, true, 42);
        var attachment = new LoadoutUiOpenPacket.AdminAttachmentPayload(
                "scope", "Scope", "sight", 2, "{}", "requirement");
        var packet = new LoadoutUiOpenPacket(1, "title", "class", true, 2, true, false,
                List.of(), List.of(equipment), List.of(attachment), List.of(), List.of(), List.of());
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LoadoutUiOpenPacket.encode(packet, buffer);
            LoadoutUiOpenPacket decoded = LoadoutUiOpenPacket.decode(buffer);
            assertEquals(List.of(equipment), decoded.getAdminEquipment());
            assertEquals(List.of(attachment), decoded.getAdminAttachments());
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    private static Random at(long result, long expectedBound) {
        return new Random() {
            @Override
            public long nextLong(long bound) {
                assertEquals(expectedBound, bound);
                return result;
            }
        };
    }
}
