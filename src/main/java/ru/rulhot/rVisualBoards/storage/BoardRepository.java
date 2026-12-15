package ru.rulhot.rVisualBoards.storage;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.manager.ConfigFile;
import ru.rulhot.rVisualBoards.model.PlacedBoard;
import ru.rulhot.rVisualBoards.util.SchedulerUtil;
import ru.rulhot.rVisualBoards.util.logger.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class BoardRepository {

    private static final @NotNull String FILE = "data/boards.yml";
    private static final @NotNull String ROOT = "boards";
    private static final @NotNull String TYPE = "type";
    private static final @NotNull String WORLD = "world";
    private static final @NotNull String X = "x";
    private static final @NotNull String Y = "y";
    private static final @NotNull String Z = "z";
    private static final @NotNull String YAW = "yaw";
    private static final @NotNull String SCALE = "scale";
    private static final @NotNull String DEFAULT_TOP = "default-top";
    private static final @NotNull String HIDDEN = "hidden";

    private final @NotNull Path path;
    private final @NotNull Consumer<Runnable> async;
    private final @NotNull Object fileLock = new Object();
    private final @NotNull Object stateLock = new Object();

    private volatile @NotNull Map<String, PlacedBoard> boards = new ConcurrentHashMap<>();
    private long revision;
    private boolean loaded;
    private boolean dirty;

    public BoardRepository(@NotNull JavaPlugin plugin, @NotNull SchedulerUtil scheduler) {
        this(plugin.getDataFolder().toPath().resolve(FILE), scheduler::runAsync);
    }

    BoardRepository(@NotNull Path path, @NotNull Consumer<Runnable> async) {
        this.path = path;
        this.async = async;
    }

    public boolean load() {
        Snapshot snapshot = readSnapshot();
        return snapshot != null && apply(snapshot);
    }

    public @Nullable Snapshot readSnapshot() {
        synchronized (fileLock) {
            flush();
            long readRevision;
            Map<String, PlacedBoard> current;
            synchronized (stateLock) {
                if (dirty) return null;
                readRevision = revision;
                current = boards;
            }
            if (Files.notExists(path)) return new Snapshot(readRevision, current);
            YamlConfiguration yaml = read(path.toFile());
            if (yaml == null) return null;
            ConfigurationSection root = yaml.getConfigurationSection(ROOT);
            if (root == null && !yaml.getKeys(false).isEmpty()) {
                Logger.error("В " + FILE + " ожидается секция " + ROOT);
                return null;
            }
            Map<String, PlacedBoard> parsed = parse(root);
            return parsed == null ? null : new Snapshot(readRevision, parsed);
        }
    }

    public boolean apply(@NotNull Snapshot snapshot) {
        synchronized (stateLock) {
            if (snapshot.revision() != revision || dirty) return false;
            boards = new ConcurrentHashMap<>(snapshot.boards());
            revision++;
            loaded = true;
            return true;
        }
    }

    private @Nullable YamlConfiguration read(@NotNull File file) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
            return yaml;
        } catch (InvalidConfigurationException exception) {
            Logger.error("Ошибка в " + FILE + ", табло не загружены: " + exception.getMessage());
            return null;
        } catch (IOException exception) {
            Logger.error("Не удалось прочитать " + FILE + ", табло не загружены", exception);
            return null;
        }
    }

    public @Nullable PlacedBoard find(@NotNull String id) {
        return boards.get(id);
    }

    public @NotNull List<PlacedBoard> all() {
        return boards.values().stream()
                .sorted(Comparator.comparing(PlacedBoard::id))
                .toList();
    }

    public @NotNull List<String> ids() {
        return boards.keySet().stream().sorted().toList();
    }

    public boolean insert(@NotNull PlacedBoard board) {
        synchronized (stateLock) {
            if (boards.putIfAbsent(board.id(), board) != null) return false;
            changed();
        }
        async.accept(this::flush);
        return true;
    }

    public boolean replace(@NotNull PlacedBoard current, @NotNull PlacedBoard edited) {
        synchronized (stateLock) {
            if (!boards.replace(current.id(), current, edited)) return false;
            changed();
        }
        async.accept(this::flush);
        return true;
    }

    public @Nullable PlacedBoard delete(@NotNull String id) {
        PlacedBoard removed;
        synchronized (stateLock) {
            removed = boards.remove(id);
            if (removed == null) return null;
            changed();
        }
        async.accept(this::flush);
        return removed;
    }

    private void changed() {
        revision++;
        dirty = true;
    }

    private static @Nullable Map<String, PlacedBoard> parse(@Nullable ConfigurationSection root) {
        Map<String, PlacedBoard> read = new HashMap<>();
        if (root == null) {
            return read;
        }
        for (String rawId : root.getKeys(false)) {
            String id = PlacedBoard.normalizeId(rawId);
            ConfigurationSection section = root.getConfigurationSection(rawId);
            String world = section == null ? null : section.getString(WORLD);
            if (!PlacedBoard.isValidId(id) || section == null || world == null || world.isBlank()) {
                Logger.error("[" + FILE + "] табло '" + rawId + "' повреждено: неверный ID или нет мира");
                return null;
            }
            String defaultTop = section.getString(DEFAULT_TOP);
            if (read.containsKey(id)) {
                Logger.error("[" + FILE + "] повторяющийся ID табло: " + id);
                return null;
            }
            read.put(id, new PlacedBoard(
                    id,
                    section.getString(TYPE, "").toLowerCase(Locale.ROOT),
                    world,
                    section.getDouble(X),
                    section.getDouble(Y),
                    section.getDouble(Z),
                    (float) section.getDouble(YAW),
                    readScale(id, section),
                    defaultTop == null ? null : defaultTop.toLowerCase(Locale.ROOT),
                    section.getBoolean(HIDDEN, false)));
        }
        return read;
    }

    private static double readScale(@NotNull String id, @NotNull ConfigurationSection section) {
        double scale = section.getDouble(SCALE, PlacedBoard.DEFAULT_SCALE);
        if (PlacedBoard.isValidScale(scale)) {
            return scale;
        }
        Logger.warn("[" + FILE + "] размер вне диапазона " + PlacedBoard.MIN_SCALE + ".." + PlacedBoard.MAX_SCALE
                + " у табло '" + id + "', беру " + PlacedBoard.DEFAULT_SCALE);
        return PlacedBoard.DEFAULT_SCALE;
    }

    public void flush() {
        synchronized (fileLock) {
            List<PlacedBoard> saving;
            synchronized (stateLock) {
                if (!loaded || !dirty) return;
                saving = new ArrayList<>(boards.values());
                dirty = false;
            }
            saving.sort(Comparator.comparing(PlacedBoard::id));
            YamlConfiguration yaml = new YamlConfiguration();
            ConfigurationSection root = yaml.createSection(ROOT);
            for (PlacedBoard board : saving) {
                ConfigurationSection section = root.createSection(board.id());
                section.set(TYPE, board.type());
                section.set(WORLD, board.world());
                section.set(X, board.x());
                section.set(Y, board.y());
                section.set(Z, board.z());
                section.set(YAW, (double) board.yaw());
                section.set(SCALE, board.scale());
                section.set(DEFAULT_TOP, board.defaultTop());
                section.set(HIDDEN, board.hidden() ? true : null);
            }
            try {
                ConfigFile.writeAtomically(path, yaml.saveToString());
            } catch (IOException exception) {
                synchronized (stateLock) {
                    dirty = true;
                }
                Logger.error("Не удалось сохранить " + FILE, exception);
            }
        }
    }

    public record Snapshot(long revision, @NotNull Map<String, PlacedBoard> boards) {
        public Snapshot {
            boards = Map.copyOf(boards);
        }
    }
}
