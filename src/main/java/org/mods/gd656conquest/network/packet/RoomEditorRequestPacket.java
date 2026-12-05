package org.mods.gd656conquest.network.packet;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.mods.gd656conquest.server.loadout.LoadoutUiService;

import java.util.function.Supplier;

public final class RoomEditorRequestPacket {
    private final boolean openPanel;
    /** 请求哪个房间的配置项；空串表示只请求左侧列表。 */
    private final String roomId;

    public RoomEditorRequestPacket(boolean openPanel) {
        this(openPanel, "");
    }

    public RoomEditorRequestPacket(boolean openPanel, String roomId) {
        this.openPanel = openPanel;
        this.roomId = roomId == null ? "" : roomId;
    }

    public boolean openPanel() {
        return openPanel;
    }

    public String roomId() {
        return roomId;
    }

    public static void encode(RoomEditorRequestPacket packet, FriendlyByteBuf buffer) {
        buffer.writeBoolean(packet.openPanel);
        buffer.writeUtf(packet.roomId);
    }

    public static RoomEditorRequestPacket decode(FriendlyByteBuf buffer) {
        return new RoomEditorRequestPacket(buffer.readBoolean(), buffer.readUtf());
    }

    public static void handle(RoomEditorRequestPacket message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender == null) {
                return;
            }
            LoadoutUiService.sendAdminRoomSnapshot(sender, message.openPanel(), message.roomId());
        });
        context.setPacketHandled(true);
    }
}
