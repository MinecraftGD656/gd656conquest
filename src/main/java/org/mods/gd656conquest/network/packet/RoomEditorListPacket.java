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
 * 房间编辑器快照（左半：房间列表）。
 *
 * <p>从原来的单个快照包拆出来的轻量包：只含每个房间的一行摘要，
 * 不含配置项。配置项由 {@link RoomEditorConfigPacket} 按单个房间单独发送。
 *
 * <p>拆分的意义：这个包的大小与"配置项有多少"无关，恒定在 1~2 KB，
 * 因此某个房间配置项构建失败或体积过大，都不会再把左侧列表一起带空。
 */
public final class RoomEditorListPacket {
    private final boolean admin;
    private final boolean openPanel;
    private final List<RoomRow> rooms;

    public RoomEditorListPacket(boolean admin, boolean openPanel, List<RoomRow> rooms) {
        this.admin = admin;
        this.openPanel = openPanel;
        this.rooms = rooms == null ? List.of() : List.copyOf(rooms);
    }

    public boolean admin() {
        return admin;
    }

    public boolean openPanel() {
        return openPanel;
    }

    public List<RoomRow> rooms() {
        return rooms;
    }

    public static void encode(RoomEditorListPacket packet, FriendlyByteBuf buffer) {
        buffer.writeBoolean(packet.admin);
        buffer.writeBoolean(packet.openPanel);
        buffer.writeInt(packet.rooms.size());
        for (RoomRow room : packet.rooms) {
            buffer.writeUtf(room.roomId());
            buffer.writeUtf(room.displayName());
            buffer.writeUtf(room.stateKey());
            buffer.writeUtf(room.stateDisplayName());
            buffer.writeUtf(room.defaultScope());
            buffer.writeInt(room.currentPlayers());
            buffer.writeInt(room.maxPlayers());
            buffer.writeInt(room.botPlayers());
            buffer.writeInt(room.missingItems().size());
            for (String item : room.missingItems()) {
                buffer.writeUtf(item == null ? "" : item);
            }
            buffer.writeInt(room.missingConfigIds().size());
            for (String configId : room.missingConfigIds()) {
                buffer.writeUtf(configId == null ? "" : configId);
            }
        }
    }

    public static RoomEditorListPacket decode(FriendlyByteBuf buffer) {
        boolean admin = buffer.readBoolean();
        boolean openPanel = buffer.readBoolean();
        int roomCount = Math.max(0, buffer.readInt());
        List<RoomRow> rooms = new ArrayList<>();
        for (int i = 0; i < roomCount; i++) {
            String roomId = buffer.readUtf();
            String displayName = buffer.readUtf();
            String stateKey = buffer.readUtf();
            String stateDisplayName = buffer.readUtf();
            String defaultScope = buffer.readUtf();
            int currentPlayers = buffer.readInt();
            int maxPlayers = buffer.readInt();
            int botPlayers = buffer.readInt();
            int missingCount = Math.max(0, buffer.readInt());
            List<String> missingItems = new ArrayList<>();
            for (int m = 0; m < missingCount; m++) {
                missingItems.add(buffer.readUtf());
            }
            int missingConfigCount = Math.max(0, buffer.readInt());
            List<String> missingConfigIds = new ArrayList<>();
            for (int m = 0; m < missingConfigCount; m++) {
                missingConfigIds.add(buffer.readUtf());
            }
            rooms.add(new RoomRow(roomId, displayName, stateKey, stateDisplayName, defaultScope,
                    currentPlayers, maxPlayers, botPlayers, missingItems, missingConfigIds));
        }
        return new RoomEditorListPacket(admin, openPanel, rooms);
    }

    public static void handle(RoomEditorListPacket message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            if (ClientPacketBypassConfig.bypassRoomEditorPackets()) {
                ClientRoomEditorState.clear();
                return;
            }
            ClientRoomEditorState.applyList(message);
        }));
        context.setPacketHandled(true);
    }

    /**
     * 一行房间摘要。
     *
     * <p>{@code defaultScope} 是该房间模式对应的 scope（如 {@code CONQUEST}），
     * 客户端据此默认展开"COMMON + 这一组"，其余模式收起、展开时才请求。
     */
    public record RoomRow(
            String roomId,
            String displayName,
            String stateKey,
            String stateDisplayName,
            String defaultScope,
            int currentPlayers,
            int maxPlayers,
            int botPlayers,
            List<String> missingItems,
            List<String> missingConfigIds
    ) {
    }
}
