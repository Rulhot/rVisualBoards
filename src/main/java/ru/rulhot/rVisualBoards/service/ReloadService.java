package ru.rulhot.rVisualBoards.service;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.manager.ConfigManager;
import ru.rulhot.rVisualBoards.manager.HologramManager;
import ru.rulhot.rVisualBoards.manager.TopManager;
import ru.rulhot.rVisualBoards.model.BoardType;
import ru.rulhot.rVisualBoards.model.Settings;
import ru.rulhot.rVisualBoards.model.TopDefinition;
import ru.rulhot.rVisualBoards.storage.BoardRepository;
import ru.rulhot.rVisualBoards.util.SchedulerUtil;
import ru.rulhot.rVisualBoards.util.PlayerHeads;
import ru.rulhot.rVisualBoards.util.logger.Logger;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

@RequiredArgsConstructor
public final class ReloadService {

    private final @NotNull SchedulerUtil scheduler;
    private final @NotNull ConfigManager config;
    private final @NotNull TopManager tops;
    private final @NotNull BoardRepository boards;
    private final @NotNull LeaderboardService leaderboards;
    private final @NotNull HologramManager holograms;

    private final @NotNull AtomicBoolean reloading = new AtomicBoolean();
    private volatile boolean shutdown;

    public void start() {
        reload().thenAccept(result -> {
            switch (result) {
                case Result.Success(int boards, int types) ->
                        Logger.info("Табло загружено: " + boards + ", видов: " + types);
                case Result.Failed() ->
                        Logger.error("Табло не запущены: ошибка в конфиге. Исправь её и перезагрузи конфиг");
                case Result.Busy() -> {
                }
            }
        });
    }

    public synchronized void shutdown() {
        shutdown = true;
        holograms.shutdown();
        leaderboards.stop();
        boards.flush();
    }

    public @NotNull CompletableFuture<Result> reload() {
        if (shutdown) return CompletableFuture.completedFuture(new Result.Failed());
        if (!reloading.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(new Result.Busy());
        }
        CompletableFuture<Result> result = new CompletableFuture<>();
        scheduler.runAsync(() -> {
            Loaded loaded = read();
            if (loaded == null || shutdown) {
                finish(result, new Result.Failed());
                return;
            }
            scheduler.runGlobal(() -> {
                try {
                    finish(result, apply(loaded));
                } catch (RuntimeException exception) {
                    Logger.error("Не удалось применить конфигурацию, табло могут быть не запущены. "
                            + "Исправь ошибку и перезагрузи конфиг", exception);
                    finish(result, new Result.Failed());
                }
            });
        });
        return result;
    }

    private @Nullable Loaded read() {
        try {
            ConfigManager.Snapshot snapshot = config.read();
            List<BoardType> types = tops.read();
            if (snapshot == null || types == null) {
                return null;
            }
            BoardRepository.Snapshot stored = boards.readSnapshot();
            return stored == null ? null : new Loaded(snapshot, types, stored);
        } catch (RuntimeException exception) {
            Logger.error("Не удалось загрузить конфигурацию, оставляю прежнюю", exception);
            return null;
        }
    }

    private synchronized @NotNull Result apply(@NotNull Loaded loaded) {
        if (shutdown) {
            return new Result.Failed();
        }
        Settings settings = loaded.config().settings();
        List<TopDefinition> allTops = loaded.types().stream().flatMap(type -> type.tops().stream()).toList();
        int places = loaded.types().stream()
                .mapToInt(type -> type.layout().paged()
                        ? Math.max(settings.scroll().maxPlaces(), type.layout().table().rows())
                        : settings.scroll().loadedPlaces(type.layout().table().rows()))
                .max()
                .orElse(0);
        if (!boards.apply(loaded.boards())) {
            Logger.warn("Табло изменились во время чтения файлов. Повтори перезагрузку");
            return new Result.Failed();
        }
        holograms.stop();
        leaderboards.stop();
        config.apply(loaded.config());
        tops.apply(loaded.types());
        Logger.setDebugEnabled(settings.debug());
        var headBoards = loaded.types().stream()
                .flatMap(type -> type.tops().stream().filter(top -> showsHeads(type, top)))
                .map(TopDefinition::board).collect(Collectors.toUnmodifiableSet());
        leaderboards.start(settings, allTops, places, headBoards);
        holograms.start();
        Logger.debug("Конфигурация применена: boards=" + holograms.size() + ", types=" + loaded.types().size());
        return new Result.Success(holograms.size(), loaded.types().size());
    }

    private static boolean showsHeads(@NotNull BoardType type, @NotNull TopDefinition top) {
        var columns = type.layout().columns().ordered();
        if (columns.getFirst().content() != null) {
            return columns.stream().anyMatch(column -> column.content().text().contains(PlayerHeads.TAG));
        }
        return top.format(TopDefinition.FormatKey.ROW_PLACE).contains(PlayerHeads.TAG)
                || top.format(TopDefinition.FormatKey.ROW_NAME).contains(PlayerHeads.TAG)
                || top.format(TopDefinition.FormatKey.ROW_VALUE).contains(PlayerHeads.TAG);
    }

    private void finish(@NotNull CompletableFuture<Result> future, @NotNull Result result) {
        reloading.set(false);
        future.complete(result);
    }

    public sealed interface Result {

        record Success(int boards, int types) implements Result {
        }

        record Busy() implements Result {
        }

        record Failed() implements Result {
        }
    }

    private record Loaded(@NotNull ConfigManager.Snapshot config, @NotNull List<BoardType> types,
                          @NotNull BoardRepository.Snapshot boards) {
    }
}
