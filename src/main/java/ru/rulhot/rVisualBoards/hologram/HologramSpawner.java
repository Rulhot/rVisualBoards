package ru.rulhot.rVisualBoards.hologram;

import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.player.User;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.entity.TextDisplay;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.hologram.HologramView.Button;
import ru.rulhot.rVisualBoards.hologram.HologramView.Cell;
import ru.rulhot.rVisualBoards.hologram.HologramView.Group;
import ru.rulhot.rVisualBoards.hologram.HologramView.GroupKind;
import ru.rulhot.rVisualBoards.model.BoardLayout;
import ru.rulhot.rVisualBoards.model.BoardLayout.Column;
import ru.rulhot.rVisualBoards.model.TopDefinition;
import ru.rulhot.rVisualBoards.model.TopDefinition.Period;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

final class HologramSpawner {

    private static final int LINE_WIDTH = 100_000;
    private static final double SPACE_PIXELS = 4D;
    private static final double VANILLA_VIEW_DISTANCE = 64D;
    private static final int MAX_LIGHT = 15;
    private static final @NotNull String SPACE = " ";
    private static final @NotNull String LINE_BREAK = "\n";
    private static final @NotNull Color TRANSPARENT = BoardLayout.TRANSPARENT;

    private final @NotNull HologramContext context;
    private final @NotNull String boardId;
    private final @NotNull BoardGeometry geometry;
    private final @NotNull List<Column> columns;
    private final @NotNull BoardLayout.Table table;
    private final @NotNull BoardLayout.Buttons buttons;
    private final @NotNull BoardLayout.Tabs tabs;
    private final @NotNull BoardLayout.Colors colors;
    private final @NotNull BoardLayout.Spacing spacing;
    private final @NotNull BoardLayout.Scrollbar scrollbar;
    private final @NotNull BoardLayout.Footer footer;
    private final @NotNull BoardLayout.Textures textures;
    private final @NotNull List<List<TexturePanel.Sprite>> cellSprites;
    private final @Nullable BoardGeometry.Box summary;
    private final boolean separateSummaryText;

    HologramSpawner(@NotNull HologramContext context, @NotNull String boardId, @NotNull BoardGeometry geometry,
                    @NotNull List<TopDefinition> tops) {
        this.context = context;
        this.boardId = boardId;
        this.geometry = geometry;
        this.columns = context.layout().columns().ordered();
        this.table = context.layout().table();
        this.buttons = context.layout().buttons();
        this.tabs = context.layout().tabs();
        this.colors = context.layout().colors();
        this.spacing = context.layout().spacing();
        this.scrollbar = context.layout().scrollbar();
        this.footer = context.layout().footer();
        this.textures = context.layout().textures();
        this.cellSprites = columns.stream().map(column -> spriteSet(column.id())).toList();
        this.summary = geometry.summary(context.layout());
        this.separateSummaryText = summary != null && tops.stream().anyMatch(HologramRenderer::hasSizedSummary);
    }

