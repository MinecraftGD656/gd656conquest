package org.mods.gd656conquest.network.packet;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.mods.gd656conquest.client.config.ClientPacketBypassConfig;
import org.mods.gd656conquest.client.loadout.ClientRoomEditorState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 房间编辑器快照（右半：单个房间的配置项）。
 *
 * <p>只装一个房间的配置项。左侧列表由 {@link RoomEditorListPacket} 独立发送，
 * 因此这个包的大小只与"单个房间有多少配置项"有关，不会再出现
 * "配置项越攒越多、最后整包被拒 → 界面全空"的情况。
 *
 * <p>服务端在收到 {@code RoomEditorRequestPacket} 且带房间 id 时发送本包；
 * 客户端收到后只替换该房间的配置项，不动左侧列表。
 */
public final class RoomEditorConfigPacket {
    private final String roomId;
    /** 这一包属于哪个 scope（COMMON / CONQUEST / ...）；客户端按它分桶存放。 */
    private final String scope;
    private final List<ConfigEntryPayload> entries;

    public RoomEditorConfigPacket(String roomId, String scope, List<ConfigEntryPayload> entries) {
        this.roomId = roomId == null ? "" : roomId;
        this.scope = scope == null ? "" : scope;
        this.entries = entries == null ? List.of() : List.copyOf(entries);
    }

    public String roomId() {
        return roomId;
    }

    public String scope() {
        return scope;
    }

    public List<ConfigEntryPayload> entries() {
        return entries;
    }

    public static void encode(RoomEditorConfigPacket packet, FriendlyByteBuf buffer) {
        buffer.writeUtf(packet.roomId);
        buffer.writeUtf(packet.scope);
        buffer.writeInt(packet.entries.size());
        for (ConfigEntryPayload entry : packet.entries) {
            buffer.writeUtf(entry.keyPath());
            buffer.writeUtf(entry.editKey());
            buffer.writeUtf(entry.displayName());
            buffer.writeUtf(entry.scope());
            buffer.writeUtf(entry.category());
            buffer.writeUtf(entry.value());
            buffer.writeBoolean(entry.configured());
            buffer.writeBoolean(entry.required());
            buffer.writeBoolean(entry.editable());
            buffer.writeBoolean(entry.applicable());
            buffer.writeBoolean(entry.highlighted());
            buffer.writeUtf(entry.valueType());
            buffer.writeInt(entry.suggestionValues().size());
            for (String suggestionValue : entry.suggestionValues()) {
                buffer.writeUtf(suggestionValue == null ? "" : suggestionValue);
            }
            buffer.writeBoolean(entry.supportsQuotedValue());
            buffer.writeBoolean(entry.supportsGroupOperations());
            buffer.writeInt(entry.groupValues().size());
            for (String groupValue : entry.groupValues()) {
                buffer.writeUtf(groupValue == null ? "" : groupValue);
            }
            buffer.writeInt(entry.groupChoices().size());
            for (GroupChoicePayload choice : entry.groupChoices()) {
                buffer.writeUtf(choice.value() == null ? "" : choice.value());
                buffer.writeUtf(choice.label() == null ? "" : choice.label());
                buffer.writeUtf(choice.secondaryLabel() == null ? "" : choice.secondaryLabel());
                buffer.writeUtf(choice.itemSnbt() == null ? "" : choice.itemSnbt());
            }
        }
    }

    public static RoomEditorConfigPacket decode(FriendlyByteBuf buffer) {
        String roomId = buffer.readUtf();
        String packetScope = buffer.readUtf();
        int count = Math.max(0, buffer.readInt());
        List<ConfigEntryPayload> entries = new ArrayList<>();
        for (int c = 0; c < count; c++) {
            String keyPath = buffer.readUtf();
            String editKey = buffer.readUtf();
            String displayName = buffer.readUtf();
            String scope = buffer.readUtf();
            String category = buffer.readUtf();
            String value = buffer.readUtf();
            boolean configured = buffer.readBoolean();
            boolean required = buffer.readBoolean();
            boolean editable = buffer.readBoolean();
            boolean applicable = buffer.readBoolean();
            boolean highlighted = buffer.readBoolean();
            String valueType = buffer.readUtf();
            int suggestionCount = Math.max(0, buffer.readInt());
            List<String> suggestionValues = new ArrayList<>();
            for (int s = 0; s < suggestionCount; s++) {
                suggestionValues.add(buffer.readUtf());
            }
            boolean supportsQuotedValue = buffer.readBoolean();
            boolean supportsGroupOperations = buffer.readBoolean();
            List<String> groupValues = readUtfList(buffer);
            List<GroupChoicePayload> groupChoices = readGroupChoices(buffer);
            entries.add(new ConfigEntryPayload(
                    keyPath,
                    editKey,
                    displayName,
                    scope,
                    category,
                    value,
                    configured,
                    required,
                    editable,
                    applicable,
                    highlighted,
                    valueType,
                    suggestionValues,
                    supportsQuotedValue,
                    supportsGroupOperations,
                    groupValues,
                    groupChoices
            ));
        }
        return new RoomEditorConfigPacket(roomId, packetScope, entries);
    }

    public static void handle(RoomEditorConfigPacket message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            if (ClientPacketBypassConfig.bypassRoomEditorPackets()) {
                return;
            }
            ClientRoomEditorState.applyConfig(message);
        }));
        context.setPacketHandled(true);
    }

    private static List<String> readUtfList(FriendlyByteBuf buffer) {
        int size = Math.max(0, buffer.readInt());
        List<String> values = new ArrayList<>();
        for (int index = 0; index < size; index++) {
            values.add(buffer.readUtf());
        }
        return values;
    }

    private static List<GroupChoicePayload> readGroupChoices(FriendlyByteBuf buffer) {
        int size = Math.max(0, buffer.readInt());
        List<GroupChoicePayload> values = new ArrayList<>();
        for (int index = 0; index < size; index++) {
            values.add(new GroupChoicePayload(
                    buffer.readUtf(),
                    buffer.readUtf(),
                    buffer.readUtf(),
                    buffer.readUtf()
            ));
        }
        return values;
    }

    public record ConfigEntryPayload(
            String keyPath,
            String editKey,
            String displayName,
            String scope,
            String category,
            String value,
            boolean configured,
            boolean required,
            boolean editable,
            boolean applicable,
            boolean highlighted,
            String valueType,
            List<String> suggestionValues,
            boolean supportsQuotedValue,
            boolean supportsGroupOperations,
            List<String> groupValues,
            List<GroupChoicePayload> groupChoices
    ) {
    }

    public record GroupChoicePayload(
            String value,
            String label,
            String secondaryLabel,
            String itemSnbt
    ) {
    }
}
