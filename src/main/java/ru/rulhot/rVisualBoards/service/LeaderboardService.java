package ru.rulhot.rVisualBoards.service;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.ban.BanListType;
import lombok.RequiredArgsConstructor;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ban.ProfileBanList;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.hook.PunishmentHook;
import ru.rulhot.rVisualBoards.hook.SkinsRestorerHook;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot.Entry;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot.Key;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot.Standing;
import ru.rulhot.rVisualBoards.model.PunishmentStatus;
import ru.rulhot.rVisualBoards.model.Settings;
import ru.rulhot.rVisualBoards.model.Settings.Placeholders;
import ru.rulhot.rVisualBoards.model.TopDefinition;
import ru.rulhot.rVisualBoards.model.TopDefinition.Period;
import ru.rulhot.rVisualBoards.util.SchedulerUtil;
import ru.rulhot.rVisualBoards.util.PlayerHeads;
import ru.rulhot.rVisualBoards.util.logger.Logger;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static ru.rulhot.rVisualBoards.hook.PlaceholderApiHook.resolve;
import static java.util.concurrent.CompletableFuture.completedFuture;

@RequiredArgsConstructor
public final class LeaderboardService {

    private static final @NotNull String BOARD_TOKEN = "{board}";
    private static final @NotNull String TYPE_TOKEN = "{type}";
    private static final @NotNull String PLACE_TOKEN = "{place}";
    private static final char PLACEHOLDER_MARK = '%';
    private static final long FIRST_REFRESH_DELAY_TICKS = 1L;
    private static final int PERSONAL_PLACE = 0;
    private static final long MIN_ACTIVE_MILLIS = 60_000L;
    private static final long MILLIS_PER_SECOND = 1_000L;
    private static final int ACTIVE_INTERVALS = 3;

    private final @NotNull SchedulerUtil scheduler;

    private final @NotNull AtomicLong versions = new AtomicLong();

    private volatile @Nullable Source source;
    private volatile @Nullable SchedulerUtil.Task task;

    public void start(@NotNull Settings settings, @NotNull List<TopDefinition> tops, int places) {
        start(settings, tops, places, Set.of());
    }

    public void start(@NotNull Settings settings, @NotNull List<TopDefinition> tops, int places,
                      @NotNull Set<String> headBoards) {
        stop();
        Set<String> boards = new HashSet<>();
        Set<Key> defaults = new HashSet<>();
        Map<String, Placeholders> placeholders = new HashMap<>();
        Map<String, Set<String>> rowFields = new HashMap<>();
        for (TopDefinition top : tops) {
            boards.add(top.board());
            defaults.add(new Key(top.board(), top.defaultPeriod()));
            if (!top.placeholders().isEmpty()) {
                placeholders.put(top.board(), settings.advanced().placeholders().with(top.placeholders()));
            }
            if (!top.rowFields().isEmpty()) {
                rowFields.computeIfAbsent(top.board(), ignored -> new HashSet<>()).addAll(top.rowFields().values());
            }
        }
        long activeMillis = Math.max(MIN_ACTIVE_MILLIS,
                settings.updateIntervalSeconds() * MILLIS_PER_SECOND * ACTIVE_INTERVALS);
        PunishmentHook provider = settings.nicknames().punishmentsEnabled()
                ? PunishmentHook.find(Bukkit.getPluginManager()) : null;
        PunishmentLookup punishments = settings.nicknames().punishmentsEnabled()
                ? new PunishmentLookup(scheduler::runAsync, provider == null
                ? ignored -> completedFuture(PunishmentStatus.NONE) : provider::lookup) : null;
        Runnable unsubscribe = provider == null ? null : subscribe(provider, punishments);
        rowFields.replaceAll((board, templates) -> Set.copyOf(templates));
        PlayerHeads heads = headBoards.isEmpty() || !PlayerHeads.supported()
                ? null : SkinsRestorerHook.playerHeads(Bukkit.getPluginManager());
        if (!headBoards.isEmpty() && heads == null) {
            Logger.warn("Для <sprite:head> нужен сервер Minecraft 1.21.9+ с поддержкой компонентов голов");
        }
        Source next = new Source(settings.advanced().placeholders(), Map.copyOf(placeholders), Map.copyOf(rowFields), Set.copyOf(boards),
                Set.copyOf(defaults), places, activeMillis, punishments, unsubscribe, heads, Set.copyOf(headBoards));
        source = next;
        task = scheduler.runAsyncTimer(() -> refresh(next), FIRST_REFRESH_DELAY_TICKS, settings.updateIntervalTicks());
    }

