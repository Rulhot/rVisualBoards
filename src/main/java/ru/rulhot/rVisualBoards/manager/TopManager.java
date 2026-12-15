package ru.rulhot.rVisualBoards.manager;

import net.kyori.adventure.key.InvalidKeyException;
import net.kyori.adventure.key.Key;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.model.BoardLayout;
import ru.rulhot.rVisualBoards.model.BoardLayout.Buttons;
import ru.rulhot.rVisualBoards.model.BoardLayout.Clicks;
import ru.rulhot.rVisualBoards.model.BoardLayout.Clicks.MouseKey;
import ru.rulhot.rVisualBoards.model.BoardLayout.Colors;
import ru.rulhot.rVisualBoards.model.BoardLayout.Column;
import ru.rulhot.rVisualBoards.model.BoardLayout.ColumnContent;
import ru.rulhot.rVisualBoards.model.BoardLayout.Columns;
import ru.rulhot.rVisualBoards.model.BoardLayout.Spacing;
import ru.rulhot.rVisualBoards.model.BoardLayout.Tabs;
import ru.rulhot.rVisualBoards.model.BoardLayout.Table;
import ru.rulhot.rVisualBoards.model.BoardType;
import ru.rulhot.rVisualBoards.model.PlacedBoard;
import ru.rulhot.rVisualBoards.model.Settings.Placeholders;
import ru.rulhot.rVisualBoards.model.TopDefinition;
import ru.rulhot.rVisualBoards.model.TopDefinition.FormatKey;
import ru.rulhot.rVisualBoards.model.TopDefinition.Period;
import ru.rulhot.rVisualBoards.util.logger.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

@RequiredArgsConstructor
public final class TopManager {

    private static final @NotNull String EXTENSION = ".yml";
    private static final @NotNull String SEPARATOR = "/";
    private static final String TABLE_COLUMNS = "table-columns";
    private static final Set<String> STANDARD_FIELDS = Set.of("place", "prefix", "name", "value", "position", "period");

    private final @NotNull JavaPlugin plugin;
    private final @NotNull File jar;

    private volatile @NotNull Map<String, BoardType> types = Map.of();

    public @Nullable List<BoardType> read() {
        Path folder = plugin.getDataFolder().toPath().resolve(BoardType.FOLDER);
        saveBundled();
        List<Path> files;
        try (Stream<Path> listed = Files.list(folder)) {
            files = listed.filter(path -> path.getFileName().toString().endsWith(EXTENSION)).sorted().toList();
        } catch (IOException exception) {
            Logger.error("Не удалось прочитать папку " + BoardType.FOLDER, exception);
            return null;
        }
        Map<String, BoardType> result = new LinkedHashMap<>();
        for (Path path : files) {
            String fileName = path.getFileName().toString();
            String name = BoardType.FOLDER + SEPARATOR + fileName;
            String id = PlacedBoard.normalizeId(fileName.substring(0, fileName.length() - EXTENSION.length()));
            if (!PlacedBoard.isValidId(id) || result.containsKey(id)) {
                Logger.warn("[" + name + "] имя файла должно быть из латиницы, цифр, _ и - (до 32 символов) и не повторяться, пропускаю");
                continue;
            }
            ConfigFile file = ConfigFile.read(path, name);
            if (file == null) {
                return null;
            }
            List<TopDefinition> tops = parseTops(file);
            if (!tops.isEmpty()) {
                result.put(id, new BoardType(id, parseLayout(file), tops));
            }
        }
        if (result.isEmpty()) {
            Logger.warn("В папке " + BoardType.FOLDER + " нет ни одного файла с топами, табло не появятся");
        }
        return List.copyOf(result.values());
    }

    private void saveBundled() {
        try (JarFile file = new JarFile(jar)) {
            file.stream().map(JarEntry::getName)
                    .filter(name -> name.startsWith(BoardType.FOLDER + SEPARATOR) && name.endsWith(EXTENSION))
                    .filter(name -> Files.notExists(plugin.getDataFolder().toPath().resolve(name)))
                    .forEach(name -> plugin.saveResource(name, false));
        } catch (IOException exception) {
            Logger.error("Не удалось достать папку " + BoardType.FOLDER + " из jar плагина", exception);
        }
    }

