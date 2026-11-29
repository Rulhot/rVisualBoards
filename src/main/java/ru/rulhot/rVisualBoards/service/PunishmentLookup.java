package ru.rulhot.rVisualBoards.service;

import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.model.PunishmentStatus;
import ru.rulhot.rVisualBoards.util.logger.Logger;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

final class PunishmentLookup {

    private static final int MAX_PENDING = 8;
    private static final long TTL = TimeUnit.SECONDS.toNanos(30);
    private static final long MAX_AGE = TimeUnit.MINUTES.toNanos(2);

    private final Executor executor;
    private final Function<UUID, CompletionStage<PunishmentStatus>> provider;
    private final Map<UUID, Cached> entries = new HashMap<>();
    private final Queue<Request> waiting = new ArrayDeque<>();
    private volatile Set<UUID> serverBans = Set.of();
    private int pending;
    private boolean closed;

    PunishmentLookup(Executor executor, Function<UUID, CompletionStage<PunishmentStatus>> provider) {
        this.executor = executor;
        this.provider = provider;
    }

    PunishmentStatus status(String raw) {
        UUID id = parseId(raw);
        return id == null ? PunishmentStatus.NONE : status(id);
    }

    private static @Nullable UUID parseId(@Nullable String raw) {
        if (raw == null) return null;
        if (raw.length() == 32) {
            raw = raw.substring(0, 8) + "-" + raw.substring(8, 12) + "-" + raw.substring(12, 16)
                    + "-" + raw.substring(16, 20) + "-" + raw.substring(20);
        }
        if (raw.length() != 36) return null;
        try {
            UUID id = UUID.fromString(raw);
            return id.toString().equalsIgnoreCase(raw) ? id : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    void serverBans(Set<UUID> ids) {
        serverBans = Set.copyOf(ids);
    }

    void invalidate(String raw) {
        UUID id = parseId(raw);
        if (id == null) return;
        synchronized (entries) {
            entries.remove(id);
        }
    }

    PunishmentStatus status(UUID id) {
        long now = System.nanoTime();
        Request request;
        synchronized (entries) {
            if (closed) return PunishmentStatus.NONE;
            if (serverBans.contains(id)) return PunishmentStatus.BANNED;
            Cached cached = entries.get(id);
            if (cached != null && !cached.olderThan(now, TTL)) {
                return cached.status();
            }
            PunishmentStatus previous = cached == null ? PunishmentStatus.NONE : cached.status();
            Cached next = new Cached(previous, new CompletableFuture<>());
            entries.put(id, next);
            request = new Request(id, next);
            if (pending >= MAX_PENDING) {
                waiting.add(request);
                return previous;
            }
            pending++;
        }
        submit(request);
        return request.cached().status();
    }

    void prune() {
        long now = System.nanoTime();
        synchronized (entries) {
            entries.values().removeIf(cached -> cached.olderThan(now, MAX_AGE));
        }
    }

    void close() {
        synchronized (entries) {
            closed = true;
            waiting.clear();
            entries.clear();
        }
    }

    private void submit(Request request) {
        try {
            executor.execute(() -> query(request));
        } catch (RuntimeException error) {
            complete(request.cached(), null, error);
        }
    }

    private void query(Request request) {
        synchronized (entries) {
            if (closed) return;
        }
        try {
            provider.apply(request.id()).whenComplete((status, error) -> complete(request.cached(), status, error));
        } catch (RuntimeException | LinkageError error) {
            complete(request.cached(), null, error);
        }
    }

    private void complete(Cached cached, PunishmentStatus status, Throwable error) {
        Request next;
        synchronized (entries) {
            cached.result().complete(new Checked(status == null ? PunishmentStatus.NONE : status, System.nanoTime()));
            next = waiting.poll();
            if (next == null) pending--;
        }
        if (error != null) {
            Logger.debug("Не удалось проверить наказание: " + error.getMessage());
        }
        if (next != null) submit(next);
    }

    private record Request(UUID id, Cached cached) {
    }

    private record Checked(PunishmentStatus status, long checkedAt) {
    }

    private record Cached(PunishmentStatus previous, CompletableFuture<Checked> result) {

        PunishmentStatus status() {
            Checked checked = result.getNow(null);
            return checked == null ? previous : checked.status();
        }

        boolean olderThan(long now, long age) {
            Checked checked = result.getNow(null);
            return checked != null && now - checked.checkedAt() >= age;
        }
    }
}
