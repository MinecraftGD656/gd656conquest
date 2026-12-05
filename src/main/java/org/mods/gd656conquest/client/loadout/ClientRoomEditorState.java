package org.mods.gd656conquest.client.loadout;

import org.mods.gd656conquest.network.packet.RoomEditorConfigPacket;
import org.mods.gd656conquest.network.packet.RoomEditorListPacket;
import org.mods.gd656conquest.server.room.config.RoomValidationMessageFormatter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 房间编辑器客户端状态。
 *
 * <p>数据分三条独立的流：
 * <ul>
 *   <li>{@link #applyList}：左侧房间列表（每房间一行摘要），高频、恒定很小；</li>
 *   <li>配置项按 <b>房间 + scope</b> 分桶存放：打开房间时服务端只发 COMMON 与该房间的模式，
 *       其它模式在客户端展开对应分组时才单独请求；</li>
 *   <li>{@link RoomState#configEntries()} 是"已加载 scope 的合并视图"，渲染层不需要感知分桶。</li>
 * </ul>
 */
public final class ClientRoomEditorState {

    /** scope 的固定渲染顺序：COMMON 在最前，其余按固定次序，避免合并视图抖动。 */
    private static final List<String> SCOPE_ORDER =
            List.of("COMMON", "CONQUEST", "BREAKTHROUGH", "DEATHMATCH", "GUNMASTER", "RUSH");

    private static Snapshot snapshot;
    private static long snapshotUpdatedAtMs;
    private static boolean requestOpenPanel;

    /** roomKey（小写） → scope（大写） → 该 scope 的配置项。 */
    private static final Map<String, Map<String, List<RoomConfigEntry>>> CONFIG_BY_SCOPE = new LinkedHashMap<>();

    private ClientRoomEditorState() {
    }

    public static synchronized void applyList(RoomEditorListPacket packet) {
        if (packet == null) {
            return;
        }
        Map<String, RoomState> previous = snapshot == null ? Map.of() : snapshot.rooms();
        Map<String, RoomState> roomById = new LinkedHashMap<>();
        Map<String, Map<String, List<RoomConfigEntry>>> retained = new LinkedHashMap<>();
        for (RoomEditorListPacket.RoomRow row : packet.rooms()) {
            if (row == null || row.roomId() == null || row.roomId().isBlank()) {
                continue;
            }
            String key = row.roomId().toLowerCase(Locale.ROOT);
            // 列表刷新不清掉已加载的配置项，避免右侧闪空
            Map<String, List<RoomConfigEntry>> byScope =
                    CONFIG_BY_SCOPE.getOrDefault(key, Map.of());
            retained.put(key, byScope);
            List<String> missingItems = row.missingItems() == null ? List.of() : row.missingItems();
            List<String> missingConfigIds = row.missingConfigIds() == null ? List.of() : row.missingConfigIds();
            roomById.put(row.roomId(), new RoomState(
                    row.roomId(),
                    row.displayName() == null ? "" : row.displayName(),
                    row.stateKey() == null ? "" : row.stateKey(),
                    row.stateDisplayName() == null ? "" : row.stateDisplayName(),
                    row.defaultScope() == null ? "" : row.defaultScope(),
                    Math.max(0, row.currentPlayers()),
                    Math.max(0, row.maxPlayers()),
                    List.copyOf(missingItems),
                    List.copyOf(missingConfigIds),
                    mergeEntries(byScope),
                    Set.copyOf(byScope.keySet())
            ));
        }
        // 房间被删掉后，它的配置分桶也一并丢掉
        CONFIG_BY_SCOPE.clear();
        CONFIG_BY_SCOPE.putAll(retained);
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
        String scope = packet.scope() == null || packet.scope().isBlank()
                ? "COMMON"
                : packet.scope().trim().toUpperCase(Locale.ROOT);

        List<RoomConfigEntry> entries = new ArrayList<>();
        if (packet.entries() != null) {
            for (RoomEditorConfigPacket.ConfigEntryPayload payload : packet.entries()) {
                if (payload == null || payload.keyPath() == null || payload.keyPath().isBlank()) {
                    continue;
                }
                entries.add(new RoomConfigEntry(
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

        String key = roomId.toLowerCase(Locale.ROOT);
        Map<String, List<RoomConfigEntry>> byScope =
                new LinkedHashMap<>(CONFIG_BY_SCOPE.getOrDefault(key, Map.of()));
        byScope.put(scope, List.copyOf(entries));
        CONFIG_BY_SCOPE.put(key, byScope);

        RoomState updated = new RoomState(
                old.roomId(),
                old.displayName(),
                old.stateKey(),
                old.stateDisplayName(),
                old.defaultScope(),
                old.currentPlayers(),
                old.maxPlayers(),
                old.missingItems(),
                old.missingConfigIds(),
                mergeEntries(byScope),
                Set.copyOf(byScope.keySet())
        );
        Map<String, RoomState> copy = new LinkedHashMap<>(snapshot.rooms());
        copy.put(roomId, updated);
        snapshot = new Snapshot(snapshot.admin(), copy);
        // 刻意不更新时间戳：列表的"新鲜度"只由列表包决定，
        // 否则配置包每次到达都会把列表判成新鲜，导致列表再也不会刷新。
    }

    /** 按固定 scope 顺序合并已加载的分桶，渲染层只看到一条平铺列表。 */
    private static List<RoomConfigEntry> mergeEntries(Map<String, List<RoomConfigEntry>> byScope) {
        if (byScope == null || byScope.isEmpty()) {
            return List.of();
        }
        List<RoomConfigEntry> out = new ArrayList<>();
        for (String scope : SCOPE_ORDER) {
            List<RoomConfigEntry> list = byScope.get(scope);
            if (list != null) {
                out.addAll(list);
            }
        }
        for (Map.Entry<String, List<RoomConfigEntry>> entry : byScope.entrySet()) {
            if (!SCOPE_ORDER.contains(entry.getKey())) {
                out.addAll(entry.getValue());
            }
        }
        return List.copyOf(out);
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
        CONFIG_BY_SCOPE.clear();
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
            String defaultScope,
            int currentPlayers,
            int maxPlayers,
            List<String> missingItems,
            List<String> missingConfigIds,
            List<RoomConfigEntry> configEntries,
            Set<String> loadedScopes
    ) {
        public boolean hasMissingRequirements() {
            return !(missingItems == null || missingItems.isEmpty())
                || !(missingConfigIds == null || missingConfigIds.isEmpty());
        }

        /** 该 scope 的配置项是否已加载（未加载时右侧显示"展开以读取"）。 */
        public boolean isScopeLoaded(String scope) {
            return scope != null && loadedScopes != null
                    && loadedScopes.contains(scope.trim().toUpperCase(Locale.ROOT));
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