    public void apply(@NotNull List<BoardType> loaded) {
        Map<String, BoardType> indexed = new LinkedHashMap<>();
        for (BoardType type : loaded) {
            indexed.put(type.id(), type);
        }
        types = Collections.unmodifiableMap(indexed);
    }

    public @Nullable BoardType find(@NotNull String id) {
        return types.get(id);
    }

    public @NotNull List<String> ids() {
        return List.copyOf(types.keySet());
    }

    static @NotNull List<TopDefinition> parseTops(@NotNull ConfigFile file) {
        Map<FormatKey, String> defaults = parseFormats(file, TopDefinition.FORMATS, Map.of());
        Map<String, String> placeholders = parsePlaceholders(file, TopDefinition.PLACEHOLDERS, Map.of());
        Map<String, String> rowFields = parseRowFields(file, TopDefinition.ROW_FIELDS, Map.of());
        List<Period> periods = file.enumList(TopDefinition.PERIODS, Period.class, TopDefinition.DEFAULT_PERIODS);
        Map<Period, String> periodNames = parsePeriodNames(file);
        List<String> rowClick = file.stringList(TopDefinition.ROW_CLICK, List.of());
        Map<String, TopDefinition> result = new LinkedHashMap<>();
        for (String key : file.keys(TopDefinition.TOPS)) {
            TopDefinition top = parseTop(file, key, defaults, placeholders, rowFields, periods, periodNames, rowClick);
            if (top != null && result.putIfAbsent(top.id(), top) != null) {
                file.warn(ConfigFile.join(TopDefinition.TOPS, key), "топ с таким ID уже есть, пропускаю");
            }
        }
        if (result.isEmpty()) {
            Logger.warn("[" + file.name() + "] в секции " + TopDefinition.TOPS + " нет ни одного топа, пропускаю");
        }
        return List.copyOf(result.values());
    }

    static @NotNull BoardLayout parseLayout(@NotNull ConfigFile file) {
        Table table = parseTable(file);
        Columns columns = parseColumns(file, table.width());
        return new BoardLayout(
                file.bool("paged", false),
                table,
                parseButtons(file),
                parseTabs(file),
                columns,
                parseColors(file),
                parseSpacing(file),
                new BoardLayout.Scrollbar(
                        file.bool(BoardLayout.Scrollbar.ENABLED, BoardLayout.Scrollbar.NONE.enabled()),
                        thickness(file, BoardLayout.Scrollbar.WIDTH, BoardLayout.Scrollbar.NONE.width()),
                        spacing(file, BoardLayout.Scrollbar.MARGIN, BoardLayout.Scrollbar.NONE.margin()),
                        file.color(BoardLayout.Scrollbar.TRACK, BoardLayout.Scrollbar.NONE.track()),
                        file.color(BoardLayout.Scrollbar.THUMB, BoardLayout.Scrollbar.NONE.thumb())),
                new BoardLayout.Footer(
                        spacing(file, BoardLayout.Footer.HEIGHT, BoardLayout.Footer.NONE.height()),
                        file.color(BoardLayout.Footer.COLOR, BoardLayout.Footer.NONE.color())),
                parseClicks(file), parseTextures(file, columns));
    }

    private static BoardLayout.Textures parseTextures(ConfigFile file, Columns columns) {
        if (!file.isSection("textures")) return BoardLayout.Textures.NONE;
        Key font;
        try {
            font = Key.key(file.string("textures.font", "minecraft:default"));
        } catch (InvalidKeyException exception) {
            file.warn("textures.font", "неверный ID шрифта, оставляю однотонные панели");
            return BoardLayout.Textures.NONE;
        }
        Map<String, Integer> glyphs = new LinkedHashMap<>();
        for (String panel : BoardLayout.Textures.PANELS) {
            readTexture(file, glyphs, panel);
        }
        for (Column column : columns.ordered()) {
            for (String rank : BoardLayout.Textures.RANKS) {
                readTexture(file, glyphs, "cells." + column.id() + "." + rank);
            }
        }
        return new BoardLayout.Textures(font, glyphs);
    }

    private static void readTexture(ConfigFile file, Map<String, Integer> glyphs, String key) {
        String path = "textures." + key;
        String glyph = file.string(path, "");
        if (glyph.isEmpty()) return;
        if (glyph.codePointCount(0, glyph.length()) != 1 || glyph.isBlank()) {
            file.warn(path, "ожидается один символ bitmap-шрифта");
            return;
        }
        glyphs.put(key, glyph.codePointAt(0));
    }