    @NotNull HologramView spawnView(@NotNull User viewer, @NotNull BoardFrame frame, @NotNull UUID viewerId, @NotNull String topId,
                                    @NotNull Period period) {
        double textDepth = textDepth();
        List<Group> groups = new ArrayList<>();

        List<HologramPart> titleParts = new ArrayList<>();
        addSkinnedPanel(viewer, frame, titleParts, 0D, 0D, -spacing.depthStep(), table.width(),
                geometry.height(), context.layout().paged() ? colors.column() : TRANSPARENT, "board");
        if (context.layout().paged()) {
            for (double y : new double[]{geometry.tableBottom(), geometry.tableTop()}) {
                addPanel(viewer, frame, titleParts, 0D, y, 0D, table.width(), BoardGeometry.PIXEL,
                        colors.header());
            }
        }
        addSkinnedPanel(viewer, frame, titleParts, 0D, geometry.titleBottom(), 0D, table.width(),
                spacing.titleHeight(), colors.title(), "title");
        HologramPart title = text(viewer, frame, 0D,
                BoardGeometry.textBottom(geometry.titleBottom(), spacing.titleHeight(), table.titleScale()),
                textDepth, table.titleScale(), TextDisplay.TextAlignment.CENTER);
        titleParts.add(title);
        HologramPart subtitle = null;
        if (spacing.subtitleHeight() > 0D) {
            double subtitleScale = table.textScale() * (context.layout().paged() ? 0.72 : 1);
            subtitle = text(viewer, frame, 0D, BoardGeometry.textBottom(geometry.titleBottom() - spacing.subtitleHeight(),
                    spacing.subtitleHeight(), subtitleScale), textDepth, subtitleScale,
                    TextDisplay.TextAlignment.CENTER);
            titleParts.add(subtitle);
        }
        HologramPart footerText = null;
        if (summary == null && footer.height() > 0D) {
            addSkinnedPanel(viewer, frame, titleParts, 0D, spacing.padding(), 0D, table.width(),
                    footer.height(), footer.color(), "footer");
            footerText = text(viewer, frame, 0D, BoardGeometry.textBottom(spacing.padding(), footer.height(),
                    table.textScale()), textDepth, table.textScale(), TextDisplay.TextAlignment.CENTER);
            titleParts.add(footerText);
        }
        groups.add(new Group(GroupKind.TITLE, 0, List.copyOf(titleParts)));

        double headerTextBottom = BoardGeometry.textBottom(geometry.headerBottom(), spacing.headerHeight(),
                table.textScale());
        List<HologramPart> headers = new ArrayList<>();
        List<HologramPart> headerParts = new ArrayList<>();
        List<HologramPart> columnParts = new ArrayList<>();
        for (int index = 0; index < columns.size(); index++) {
            Column column = columns.get(index);
            if (!context.layout().paged()) {
                addSkinnedPanel(viewer, frame, headerParts, column.center(), geometry.headerBottom(), 0D,
                        column.width(), spacing.headerHeight(), colors.header(), "header");
                if (cellSprites.get(index).isEmpty()) {
                    addPanel(viewer, frame, columnParts, column.center(), geometry.tableBottom(), 0D,
                            column.width(), geometry.tableTop() - geometry.tableBottom(), colors.column());
                }
            }
            HologramPart header = text(viewer, frame, column.center(), headerTextBottom, textDepth, table.textScale(),
                    TextDisplay.TextAlignment.CENTER);
            headers.add(header);
            headerParts.add(header);
        }
        HologramPart thumb = null;
        if (scrollbar.enabled() && context.settings().scroll().enabled()) {
            double x = geometry.width() / 2D + scrollbar.margin() + scrollbar.width() / 2D;
            double track = geometry.line() * geometry.rows();
            if (!context.layout().paged()) addPanel(viewer, frame, columnParts, x, geometry.rowsBottom(), 0D, scrollbar.width(), track,
                    scrollbar.track());
            thumb = panel(viewer, frame, x, geometry.rowsBottom(), spacing.depthStep(), scrollbar.width(), track,
                    TRANSPARENT);
            columnParts.add(thumb);
        }
        groups.add(new Group(GroupKind.HEADERS, 0, List.copyOf(headerParts)));
        groups.add(new Group(GroupKind.COLUMNS, 0, List.copyOf(columnParts)));

        List<List<Cell>> rows = new ArrayList<>();
        for (int slot = 1; slot <= geometry.rows(); slot++) {
            List<Cell> row = cells(viewer, frame, geometry.rowBottom(slot), slot);
            rows.add(row);
            groups.add(new Group(GroupKind.ROW, slot, parts(row)));
        }

        List<Cell> standing = List.of();
        if (table.personalRow()) {
            List<HologramPart> standingParts = new ArrayList<>();
            if (summary != null) {
                addSkinnedPanel(viewer, frame, standingParts, summary.x(), summary.bottom(), 0D,
                        summary.width(), summary.height(), colors.personalRow(), "personal-row");
                standing = List.of(new Cell(text(viewer, frame, summary.x(), summary.bottom(), textDepth,
                        table.textScale(), TextDisplay.TextAlignment.CENTER), null));
                if (separateSummaryText) {
                    footerText = text(viewer, frame, 0D, summary.bottom(), textDepth, table.textScale(),
                            TextDisplay.TextAlignment.CENTER);
                    standingParts.add(footerText);
                }
            } else if (context.layout().paged() || sprite(textures.get("personal-row")) != null) {
                addSkinnedPanel(viewer, frame, standingParts, 0, geometry.standingBottom() - spacing.gap(), 0,
                        table.width(), geometry.line() + 2 * spacing.gap(), colors.personalRow(), "personal-row");
            } else for (Column column : columns) {
                addPanel(viewer, frame, standingParts, column.center(), geometry.standingBottom() - spacing.gap(), 0D,
                        column.width(), geometry.line() + spacing.gap() * 2D, colors.personalRow());
            }
            if (summary == null) standing = cells(viewer, frame, geometry.standingBottom(), 0);
            standingParts.addAll(parts(standing));
            groups.add(new Group(GroupKind.STANDING, 0, List.copyOf(standingParts)));
        }

        return new HologramView(viewer, frame, viewerId, topId, period, title, subtitle, headers, rows, footerText,
                thumb, standing,
                spawnButtons(viewer, frame), groups, spawnHitboxes(viewer, frame, viewerId), context.hitboxes());
    }

