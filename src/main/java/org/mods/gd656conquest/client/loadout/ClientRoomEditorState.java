package org.mods.gd656conquest.client.loadout;

import org.mods.gd656conquest.network.packet.RoomEditorConfigPacket;
import org.mods.gd656conquest.network.packet.RoomEditorListPacket;
import org.mods.gd656conquest.server.room.config.RoomValidationMessageFormatter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * 房间编辑器客户端状态。
 *
 * <p>数据分两条独立的流：
 * <ul>
 *   <li>{@link #applyList}：左侧房间列表（每个房间一行摘要），高频、恒定很小；</li>
 *   <li>{@link #applyConfig}：单个房间的配置项，按需到达。</li>
 * </ul>
 *
 * <p>两者合成同一个 {@link Snapshot}：列表刷新时**保留**已拿到的配置项，
 * 因此不会出现"列表包到达 → 右侧闪一下空 → 配置包到达又填回"的抖动。
 */
public final class ClientRoomEditorState {
    private static Snapshot snapshot;
    private static long snapshotUpdatedAtMs;
    private static boolean requestOpenPanel;

    private ClientRoomEditorState() {
    }

    public static synchronized void applyList(RoomEditorListPacket packet) {
        if (packet == null) {
            return;
        }
        Map<String, RoomState> previous = snapshot == null ? Map.of() : snapshot.rooms();
        Map<String, RoomState> roomById = new LinkedHashMap<>();
        for (RoomEditorListPacket.RoomRow row : packet.rooms()) {
            if (row == null || row.roomId() == null || row.roomId().isBlank()) {
                continue;
            }
            RoomState old = previous.get(row.roomId());
            // 列表刷新不清掉已加载的配置项，避免右侧闪空
            List<RoomConfigEntry> configEntries = old == null ? List.of() : old.configEntries();
            List<String> missingItems = row.missingItems() == null ? List.of() : row.missingItems();
            List<String> missingConfigIds = row.missingConfigIds() == null ? List.of() : row.missingConfigIds();
            roomById.put(row.roomId(), new RoomState(
                    row.roomId(),
                    row.displayName() == null ? "" : row.displayName(),
                    row.stateKey() == null ? "" : row.stateKey(),
                    row.stateDisplayName() == null ? "" : row.stateDisplayName(),
                    Math.max(0, row.currentPlayers()),
                    Math.max(0, row.maxPlayers()),
                    List.copyOf(missingItems),
                    List.copyOf(missingConfigIds),
                    List.copyOf(configEntries)
            ));
        }
        snapshot = new Snapshot(packet.admin(), roomById);
        snapshotUpdatedAtMs = System.currentTimeMillis();
        if (packet.openPanel()) {
            requestOpenPanel = true;
        }
    }

    public static synchronized void applyConfig(RoomEditorConfigPacket packet) {
        if (packet == null || snapshot == null) {
            return;
        }
        String roomId = packet.roomId();
        if (roomId == null || roomId.isBlank()) {
            return;
        }
        RoomState old = snapshot.rooms().get(roomId);
        if (old == null) {
            return;
        }
        List<RoomConfigEntry> configEntries = new ArrayList<>();
        if (packet.entries() != null) {
            for (RoomEditorConfigPacket.ConfigEntryPayload payload : packet.entries()) {
                if (payload == null || payload.keyPath() == null || payload.keyPath().isBlank()) {
                    continue;
                }
                configEntries.add(new RoomConfigEntry(
                        payload.keyPath(),
                        payload.editKey() == null || payload.editKey().isBlank() ? payload.keyPath() : payload.editKey(),
                        payload.displayName() == null ? payload.keyPath() : payload.displayName(),
                        payload.scope() == null ? "" : payload.scope(),
                        payload.category() == null ? "" : payload.category(),
                        payload.value() == null ? "" : payload.value(),
                        payload.configured(),
                        payload.required(),
                        payload.editable(),
                        payload.applicable(),
                        payload.highlighted(),
                        payload.valueType() == null ? "" : payload.valueType(),
                        payload.suggestionValues() == null ? List.of() : List.copyOf(payload.suggestionValues()),
                        payload.supportsQuotedValue(),
                        payload.supportsGroupOperations(),
                        payload.groupValues() == null ? List.of() : List.copyOf(payload.groupValues()),
                        payload.groupChoices() == null
                                ? List.of()
                                : payload.groupChoices().stream()
                                .map(choice -> new GroupChoice(
                                        choice.value() == null ? "" : choice.value(),
                                        choice.label() == null ? "" : choice.label(),
                                        choice.secondaryLabel() == null ? "" : choice.secondaryLabel(),
                                        choice.itemSnbt() == null ? "" : choice.itemSnbt()
                                ))
                                .toList()
                ));
            }
        }
        RoomState updated = new RoomState(
                old.roomId(),
                old.displayName(),
                old.stateKey(),
                old.stateDisplayName(),
                old.currentPlayers(),
                old.maxPlayers(),
                old.missingItems(),
                old.missingConfigIds(),
                List.copyOf(configEntries)
        );
        Map<String, RoomState> copy = new LinkedHashMap<>(snapshot.rooms());
        copy.put(roomId, updated);
        snapshot = new Snapshot(snapshot.admin(), copy);
        // 刻意不更新时间戳：列表的"新鲜度"只由列表包决定，
        // 否则配置包每次到达都会把列表判成新鲜，导致列表再也不会刷新。
    }

    public static synchronized Snapshot snapshot() {
        return snapshot;
    }

    public static synchronized boolean hasFreshSnapshot(long maxAgeMs) {
        if (snapshot == null) {
            return false;
        }
        if (maxAgeMs <= 0L) {
            return true;
        }
        long age = System.currentTimeMillis() - snapshotUpdatedAtMs;
        return age >= 0L && age <= maxAgeMs;
    }

    public static synchronized boolean consumeOpenPanelRequest() {
        boolean current = requestOpenPanel;
        requestOpenPanel = false;
        return current;
    }

    public static synchronized void clear() {
        snapshot = null;
        snapshotUpdatedAtMs = 0L;
        requestOpenPanel = false;
    }

    public record Snapshot(
            boolean admin,
            Map<String, RoomState> rooms
    ) {
        public List<RoomState> sortedRooms() {
            return rooms.values().stream()
                    .sorted(Comparator.comparing(RoomState::roomId, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }
    }

    public record RoomState(
            String roomId,
            String displayName,
            String stateKey,
            String stateDisplayName,
            int currentPlayers,
            int maxPlayers,
            List<String> missingItems,
            List<String> missingConfigIds,
            List<RoomConfigEntry> configEntries
    ) {
        public boolean hasMissingRequirements() {
            return !(missingItems == null || missingItems.isEmpty())
                || !(missingConfigIds == null || missingConfigIds.isEmpty());
        }

        public int missingSummaryCount() {
            return missingSummaryLabels().size();
        }

        public List<String> missingSummaryLabels() {
            LinkedHashSet<String> labels = new LinkedHashSet<>();
            Map<String, String> labelsByConfigId = new LinkedHashMap<>();
            Map<String, String> labelsByKeyPath = new LinkedHashMap<>();
            if (configEntries != null) {
                for (RoomConfigEntry entry : configEntries) {
                    if (entry == null) {
                        continue;
                    }
                    String display = entry.displayName() == null || entry.displayName().isBlank()
                            ? fallbackLabel(entry.editKey(), entry.keyPath())
                            : entry.displayName();
                    String configKey = normalizeKey(entry.editKey());
                    if (configKey != null && !labelsByConfigId.containsKey(configKey)) {
                        labelsByConfigId.put(configKey, display);
                    }
                    String pathKey = normalizeKey(entry.keyPath());
                    if (pathKey != null && !labelsByKeyPath.containsKey(pathKey)) {
                        labelsByKeyPath.put(pathKey, display);
                    }
                }
            }
            List<String> fallbackLabels = RoomValidationMessageFormatter.labels(missingConfigIds, missingItems);
            if (missingConfigIds != null) {
                for (String configId : missingConfigIds) {
                    String key = normalizeKey(configId);
                    if (key == null) {
                        continue;
                    }
                    labels.add(labelsByConfigId.getOrDefault(key, RoomValidationMessageFormatter.labelForConfigId(configId)));
                }
            }
            if (missingItems != null) {
                for (String item : missingItems) {
                    String key = normalizeKey(item);
                    if (key == null) {
                        continue;
                    }
                    labels.add(labelsByKeyPath.getOrDefault(key, RoomValidationMessageFormatter.labelForMissingItem(item)));
                }
            }
            labels.addAll(fallbackLabels);
            return List.copyOf(labels);
        }

        private static String fallbackLabel(String editKey, String keyPath) {
            if (editKey != null && !editKey.isBlank()) {
                return editKey.trim();
            }
            if (keyPath != null && !keyPath.isBlank()) {
                return keyPath.trim();
            }
            return "";
        }

        private static String normalizeKey(String value) {
            if (value == null) {
                return null;
            }
            String normalized = value.trim();
            if (normalized.isEmpty()) {
                return null;
            }
            return normalized.toLowerCase(Locale.ROOT);
        }

    }

    public record RoomConfigEntry(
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
            List<GroupChoice> groupChoices
    ) {
    }

    public record GroupChoice(
            String value,
            String label,
            String secondaryLabel,
            String itemSnbt
    ) {
    }
}