    private static @NotNull Clicks parseClicks(@NotNull ConfigFile file) {
        return new Clicks(
                file.enumValue(Clicks.TOPS, MouseKey.class, Clicks.ANY.tops()),
                file.enumValue(Clicks.ARROWS, MouseKey.class, Clicks.ANY.arrows()),
                file.enumValue(Clicks.PERIODS, MouseKey.class, Clicks.ANY.periods()),
                file.enumValue(Clicks.TABLE, MouseKey.class, Clicks.ANY.table()));
    }

    private static @Nullable TopDefinition parseTop(@NotNull ConfigFile file, @NotNull String key,
                                                   @NotNull Map<FormatKey, String> defaults,
                                                   @NotNull Map<String, String> placeholders,
                                                   @NotNull Map<String, String> rowFields,
                                                   @NotNull List<Period> periods,
                                                   @NotNull Map<Period, String> periodNames,
                                                   @NotNull List<String> rowClick) {
        String path = ConfigFile.join(TopDefinition.TOPS, key);
        if (!file.isSection(path)) {
            file.warn(path, "ожидается секция с настройками топа, пропускаю");
            return null;
        }
        String board = file.string(ConfigFile.join(path, TopDefinition.BOARD), "").trim();
        if (board.isEmpty()) {
            file.warn(ConfigFile.join(path, TopDefinition.BOARD), "не указан борд ajLeaderboards, пропускаю");
            return null;
        }
        String id = key.toLowerCase(Locale.ROOT);
        return new TopDefinition(
                id,
                board,
                file.enumList(ConfigFile.join(path, TopDefinition.PERIODS), Period.class, periods),
                file.string(ConfigFile.join(path, TopDefinition.LABEL), id),
                file.string(ConfigFile.join(path, TopDefinition.TITLE), ""),
                file.optionalColor(ConfigFile.join(path, TopDefinition.BUTTON_COLOR)),
                parseFormats(file, ConfigFile.join(path, TopDefinition.FORMATS), defaults),
                parsePlaceholders(file, ConfigFile.join(path, TopDefinition.PLACEHOLDERS), placeholders),
                parseRowFields(file, ConfigFile.join(path, TopDefinition.ROW_FIELDS), rowFields),
                periodNames,
                file.stringList(ConfigFile.join(path, TopDefinition.ROW_CLICK), rowClick),
                file.sound(ConfigFile.join(path, TopDefinition.SWITCH_SOUND)));
    }

    private static Map<String, String> parseRowFields(ConfigFile file, String path, Map<String, String> defaults) {
        Map<String, String> fields = new LinkedHashMap<>(defaults);
        for (String id : file.keys(path)) {
            String key = ConfigFile.join(path, id);
            if (!PlacedBoard.isValidId(id) || STANDARD_FIELDS.contains(id)) {
                file.warn(key, "ожидается свободный ID поля из латиницы, цифр, _ и -");
                continue;
            }
            String template = file.string(key, "");
            if (template.isBlank()) fields.remove(id);
            else fields.put(id, template);
        }
        return fields;
    }

    private static @NotNull Map<String, String> parsePlaceholders(@NotNull ConfigFile file, @NotNull String path,
                                                                 @NotNull Map<String, String> fallback) {
        Map<String, String> placeholders = new LinkedHashMap<>(fallback);
        for (String key : file.keys(path)) {
            if (!Placeholders.KEYS.contains(key)) {
                file.warn(ConfigFile.join(path, key), "неизвестный ключ, допустимы " + Placeholders.KEYS);
                continue;
            }
            String template = file.string(ConfigFile.join(path, key), "");
            if (template.isBlank() && Placeholders.REQUIRED_KEYS.contains(key)) {
                file.warn(ConfigFile.join(path, key), "шаблон не может быть пустым, пропускаю");
                continue;
            }
            placeholders.put(key, template);
        }
        return placeholders;
    }

    private static @NotNull Map<Period, String> parsePeriodNames(@NotNull ConfigFile file) {
        Map<Period, String> names = new EnumMap<>(Period.class);
        for (Period period : Period.values()) {
            names.put(period, file.string(ConfigFile.join(TopDefinition.PERIOD_NAMES, period.key()), period.key()));
        }
        return names;
    }