    private int @NotNull [] spawnHitboxes(@NotNull User viewer, @NotNull BoardFrame frame, @NotNull UUID viewerId) {
        var hitboxes = IntStream.builder();
        for (int index = 0; index < geometry.boxCount(); index++) {
            BoardGeometry.Box box = geometry.box(index);
            ButtonAction action = geometry.actionAt(index, context.layout().paged());
            if (action instanceof ButtonAction.Navigation nav && nav.isLabel()) continue;
            hitboxes.add(hitbox(viewer, frame, viewerId, box, action));
        }
        for (BoardGeometry.Box box : geometry.tableBoxes()) {
            hitboxes.add(hitbox(viewer, frame, viewerId, box, ButtonAction.Table.NEXT_PERIOD));
        }
        return hitboxes.build().toArray();
    }

    private int hitbox(@NotNull User viewer, @NotNull BoardFrame frame, @NotNull UUID viewerId,
                       @NotNull BoardGeometry.Box box, @NotNull ButtonAction action) {
        int id = PacketDisplay.spawnHitbox(viewer, frame.point(box.x(), box.bottom(), 0D),
                (float) (box.width() * frame.scale()), (float) (box.height() * frame.scale()));
        context.hitboxes().register(id, new HitboxRegistry.Target(boardId, action, viewerId));
        return id;
    }

    private @NotNull List<Button> spawnButtons(@NotNull User viewer, @NotNull BoardFrame frame) {
        List<Button> result = new ArrayList<>();
        for (int index = 0; index < geometry.boxCount(); index++) {
            result.add(button(viewer, frame, geometry.actionAt(index, context.layout().paged()), geometry.box(index)));
        }
        return result;
    }

    private @NotNull Button button(@NotNull User viewer, @NotNull BoardFrame frame, @NotNull ButtonAction action,
                                   @NotNull BoardGeometry.Box box) {
        Color fill = switch (action) {
            case ButtonAction.Navigation nav -> switch (nav) {
                case PAGE_LEFT, PAGE_RIGHT -> TRANSPARENT;
                default -> colors.button();
            };
            case ButtonAction.Slot slot -> colors.button();
            case ButtonAction.Cycle cycle -> colors.arrow();
            case ButtonAction.PeriodTab tab -> colors.tab();
            case ButtonAction.Table table -> TRANSPARENT;
        };
        double scale = action instanceof ButtonAction.PeriodTab ? tabs.textScale() : buttons.textScale();
        HologramPart panel = panel(viewer, frame, box.x(), box.bottom(), spacing.depthStep(), box.width(), box.height(), fill);
        double labelBottom = BoardGeometry.textBottom(box.bottom(), box.height(), scale);
        HologramPart label = text(viewer, frame, box.x(), labelBottom, textDepth(), scale, TextDisplay.TextAlignment.CENTER);
        return new Button(action, box, panel, label);
    }

    private @NotNull List<Cell> cells(@NotNull User viewer, @NotNull BoardFrame frame, double bottom, int slot) {
        List<Cell> row = new ArrayList<>(columns.size());
        for (int index = 0; index < columns.size(); index++) {
            Column column = columns.get(index);
            TexturePanel background = null;
            List<TexturePanel.Sprite> sprites = cellSprites.get(index);
            if (slot > 0 && !sprites.isEmpty()) {
                BoardGeometry.Box box = geometry.rowCell(column, bottom, spacing.gap());
                background = texture(viewer, frame, box, 0D, sprites);
            }
            double depth = background == null ? textDepth() : BoardGeometry.TEXTURE_TEXT_DEPTH;
            row.add(new Cell(text(viewer, frame, column.center(), bottom, depth, table.textScale(), column.align()),
                    background));
        }
        return List.copyOf(row);
    }

    private @NotNull List<HologramPart> parts(@NotNull List<Cell> cells) {
        List<HologramPart> parts = new ArrayList<>(cells.size() * 2);
        for (Cell cell : cells) {
            if (cell.background != null) parts.add(cell.background.part());
            parts.add(cell.part());
        }
        return List.copyOf(parts);
    }

    private List<TexturePanel.Sprite> spriteSet(String column) {
        TexturePanel.Sprite normal = sprite(textures.cell(column, 0));
        if (normal == null) return List.of();
        List<TexturePanel.Sprite> result = new ArrayList<>();
        result.add(normal);
        for (int rank = 1; rank <= 3; rank++) {
            TexturePanel.Sprite ranked = sprite(textures.cell(column, rank));
            result.add(ranked == null ? normal : ranked);
        }
        return List.copyOf(result);
    }