    public void stop() {
        Source previous = source;
        source = null;
        if (previous != null && previous.punishments != null) {
            previous.punishments.close();
        }
        SchedulerUtil.Task current = task;
        task = null;
        if (current != null) {
            current.cancel();
        }
        if (previous != null && previous.unsubscribe != null) {
            try {
                previous.unsubscribe.run();
            } catch (RuntimeException | LinkageError error) {
                Logger.warn("Не удалось отписаться от обновлений банов: " + error.getMessage());
            }
        }
    }

    private static @Nullable Runnable subscribe(PunishmentHook provider, PunishmentLookup lookup) {
        try {
            return provider.onBanChange(lookup::invalidate);
        } catch (RuntimeException | LinkageError error) {
            Logger.warn("Не удалось подписаться на обновления банов: " + error.getMessage());
            return null;
        }
    }

    public @Nullable LeaderboardSnapshot snapshot(@NotNull String board, @NotNull Period period) {
        Source current = source;
        return current == null ? null : current.snapshots.get(new Key(board, period));
    }

    public @Nullable Standing standing(@NotNull UUID viewerId, @NotNull String board, @NotNull Period period) {
        Source current = source;
        Map<Key, Standing> entries = current == null ? null : current.standings.get(viewerId);
        return entries == null ? null : entries.get(new Key(board, period));
    }

    public void request(@NotNull String board, @NotNull Period period) {
        Source current = source;
        if (current == null || !current.boards.contains(board)) return;
        Key key = new Key(board, period);
        if (!current.defaults.contains(key)) current.requested.put(key, System.currentTimeMillis());
        if (current.snapshots.containsKey(key) || !current.loading.add(key)) {
            return;
        }
        scheduler.runAsync(() -> refreshBoard(current, key));
    }

    public void watch(@NotNull UUID viewerId, @NotNull String viewerName, @NotNull String board,
                      @NotNull Period period) {
        Source current = source;
        if (current == null || !current.boards.contains(board)) return;
        current.demands.compute(viewerId, (id, waiting) -> {
            Set<Key> keys = waiting == null ? new HashSet<>() : waiting;
            keys.add(new Key(board, period));
            return keys;
        });
    }

    public void forget(@NotNull UUID viewerId) {
        Source current = source;
        if (current != null) {
            current.standings.remove(viewerId);
            current.demands.remove(viewerId);
        }
    }