    private static @NotNull Map<FormatKey, String> parseFormats(@NotNull ConfigFile file, @NotNull String path,
                                                              @NotNull Map<FormatKey, String> fallback) {
        Map<FormatKey, String> formats = new EnumMap<>(FormatKey.class);
        for (FormatKey key : FormatKey.values()) {
            formats.put(key, file.string(ConfigFile.join(path, key.path()), fallback.getOrDefault(key, "")));
        }
        return formats;
    }

    private static @NotNull Table parseTable(@NotNull ConfigFile file) {
        return new Table(
                file.decimal(Table.WIDTH, Table.DEFAULT_WIDTH, Table.MIN_WIDTH, Table.MAX_WIDTH),
                file.integer(Table.ROWS, Table.DEFAULT_ROWS, Table.MIN_ROWS, Table.MAX_ROWS),
                scale(file, Table.TEXT_SCALE, Table.DEFAULT_TEXT_SCALE),
                scale(file, Table.TITLE_SCALE, Table.DEFAULT_TITLE_SCALE),
                file.bool(Table.PERSONAL_ROW, Table.DEFAULT_PERSONAL_ROW),
                file.bool(Table.SHADOW, Table.DEFAULT_SHADOW),
                file.bool(Table.FULL_BRIGHT, Table.DEFAULT_FULL_BRIGHT));
    }

    private static @NotNull Buttons parseButtons(@NotNull ConfigFile file) {
        return new Buttons(
                file.bool(Buttons.ENABLED, Buttons.DEFAULT_ENABLED),
                file.integer(Buttons.VISIBLE, Buttons.DEFAULT_VISIBLE, Buttons.MIN_VISIBLE, Buttons.MAX_VISIBLE),
                file.bool(Buttons.ARROWS, Buttons.DEFAULT_ARROWS),
                height(file, Buttons.HEIGHT, Buttons.DEFAULT_HEIGHT),
                scale(file, Buttons.TEXT_SCALE, Buttons.DEFAULT_TEXT_SCALE),
                height(file, Buttons.ARROW_WIDTH, Buttons.DEFAULT_ARROW_WIDTH),
                file.enumValue(Buttons.SIDE, Buttons.Side.class, Buttons.DEFAULT_SIDE),
                file.decimal(Buttons.SIDE_WIDTH, Buttons.DEFAULT_SIDE_WIDTH, Buttons.MIN_SIDE_WIDTH,
                        Buttons.MAX_SIDE_WIDTH),
                file.integer(Buttons.AUTO_SWITCH, 0, 0, 3600));
    }

    private static @NotNull Tabs parseTabs(@NotNull ConfigFile file) {
        return new Tabs(
                file.bool(Tabs.ENABLED, Tabs.DEFAULT_ENABLED),
                height(file, Tabs.HEIGHT, Tabs.DEFAULT_HEIGHT),
                scale(file, Tabs.TEXT_SCALE, Tabs.DEFAULT_TEXT_SCALE));
    }

    private static @NotNull Columns parseColumns(@NotNull ConfigFile file, double width) {
        if (file.isSection(TABLE_COLUMNS)) {
            List<Column> columns = new ArrayList<>();
            for (String id : file.keys(TABLE_COLUMNS)) {
                String path = ConfigFile.join(TABLE_COLUMNS, id);
                if (!PlacedBoard.isValidId(id) || !file.isSection(path)) {
                    file.warn(path, "ожидается колонка с ID из латиницы, цифр, _ и -");
                    continue;
                }
                double from = file.decimal(ConfigFile.join(path, Columns.FROM), -width / 2D);
                double to = file.decimal(ConfigFile.join(path, Columns.TO), width / 2D);
                if (from < -width / 2D || to > width / 2D || !(to > from)) {
                    file.warn(path, "границы колонки должны идти слева направо и помещаться в table.width");
                    continue;
                }
                String text = file.string(ConfigFile.join(path, "text"), "");
                ColumnContent content = new ColumnContent(
                        file.string(ConfigFile.join(path, "header"), ""), text,
                        file.string(ConfigFile.join(path, "empty"), ""),
                        file.string(ConfigFile.join(path, "personal"), ""),
                        file.bool(ConfigFile.join(path, "highlight-own"), text.contains("{name}")));
                columns.add(new Column(from, to,
                        file.enumValue(ConfigFile.join(path, Columns.ALIGN), TextDisplay.TextAlignment.class,
                                TextDisplay.TextAlignment.CENTER), id, content));
            }
            if (!columns.isEmpty()) return new Columns(columns);
            file.warn(TABLE_COLUMNS, "нет корректных колонок, использую стандартные");
        }
        return new Columns(
                parseColumn(file, Columns.PLACE, Columns.DEFAULT_PLACE),
                parseColumn(file, Columns.NAME, Columns.DEFAULT_NAME),
                parseColumn(file, Columns.VALUE, Columns.DEFAULT_VALUE));
    }

