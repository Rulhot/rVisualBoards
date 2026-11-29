package ru.rulhot.rVisualBoards.hologram;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.hologram.HologramView.Button;
import ru.rulhot.rVisualBoards.hologram.HologramView.Cell;
import ru.rulhot.rVisualBoards.hologram.HologramView.Group;
import ru.rulhot.rVisualBoards.model.BoardLayout;
import ru.rulhot.rVisualBoards.model.BoardLayout.Column;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot.Entry;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot.Key;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot.Standing;
import ru.rulhot.rVisualBoards.model.TopDefinition;
import ru.rulhot.rVisualBoards.model.TopDefinition.FormatKey;
import ru.rulhot.rVisualBoards.model.TopDefinition.Period;
import ru.rulhot.rVisualBoards.util.MessageUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class HologramRenderer {

    private static final @NotNull List<FormatKey> HEADER_KEYS =
            List.of(FormatKey.HEADER_PLACE, FormatKey.HEADER_NAME, FormatKey.HEADER_VALUE);
    private static final @NotNull List<FormatKey> ROW_KEYS =
            List.of(FormatKey.ROW_PLACE, FormatKey.ROW_NAME, FormatKey.ROW_VALUE);
    private static final @NotNull List<FormatKey> EMPTY_KEYS =
            List.of(FormatKey.EMPTY_PLACE, FormatKey.EMPTY_NAME, FormatKey.EMPTY_VALUE);

    private static final @NotNull String PLACE = "place";
    private static final @NotNull String PREFIX = "prefix";
    private static final @NotNull String NAME = "name";
    private static final @NotNull String VALUE = "value";
    private static final @NotNull String POSITION = "position";
    private static final @NotNull String LABEL = "label";
    private static final @NotNull String PERIOD = "period";

    private static final @NotNull Color TRANSPARENT = BoardLayout.TRANSPARENT;
    private static final long NO_VERSION = 0L;
    private static final int THUMB_TICKS = 3;
    private static final @NotNull List<String> LINE_BREAKS = List.of("\n", "<newline>", "<br>");

    private final @NotNull HologramContext context;
    private final @NotNull List<TopDefinition> tops;
    private final @NotNull List<Column> columns;
    private final @NotNull BoardLayout.Table table;
    private final @NotNull BoardLayout.Spacing spacing;
    private final @NotNull BoardLayout.Colors colors;
    private final @NotNull BoardGeometry geometry;
    private final @Nullable BoardGeometry.Box summary;
    private final @NotNull Map<Key, RowCache> rowCaches = new HashMap<>();

    HologramRenderer(@NotNull HologramContext context, @NotNull BoardGeometry geometry,
                     @NotNull List<TopDefinition> tops) {
        this.context = context;
        this.geometry = geometry;
        this.summary = geometry.summary(context.layout());
        this.tops = List.copyOf(tops);
        this.columns = context.layout().columns().ordered();
        this.table = context.layout().table();
        this.spacing = context.layout().spacing();
        this.colors = context.layout().colors();
    }

    void renderTable(@NotNull HologramView view, @NotNull TopDefinition top, @NotNull String viewerName) {
        renderTitle(view, top);
        renderHeaders(view, top);
        renderRows(view, top);
        view.resetStanding();
        renderStanding(view, top, viewerName);
    }

    void renderGroup(@NotNull HologramView view, @NotNull Group group, @NotNull TopDefinition top,
                     @NotNull String viewerName) {
        switch (group.kind()) {
            case TITLE -> renderTitle(view, top);
            case HEADERS -> renderHeaders(view, top);
            case ROW -> {
                LeaderboardSnapshot snapshot = snapshot(view, top);
                renderRow(view, top, snapshot, group.slot());
                if (group.slot() == view.rows().size()) {
                    renderThumb(view, snapshot);
                    view.markRendered(key(view, top), versionOf(snapshot));
                }
            }
            case STANDING -> {
                view.resetStanding();
                renderStanding(view, top, viewerName);
            }
            case COLUMNS -> {
            }
        }
    }

    boolean refreshRows(@NotNull HologramView view, @NotNull TopDefinition top) {
        Key key = key(view, top);
        LeaderboardSnapshot snapshot = snapshot(view, top);
        if (view.isRendered(key, versionOf(snapshot))) {
            return false;
        }
        boolean update = view.showsSame(key) && view.hasData();
        renderRows(view, top);
        return update;
    }

    boolean canScroll(@NotNull HologramView view, @NotNull TopDefinition top, int delta) {
        return clampOffset(view.scrollOffset() + delta, snapshot(view, top)) != view.scrollOffset();
    }

    int wheelTarget(HologramView view, TopDefinition top, int delta) {
        int from = view.wheelMoving ? view.wheelTarget : view.scrollOffset();
        return clampOffset(from + delta, snapshot(view, top));
    }

    void scroll(@NotNull HologramView view, @NotNull TopDefinition top, int delta) {
        view.scrollOffset(view.scrollOffset() + delta);
        renderRows(view, top);
    }

    void renderStanding(@NotNull HologramView view, @NotNull TopDefinition top, @NotNull String viewerName) {
        List<Cell> cells = view.standing();
        if (cells.isEmpty()) {
            return;
        }
        Standing standing = context.leaderboards().standing(view.viewerId(), top.board(), view.period());
        if (standing == null) {
            standing = Standing.UNKNOWN;
        }
        Key key = key(view, top);
        if (view.isStandingRendered(standing, key)) {
            return;
        }
        boolean customColumns = columns.getFirst().content() != null;
        Map<String, Object> placeholders = Map.of(
                NAME, MessageUtil.nickname(viewerName, context.settings().nicknames(), standing.punishment(), false),
                VALUE, standing.value(),
                POSITION, customColumns && !standing.ranked() ? "—" : standing.position(),
                PERIOD, top.periodName(view.period()));
        FormatKey place = standing.ranked() ? FormatKey.PERSONAL_PLACE : FormatKey.PERSONAL_PLACE_UNRANKED;
        Player viewer = viewer(view);
        if (summary != null) {
            Component text = MessageUtil.parseText(top.format(FormatKey.PERSONAL_NAME), placeholders, viewer)
                    .append(Component.text(": "))
                    .append(MessageUtil.parseText(top.format(place), placeholders, viewer));
            String footer = whiteMouseIcons(top.format(FormatKey.FOOTER));
            if (!footer.isBlank()) text = text.append(Component.newline())
                    .append(MessageUtil.parseText(footer, placeholders, viewer));
            HologramPart part = cells.getFirst().part();
            if (part.text(text)) {
                fitPanelText(view.frame(), part, text, summary.bottom(), summary.height(), table.textScale());
            }
            view.markStandingRendered(standing, key);
            return;
        }
        List<FormatKey> keys = List.of(
                place,
                FormatKey.PERSONAL_NAME,
                FormatKey.PERSONAL_VALUE);
        for (int index = 0; index < cells.size(); index++) {
            Column column = columns.get(index);
            String format = column.content() == null ? top.format(keys.get(index)) : column.content().personal();
            setCell(view.frame(), cells.get(index), columns.get(index), geometry.standingBottom(),
                    cellText(MessageUtil.parseText(format, placeholders, viewer)),
                    hasTexture("personal-row"), 0D);
        }
        view.markStandingRendered(standing, key);
    }

    static String whiteMouseIcons(String footer) {
        return footer
                .replace("<font:rvisualboards:controls>p</font>", "<font:rvisualboards:controls><white>p</white></font>")
                .replace("<font:rvisualboards:controls>s</font>", "<font:rvisualboards:controls><white>s</white></font>");
    }

    void renderButtons(@NotNull HologramView view, @NotNull TopDefinition selected) {
        if (!context.layout().paged()) view.reveal(Math.max(0, tops.indexOf(selected)), geometry.buttonCount());
        Player viewer = viewer(view);
        double labelScale = labelScale(selected, viewer);
        double tabScale = tabScale(selected, viewer);
        for (Button button : view.buttons()) {
            switch (button.action()) {
                case ButtonAction.Cycle cycle -> button.label().text(MessageUtil.parseText(selected.format(
                        cycle == ButtonAction.Cycle.NEXT ? FormatKey.ARROW_RIGHT : FormatKey.ARROW_LEFT),
                        Map.of(), viewer));
                case ButtonAction.Navigation nav -> {
                    Component text = switch (nav) {
                        case TOP_LABEL -> label(selected, selected, true, viewer);
                        case PERIOD_LABEL -> tabLabel(selected, view.period(), true, viewer);
                        case PAGE_LEFT, TOP_LEFT, PERIOD_LEFT ->
                                MessageUtil.parseText(selected.format(FormatKey.ARROW_LEFT), Map.of(), viewer);
                        default -> MessageUtil.parseText(selected.format(FormatKey.ARROW_RIGHT), Map.of(), viewer);
                    };
                    button.label().text(text);
                    fitLabel(view.frame(), button, fittedScale(context.fontMetrics().width(text),
                            button.box().width(), context.layout().buttons().textScale()));
                }
                case ButtonAction.Slot slot -> renderSlot(view, selected, button, slot, labelScale, viewer);
                case ButtonAction.PeriodTab tab -> renderTab(view, selected, button, tab, tabScale, viewer);
                case ButtonAction.Table table -> {
                }
            }
        }
    }

    private void renderSlot(@NotNull HologramView view, @NotNull TopDefinition selected, @NotNull Button button,
                            @NotNull ButtonAction.Slot slot, double labelScale, @Nullable Player viewer) {
        TopDefinition top = tops.get(view.buttonOffset() + slot.index());
        boolean active = top.id().equals(selected.id());
        button.label().text(label(top, selected, active, viewer));
        fitLabel(view.frame(), button, labelScale);
        Color selectedColor = selected.buttonColor() == null ? colors.buttonSelected() : selected.buttonColor();
        recolor(button, active ? selectedColor : colors.button());
    }

    private void renderTab(@NotNull HologramView view, @NotNull TopDefinition selected, @NotNull Button button,
                           @NotNull ButtonAction.PeriodTab tab, double tabScale, @Nullable Player viewer) {
        List<Period> periods = selected.periods();
        if (tab.index() >= periods.size()) {
            button.label().text(Component.empty());
            recolor(button, TRANSPARENT);
            return;
        }
        Period period = periods.get(tab.index());
        boolean active = period == view.period();
        button.label().text(tabLabel(selected, period, active, viewer));
        fitLabel(view.frame(), button, tabScale);
        recolor(button, active ? colors.tabSelected() : colors.tab());
    }

    private static void recolor(@NotNull Button button, @NotNull Color color) {
        for (HologramPart panel : button.panels()) {
            panel.recolor(color);
        }
    }

    boolean onArrow(HologramView view, TopDefinition top, ButtonAction.Navigation nav, BoardFrame.Point point) {
        var box = view.buttons().get(nav.ordinal()).box();
        boolean left = switch (nav) {
            case TOP_LEFT, PERIOD_LEFT, PAGE_LEFT -> true;
            default -> false;
        };
        Component glyph = MessageUtil.parseText(top.format(left ? FormatKey.ARROW_LEFT : FormatKey.ARROW_RIGHT),
                Map.of(), viewer(view));
        int pixels = context.fontMetrics().width(glyph);
        double scale = fittedScale(pixels, box.width(), context.layout().buttons().textScale());
        double halfWidth = pixels * BoardGeometry.PIXEL * scale / 2;
        double halfHeight = BoardGeometry.LINE * scale / 2;
        return Math.abs(point.x() - box.x()) <= halfWidth
                && Math.abs(point.y() - box.bottom() - box.height() / 2) <= halfHeight;
    }

    private double labelScale(@NotNull TopDefinition selected, @Nullable Player viewer) {
        double baseScale = context.layout().buttons().textScale();
        double scale = baseScale;
        for (TopDefinition top : tops) {
            Component label = label(top, selected, top.id().equals(selected.id()), viewer);
            scale = Math.min(scale, fittedScale(context.fontMetrics().width(label), geometry.buttonWidth(), baseScale));
        }
        return scale;
    }

    private double tabScale(@NotNull TopDefinition selected, @Nullable Player viewer) {
        double baseScale = context.layout().tabs().textScale();
        if (geometry.tabCount() == 0) {
            return baseScale;
        }
        double width = geometry.box(geometry.buttonCount() + geometry.arrowCount()).width();
        double scale = baseScale;
        for (Period period : selected.periods()) {
            Component label = tabLabel(selected, period, true, viewer);
            scale = Math.min(scale, fittedScale(context.fontMetrics().width(label), width, baseScale));
        }
        return scale;
    }

    private @NotNull Component label(@NotNull TopDefinition top, @NotNull TopDefinition selected, boolean active,
                                     @Nullable Player viewer) {
        return MessageUtil.parseText(selected.format(active ? FormatKey.BUTTON_SELECTED : FormatKey.BUTTON),
                Map.of(LABEL, top.label()), viewer);
    }

    private @NotNull Component tabLabel(@NotNull TopDefinition top, @NotNull Period period, boolean active,
                                        @Nullable Player viewer) {
        return MessageUtil.parseText(top.format(active ? FormatKey.TAB_SELECTED : FormatKey.TAB),
                Map.of(PERIOD, top.periodName(period)), viewer);
    }

    private void fitLabel(@NotNull BoardFrame frame, @NotNull Button button, double scale) {
        HologramPart label = button.label();
        if (!label.rescale((float) (scale * frame.scale()))) {
            return;
        }
        label.apply(0);
        BoardGeometry.Box box = button.box();
        label.moveTo(frame.point(box.x(), BoardGeometry.textBottom(box.bottom(), box.height(), scale),
                textDepth()));
    }

    private void renderTitle(@NotNull HologramView view, @NotNull TopDefinition top) {
        Map<String, String> placeholders = Map.of(PERIOD, top.periodName(view.period()));
        Player viewer = viewer(view);
        Component title = MessageUtil.parseText(top.title(), placeholders, viewer);
        if (view.title().text(title) && hasTexture("title")) {
            fitPanelText(view.frame(), view.title(), title, geometry.titleBottom(), spacing.titleHeight(), table.titleScale());
        }
        HologramPart subtitle = view.subtitle();
        if (subtitle != null) {
            subtitle.text(MessageUtil.parseText(top.format(FormatKey.SUBTITLE), placeholders, viewer));
        }
        HologramPart footer = view.footer();
        if (footer != null) {
            String raw = top.format(FormatKey.FOOTER);
            Component text = MessageUtil.parseText(whiteMouseIcons(raw), placeholders, viewer);
            if (!footer.text(text)) return;
            if (hasTexture("footer")) {
                fitPanelText(view.frame(), footer, text, spacing.padding(), context.layout().footer().height(), table.textScale());
            } else {
                footer.moveTo(view.frame().point(0D, footerBottom(raw), textDepth()));
            }
        }
    }

    private boolean hasTexture(String panel) {
        var textures = context.layout().textures();
        return context.fontMetrics().bitmap(textures.font(), textures.get(panel)) != null;
    }

    private void fitPanelText(BoardFrame frame, HologramPart part, Component text, double bottom, double height,
                              double maxScale) {
        fitPanelText(frame, part, text, new BoardGeometry.Box(0D, bottom, table.width(), height),
                maxScale, BoardGeometry.TEXTURE_TEXT_DEPTH);
    }

    private void fitPanelText(BoardFrame frame, HologramPart part, Component text, BoardGeometry.Box box,
                              double maxScale, double depth) {
        var placement = BoardGeometry.fitText(context.fontMetrics().measure(text),
                Math.max(BoardGeometry.PIXEL, box.width() - 2D * spacing.cellPadding()),
                box.bottom(), box.height(), maxScale);
        boolean resized = part.rescale((float) (placement.scale() * frame.scale()));
        boolean pivotChanged = part.zoomCenterY((box.bottom() + box.height() / 2D - placement.bottom()) * frame.scale());
        if (resized || pivotChanged) part.apply(0);
        part.moveTo(frame.point(box.x() - BoardGeometry.PIXEL * placement.scale(), placement.bottom(), depth));
    }

    private double footerBottom(@NotNull String raw) {
        int lines = 1;
        for (String lineBreak : LINE_BREAKS) {
            lines += (raw.length() - raw.replace(lineBreak, "").length()) / lineBreak.length();
        }
        double height = context.layout().footer().height();
        return spacing.padding() + (height - BoardGeometry.LINE * table.textScale() * lines) / 2D;
    }

    private void renderHeaders(@NotNull HologramView view, @NotNull TopDefinition top) {
        List<HologramPart> headers = view.headers();
        Player viewer = viewer(view);
        for (int index = 0; index < headers.size(); index++) {
            Column column = columns.get(index);
            String format = column.content() == null ? top.format(HEADER_KEYS.get(index)) : column.content().header();
            HologramPart part = headers.get(index);
            Component text = MessageUtil.parseText(format, Map.of(), viewer);
            if (part.text(text) && column.content() != null && !format.isBlank()) {
                var box = new BoardGeometry.Box(column.center(), geometry.headerBottom(), column.width(), spacing.headerHeight());
                fitPanelText(view.frame(), part, text, box, table.textScale(), textDepth());
            }
        }
    }

    private void renderRows(@NotNull HologramView view, @NotNull TopDefinition top) {
        LeaderboardSnapshot snapshot = snapshot(view, top);
        view.scrollOffset(clampOffset(view.scrollOffset(), snapshot));
        for (int slot = 1; slot <= view.rows().size(); slot++) {
            renderRow(view, top, snapshot, slot);
        }
        if (context.layout().paged()) {
            int players = snapshot == null ? 0 : snapshot.filledPlaces();
            String count = snapshot == null ? "…" : players + (snapshot.complete() ? "" : "+");
            Player viewer = viewer(view);
            if (view.subtitle() != null) view.subtitle().text(MessageUtil.parseText(top.format(FormatKey.SUBTITLE),
                    Map.of("players", count), viewer));
            if (view.footer() != null) view.footer().text(MessageUtil.parseText(top.format(FormatKey.FOOTER),
                    Map.of("page", 1 + view.scrollOffset() / geometry.rows(),
                            "pages", Math.max(1, Math.ceilDiv(players, geometry.rows()))), viewer));
        }
        renderThumb(view, snapshot);
        view.markRendered(key(view, top), versionOf(snapshot));
    }

    private @Nullable Player viewer(@NotNull HologramView view) {
        if (!MessageUtil.hasAudienceResolvers()) {
            return null;
        }
        Player player = Bukkit.getPlayer(view.viewerId());
        return player != null && Bukkit.isOwnedByCurrentRegion(player) ? player : null;
    }

    private void renderThumb(@NotNull HologramView view, @Nullable LeaderboardSnapshot snapshot) {
        HologramPart thumb = view.thumb();
        if (thumb == null) {
            return;
        }
        int filled = snapshot == null ? 0 : snapshot.filledPlaces();
        int maxOffset = maxOffset(filled);
        if (maxOffset == 0) {
            thumb.recolor(TRANSPARENT);
            return;
        }
        double share = (double) geometry.rows() / filled;
        double free = geometry.line() * geometry.rows() * (1D - share);
        double progress = (double) Math.min(view.scrollOffset(), maxOffset) / maxOffset;
        thumb.stretchY(share);
        thumb.bounce(free * (1D - progress) * view.frame().scale());
        thumb.recolor(context.layout().scrollbar().thumb());
        thumb.apply(THUMB_TICKS);
    }

    private void renderRow(@NotNull HologramView view, @NotNull TopDefinition top,
                           @Nullable LeaderboardSnapshot snapshot, int slot) {
        List<Cell> row = view.rows().get(slot - 1);
        int place = view.scrollOffset() + slot;
        List<CellText> texts = rowTexts(top, view.period(), snapshot, place);
        double bottom = geometry.rowBottom(slot);
        Entry entry = snapshot == null ? null : snapshot.entry(place);
        int rank = place <= 3 ? place : 0;
        for (int index = 0; index < row.size(); index++) {
            Column column = columns.get(index);
            Cell cell = row.get(index);
            cell.rank(rank);
            CellText text = texts.get(index);
            boolean highlight = column.content() == null ? column.id().equals("name") : column.content().highlightOwn();
            if (highlight && entry != null && entry.name().equalsIgnoreCase(view.viewerName())
                    && context.settings().nicknames().format(entry.punishment(), false).equals("{name}")) {
                String nick = entry.name();
                Component styled = MessageUtil.nickname(nick, context.settings().nicknames(), entry.punishment(), true);
                text = cellText(text.text().replaceText(b -> b.matchLiteral(nick).replacement(styled)));
            }
            setCell(view.frame(), cell, column, bottom, text, cell.textured(),
                    spacing.gap());
        }
    }

    private @NotNull List<CellText> rowTexts(@NotNull TopDefinition top, @NotNull Period period,
                                             @Nullable LeaderboardSnapshot snapshot, int place) {
        Key key = new Key(top.id(), period);
        long version = versionOf(snapshot);
        RowCache cache = rowCaches.get(key);
        if (cache == null || cache.version() != version) {
            cache = new RowCache(version, new HashMap<>());
            rowCaches.put(key, cache);
        }
        return cache.rows().computeIfAbsent(place, ignored -> buildRow(top, snapshot, place));
    }

    private @NotNull List<CellText> buildRow(@NotNull TopDefinition top, @Nullable LeaderboardSnapshot snapshot,
                                             int place) {
        Entry entry = snapshot == null ? null : snapshot.entry(place);
        Map<String, Object> standard = Map.of(
                PLACE, place,
                PREFIX, entry == null ? Component.empty() : MessageUtil.parseExternal(entry.prefix()),
                NAME, entry == null ? Component.empty()
                        : MessageUtil.nickname(entry.name(), context.settings().nicknames(), entry.punishment(), false),
                VALUE, entry == null ? "" : entry.value());
        Map<String, Object> placeholders = standard;
        if (!top.rowFields().isEmpty()) {
            Map<String, Object> merged = new HashMap<>(standard);
            top.rowFields().forEach((id, template) -> merged.put(id,
                    entry == null ? "" : entry.fields().getOrDefault(template, "")));
            placeholders = merged;
        }
        List<FormatKey> keys = entry == null ? EMPTY_KEYS : ROW_KEYS;
        List<CellText> texts = new ArrayList<>(columns.size());
        for (int index = 0; index < columns.size(); index++) {
            var content = columns.get(index).content();
            String format = content == null ? top.format(keys.get(index))
                    : entry == null ? content.empty() : content.text();
            texts.add(cellText(MessageUtil.parseText(format, placeholders)));
        }
        return List.copyOf(texts);
    }

    private @NotNull CellText cellText(@NotNull Component text) {
        return new CellText(text, context.fontMetrics().measure(text));
    }

    private void setCell(@NotNull BoardFrame frame, @NotNull Cell cell, @NotNull Column column, double bottom,
                         @NotNull CellText cellText, boolean textured, double gap) {
        if (!cell.show(cellText.text())) {
            return;
        }
        HologramPart part = cell.part();
        part.text(cellText.text());
        double baseScale = table.textScale();
        var bounds = cellText.bounds();
        BoardGeometry.Box box = textured ? geometry.rowCell(column, bottom, gap) : null;
        var placement = box == null ? null
                : BoardGeometry.fitText(bounds, Math.max(BoardGeometry.PIXEL, box.width() - 2D * spacing.cellPadding()),
                box.bottom(), box.height(), baseScale);
        double scale = placement == null ? fittedScale(bounds.width(), column.width(), baseScale) : placement.scale();
        boolean resized = part.rescale((float) (scale * frame.scale()));
        boolean pivotChanged = placement != null
                && part.zoomCenterY((box.bottom() + box.height() / 2D - placement.bottom()) * frame.scale());
        if (resized || pivotChanged) {
            part.apply(0);
        }
        double half = bounds.width() * BoardGeometry.PIXEL * scale / 2D;
        double x = switch (column.align()) {
            case LEFT -> column.from() + spacing.cellPadding() + half;
            case RIGHT -> column.to() - spacing.cellPadding() - half;
            default -> column.center();
        };
        if (textured) x -= BoardGeometry.PIXEL * scale;
        double y = placement == null
                ? bottom + (BoardGeometry.LINE * baseScale - BoardGeometry.LINE * scale) / 2D : placement.bottom();
        if (cell.moveTo(x, y)) {
            part.moveTo(frame.point(x, y, textured ? BoardGeometry.TEXTURE_TEXT_DEPTH : textDepth()));
        }
    }

    private double fittedScale(int pixels, double width, double baseScale) {
        double available = Math.max(BoardGeometry.PIXEL, width - spacing.cellPadding() * 2D);
        double natural = pixels * BoardGeometry.PIXEL * baseScale;
        return natural > available ? baseScale * available / natural : baseScale;
    }

    private double textDepth() {
        return spacing.depthStep() * 2D;
    }

    private int clampOffset(int offset, @Nullable LeaderboardSnapshot snapshot) {
        int filled = snapshot == null ? 0 : snapshot.filledPlaces();
        return Math.clamp(offset, 0, maxOffset(filled));
    }

    private int maxOffset(int filled) {
        boolean paged = context.layout().paged() || tops.size() == 1
                && context.layout().buttons().enabled() && context.layout().buttons().arrows();
        return paged ? Math.max(0, filled - 1) / geometry.rows() * geometry.rows()
                : Math.max(0, filled - geometry.rows());
    }

    private @Nullable LeaderboardSnapshot snapshot(@NotNull HologramView view, @NotNull TopDefinition top) {
        return context.leaderboards().snapshot(top.board(), view.period());
    }

    private static @NotNull Key key(@NotNull HologramView view, @NotNull TopDefinition top) {
        return new Key(top.id(), view.period());
    }

    private static long versionOf(@Nullable LeaderboardSnapshot snapshot) {
        return snapshot == null ? NO_VERSION : snapshot.version();
    }

    private record CellText(@NotNull Component text, @NotNull FontMetrics.TextBounds bounds) {
    }

    private record RowCache(long version, @NotNull Map<Integer, List<CellText>> rows) {
    }
}