    private @Nullable TexturePanel.Sprite sprite(int character) {
        if (character == 0) return null;
        var bitmap = context.fontMetrics().bitmap(textures.font(), character);
        return bitmap == null ? null : new TexturePanel.Sprite(textures.font(), character, bitmap);
    }

    private void addSkinnedPanel(User viewer, BoardFrame frame, List<HologramPart> parts, double x, double y, double depth,
                                 double width, double height, Color fallback, String panel) {
        TexturePanel.Sprite sprite = sprite(textures.get(panel));
        if (sprite != null && height > 0D) {
            parts.add(texture(viewer, frame, new BoardGeometry.Box(x, y, width, height), depth, List.of(sprite)).part());
        } else {
            addPanel(viewer, frame, parts, x, y, depth, width, height, fallback);
        }
    }

    private TexturePanel texture(User viewer, BoardFrame frame, BoardGeometry.Box box, double depth,
                                 List<TexturePanel.Sprite> sprites) {
        List<EntityData<?>> state = baseState(false, TextDisplay.TextAlignment.CENTER);
        state.add(PacketDisplay.background(TRANSPARENT));
        PacketDisplay display = new PacketDisplay(viewer, frame.point(box.x(), box.bottom(), depth), state);
        HologramPart part = new HologramPart(display, 1F, 1F, 1F, box.height() * frame.scale(), null);
        return new TexturePanel(part, frame, box, depth, sprites);
    }

    private double textDepth() {
        return spacing.depthStep() * 2D;
    }

    private @NotNull HologramPart text(@NotNull User viewer, @NotNull BoardFrame frame, double x, double y, double depth, double scale,
                                       @NotNull TextDisplay.TextAlignment alignment) {
        List<EntityData<?>> state = baseState(table.shadow(), alignment);
        state.add(PacketDisplay.background(TRANSPARENT));
        PacketDisplay display = new PacketDisplay(viewer, frame.point(x, y, depth), state);
        float size = (float) (scale * frame.scale());
        HologramPart part = new HologramPart(display, size, size, size, BoardGeometry.LINE * size, null);
        part.apply(0);
        return part;
    }

    private void addPanel(@NotNull User viewer, @NotNull BoardFrame frame, @NotNull List<HologramPart> sink, double x, double y, double depth,
                          double width, double height, @NotNull Color color) {
        if (height > 0D && color.getAlpha() != 0) {
            sink.add(panel(viewer, frame, x, y, depth, width, height, color));
        }
    }

    private @NotNull HologramPart panel(@NotNull User viewer, @NotNull BoardFrame frame, double x, double y, double depth, double width,
                                        double height, @NotNull Color color) {
        int spaces = Math.max(1, (int) Math.round((width / BoardGeometry.PIXEL - 1D) / SPACE_PIXELS));
        int lines = Math.max(1, (int) Math.round((height / BoardGeometry.PIXEL - 1D) / BoardGeometry.LINE_PIXELS));
        double scale = frame.scale();
        float scaleX = (float) (width * scale / ((spaces * SPACE_PIXELS + 1D) * BoardGeometry.PIXEL));
        float scaleY = (float) (height * scale / ((lines * BoardGeometry.LINE_PIXELS + 1D) * BoardGeometry.PIXEL));
        Component filler = Component.text(String.join(LINE_BREAK, Collections.nCopies(lines, SPACE.repeat(spaces))));
        List<EntityData<?>> state = baseState(false, TextDisplay.TextAlignment.CENTER);
        state.add(PacketDisplay.text(filler));
        PacketDisplay display = new PacketDisplay(viewer, frame.point(x, y, depth), state);
        HologramPart part = new HologramPart(display, scaleX, scaleY, 1F, height * scale, color);
        part.apply(0);
        return part;
    }

    private @NotNull List<EntityData<?>> baseState(boolean shadowed, @NotNull TextDisplay.TextAlignment alignment) {
        List<EntityData<?>> state = new ArrayList<>();
        state.add(PacketDisplay.lineWidth(LINE_WIDTH));
        state.add(PacketDisplay.flags(shadowed, alignment));
        state.add(PacketDisplay.viewRange((float) (context.settings().viewRadius() / VANILLA_VIEW_DISTANCE)));
        if (table.fullBright()) {
            state.add(PacketDisplay.brightness(MAX_LIGHT, MAX_LIGHT));
        }
        return state;
    }
}