    private static @NotNull Column parseColumn(@NotNull ConfigFile file, @NotNull String path,
                                               @NotNull Column fallback) {
        Column column = new Column(
                file.decimal(ConfigFile.join(path, Columns.FROM), fallback.from()),
                file.decimal(ConfigFile.join(path, Columns.TO), fallback.to()),
                file.enumValue(ConfigFile.join(path, Columns.ALIGN), TextDisplay.TextAlignment.class, fallback.align()));
        if (column.to() > column.from()) {
            return column;
        }
        file.warn(path, "to (" + column.to() + ") должно быть больше from (" + column.from()
                + "), используются границы по умолчанию");
        return fallback;
    }

    private static @NotNull Colors parseColors(@NotNull ConfigFile file) {
        return new Colors(
                file.color(Colors.TITLE, Colors.DEFAULT_TITLE),
                file.color(Colors.HEADER, Colors.DEFAULT_HEADER),
                file.color(Colors.COLUMN, Colors.DEFAULT_COLUMN),
                file.color(Colors.PERSONAL_ROW, Colors.DEFAULT_PERSONAL_ROW),
                file.color(Colors.BUTTON, Colors.DEFAULT_BUTTON),
                file.color(Colors.BUTTON_SELECTED, Colors.DEFAULT_BUTTON_SELECTED),
                file.color(Colors.ARROW, Colors.DEFAULT_ARROW),
                file.color(Colors.TAB, Colors.DEFAULT_TAB),
                file.color(Colors.TAB_SELECTED, Colors.DEFAULT_TAB_SELECTED));
    }

    private static @NotNull Spacing parseSpacing(@NotNull ConfigFile file) {
        return new Spacing(
                spacing(file, Spacing.PADDING, Spacing.DEFAULT_PADDING),
                height(file, Spacing.TITLE_HEIGHT, Spacing.DEFAULT_TITLE_HEIGHT),
                spacing(file, Spacing.SUBTITLE_HEIGHT, Spacing.DEFAULT_SUBTITLE_HEIGHT),
                height(file, Spacing.HEADER_HEIGHT, Spacing.DEFAULT_HEADER_HEIGHT),
                spacing(file, Spacing.GAP, Spacing.DEFAULT_GAP),
                spacing(file, Spacing.CELL_PADDING, Spacing.DEFAULT_CELL_PADDING),
                spacing(file, Spacing.BUTTONS_MARGIN, Spacing.DEFAULT_BUTTONS_MARGIN),
                spacing(file, Spacing.BUTTONS_GAP, Spacing.DEFAULT_BUTTONS_GAP),
                file.decimal(Spacing.DEPTH_STEP, Spacing.DEFAULT_DEPTH_STEP, BoardLayout.MIN_SPACING,
                        Spacing.MAX_DEPTH_STEP));
    }

    private static double scale(@NotNull ConfigFile file, @NotNull String path, double fallback) {
        return file.decimal(path, fallback, BoardLayout.MIN_SCALE, BoardLayout.MAX_SCALE);
    }

    private static double height(@NotNull ConfigFile file, @NotNull String path, double fallback) {
        return file.decimal(path, fallback, BoardLayout.MIN_HEIGHT, BoardLayout.MAX_HEIGHT);
    }

    private static double thickness(@NotNull ConfigFile file, @NotNull String path, double fallback) {
        return file.decimal(path, fallback, BoardLayout.MIN_THICKNESS, BoardLayout.MAX_HEIGHT);
    }

    private static double spacing(@NotNull ConfigFile file, @NotNull String path, double fallback) {
        return file.decimal(path, fallback, BoardLayout.MIN_SPACING, BoardLayout.MAX_SPACING);
    }
}