    public @NotNull CompletableFuture<Void> fetchStanding(@NotNull UUID viewerId, @NotNull String viewerName,
                                                          @NotNull String board, @NotNull Period period) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        Source current = source;
        Player player = Bukkit.getPlayer(viewerId);
        if (current == null || !current.boards.contains(board) || player == null) {
            future.complete(null);
            return future;
        }
        scheduler.runFor(player, () -> {
            try {
                if (source == current) {
                    loadStanding(current, player, new Key(board, period));
                }
            } finally {
                future.complete(null);
            }
        }, () -> future.cancel(false));
        return future;
    }

    private void refresh(@NotNull Source current) {
        if (source != current) {
            return;
        }
        PunishmentLookup lookup = current.punishments;
        if (lookup == null) {
            refreshBoards(current);
            return;
        }
        scheduler.runGlobal(() -> {
            if (source != current) return;
            lookup.serverBans(serverBans());
            scheduler.runAsync(() -> refreshBoards(current));
        });
    }

    private static Set<UUID> serverBans() {
        ProfileBanList bans = Bukkit.getBanList(BanListType.PROFILE);
        Set<UUID> ids = new HashSet<>();
        Date now = new Date();
        for (var entry : bans.getEntries()) {
            Date expiration = entry.getExpiration();
            if ((expiration == null || expiration.after(now))
                    && entry.getBanTarget() instanceof PlayerProfile profile && profile.getId() != null) {
                ids.add(profile.getId());
            }
        }
        return ids;
    }

    private void refreshBoards(@NotNull Source current) {
        if (source != current) return;
        if (current.punishments != null) current.punishments.prune();
        for (Key key : current.defaults) {
            if (current.loading.add(key)) refreshBoard(current, key);
        }
        refreshRequested(current);
        refreshStandings(current);
    }

    private void refreshRequested(@NotNull Source current) {
        long now = System.currentTimeMillis();
        for (Map.Entry<Key, Long> entry : current.requested.entrySet()) {
            Key key = entry.getKey();
            if (now - entry.getValue() > current.activeMillis) {
                if (current.requested.remove(key, entry.getValue())) current.snapshots.remove(key);
                continue;
            }
            if (current.loading.add(key)) refreshBoard(current, key);
        }
    }

    private void refreshBoard(@NotNull Source current, @NotNull Key key) {
        try {
            if (source == current) loadBoard(current, key);
        } finally {
            current.loading.remove(key);
        }
    }

    private void refreshStandings(@NotNull Source current) {
        for (UUID viewerId : current.demands.keySet()) {
            Set<Key> demand = current.demands.remove(viewerId);
            if (demand == null) {
                continue;
            }
            Player player = Bukkit.getPlayer(viewerId);
            if (player == null) {
                current.standings.remove(viewerId);
                continue;
            }
            scheduler.runFor(player, () -> {
                for (Key key : demand) {
                    if (source == current) {
                        loadStanding(current, player, key);
                    }
                }
            });
        }
    }

    private void loadBoard(@NotNull Source current, @NotNull Key key) {
        Placeholders placeholders = current.placeholders(key);
        Set<String> rowFields = current.rowFields.getOrDefault(key.id(), Set.of());
        PlayerHeads heads = current.headBoards.contains(key.id()) ? current.heads : null;
        List<Entry> entries = new ArrayList<>();
        boolean complete = false;
        for (int place = 1; place <= current.places; place++) {
            if (source != current) return;
            String name = resolve(null, fill(placeholders.name(), key, place)).trim();
            if (name.isEmpty() || name.equals(placeholders.emptyName()) || isUnresolved(name)) {
                complete = true;
                break;
            }
            String value = resolve(null, fill(placeholders.value(), key, place)).trim();
            String prefix = placeholders.prefix().isBlank()
                    ? ""
                    : resolve(null, fill(placeholders.prefix(), key, place));
            String id = placeholders.uuid().isBlank() || (heads == null && current.punishments == null)
                    ? "" : resolve(null, fill(placeholders.uuid(), key, place)).trim();
            PunishmentStatus punishment = current.punishments == null || id.isEmpty()
                    ? PunishmentStatus.NONE : current.punishments.status(id);
            entries.add(new Entry(place, isUnresolved(prefix) ? "" : prefix, name, value, punishment,
                    resolveRowFields(rowFields, key, place), heads == null ? Component.empty() : heads.find(id)));
        }
        if (source != current) {
            return;
        }
        LeaderboardSnapshot previous = current.snapshots.get(key);
        if (previous != null && previous.complete() == complete && previous.entries().equals(entries)) {
            return;
        }
        LeaderboardSnapshot snapshot = new LeaderboardSnapshot(versions.incrementAndGet(), entries, complete);
        current.snapshots.put(key, snapshot);
        Logger.debug("Обновлён борд " + key.id() + " за период " + key.period().key());
    }

    private Map<String, String> resolveRowFields(Set<String> templates, Key key, int place) {
        if (templates.isEmpty()) return Map.of();
        Map<String, String> values = new HashMap<>();
        for (String template : templates) {
            String placeholder = fill(template, key, place);
            String value = resolve(null, placeholder);
            if (!value.equals(placeholder) || !isUnresolved(placeholder)) values.put(template, value);
        }
        return values;
    }

    private void loadStanding(@NotNull Source current, @NotNull Player player, @NotNull Key key) {
        UUID viewerId = player.getUniqueId();
        Standing standing = readStanding(current, player, key);
        if (current.punishments != null) {
            standing = new Standing(standing.position(), standing.value(), standing.ranked(),
                    current.punishments.status(viewerId));
        }
        if (source != current || !player.isOnline()) return;
        current.standings.computeIfAbsent(viewerId, id -> new ConcurrentHashMap<>()).put(key, standing);
    }

    private @NotNull Standing readStanding(@NotNull Source current, @NotNull Player player, @NotNull Key key) {
        Placeholders placeholders = current.placeholders(key);
        if (placeholders.position().isBlank()) {
            return standingFromSnapshot(current, key, player.getName());
        }
        String rawPosition = resolve(player, fill(placeholders.position(), key, PERSONAL_PLACE));
        String value = resolve(player, fill(placeholders.personalValue(), key, PERSONAL_PLACE)).trim();
        boolean known = !value.isEmpty() && !value.equals(placeholders.emptyName()) && !isUnresolved(value);
        int parsed = LeaderboardSnapshot.parsePosition(rawPosition);
        int position = known && isConfirmed(current, key, parsed, player.getName()) ? parsed : LeaderboardSnapshot.UNRANKED;
        return new Standing(String.valueOf(position), known ? value : Standing.UNKNOWN.value(),
                position > LeaderboardSnapshot.UNRANKED);
    }

    private @NotNull Standing standingFromSnapshot(@NotNull Source current, @NotNull Key key, @NotNull String viewerName) {
        LeaderboardSnapshot snapshot = current.snapshots.get(key);
        if (snapshot == null) {
            return Standing.UNKNOWN;
        }
        for (Entry entry : snapshot.entries()) {
            if (entry.name().equalsIgnoreCase(viewerName)) {
                return new Standing(String.valueOf(entry.place()), entry.value(), true);
            }
        }
        return Standing.UNKNOWN;
    }

    private boolean isConfirmed(@NotNull Source current, @NotNull Key key, int position, @NotNull String viewerName) {
        LeaderboardSnapshot snapshot = current.snapshots.get(key);
        if (snapshot == null) {
            return position > LeaderboardSnapshot.UNRANKED;
        }
        return snapshot.confirmsPlace(position, viewerName);
    }

    private boolean isUnresolved(@NotNull String text) {
        return text.indexOf(PLACEHOLDER_MARK) >= 0;
    }

    private @NotNull String fill(@NotNull String template, @NotNull Key key, int place) {
        return template
                .replace(BOARD_TOKEN, key.id())
                .replace(TYPE_TOKEN, key.period().key())
                .replace(PLACE_TOKEN, String.valueOf(place));
    }

    @RequiredArgsConstructor
    private static final class Source {

        private final @NotNull Placeholders placeholders;
        private final @NotNull Map<String, Placeholders> overrides;
        private final @NotNull Map<String, Set<String>> rowFields;
        private final @NotNull Set<String> boards;
        private final @NotNull Set<Key> defaults;
        private final int places;
        private final long activeMillis;
        private final @Nullable PunishmentLookup punishments;
        private final @Nullable Runnable unsubscribe;
        private final @Nullable PlayerHeads heads;
        private final @NotNull Set<String> headBoards;
        private final @NotNull Map<Key, LeaderboardSnapshot> snapshots = new ConcurrentHashMap<>();
        private final @NotNull Map<UUID, Map<Key, Standing>> standings = new ConcurrentHashMap<>();
        private final @NotNull Map<UUID, Set<Key>> demands = new ConcurrentHashMap<>();
        private final @NotNull Map<Key, Long> requested = new ConcurrentHashMap<>();
        private final @NotNull Set<Key> loading = ConcurrentHashMap.newKeySet();

        @NotNull Placeholders placeholders(@NotNull Key key) {
            return overrides.getOrDefault(key.id(), placeholders);
        }
    }

}
