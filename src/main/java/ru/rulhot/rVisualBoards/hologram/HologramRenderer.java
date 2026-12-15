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
import ru.rulhot.rVisualBoards.util.PlayerHeads;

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
    private static final @NotNull List<FormatKey> SUMMARY_KEYS =
            List.of(FormatKey.PERSONAL_NAME, FormatKey.PERSONAL_PLACE, FormatKey.PERSONAL_PLACE_UNRANKED, FormatKey.FOOTER);

    private static final @NotNull String PLACE = "place";
    private static final @NotNull String PREFIX = "prefix";
    private static final @NotNull String NAME = "name";
    private static final @NotNull String VALUE = "value";
    private static final @NotNull String POSITION = "position";
    private static final @NotNull String LABEL = "label";
    private static final @NotNull String PERIOD = "period";
    private static final @NotNull String HEAD = "rvb-player-head";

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
        renderRows(view, top, snapshot(view, top));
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
                Key key = key(view, top);
                renderRow(view, top, snapshot, rowCache(key, snapshot), group.slot());
                if (group.slot() == view.rows.size()) {
                    renderThumb(view, snapshot);
                    view.markRendered(key, versionOf(snapshot));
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
        renderRows(view, top, snapshot);
        return update;
    }

    boolean canScroll(@NotNull HologramView view, @NotNull TopDefinition top, int delta) {
        return clampOffset(view.scrollOffset + delta, snapshot(view, top)) != view.scrollOffset;
    }

    int wheelTarget(HologramView view, TopDefinition top, int delta) {
        int from = view.wheelMoving ? view.wheelTarget : view.scrollOffset;
        return clampOffset(from + delta, snapshot(view, top));
    }

    void scroll(@NotNull HologramView view, @NotNull TopDefinition top, int delta) {
        view.scrollOffset += delta;
        renderRows(view, top, snapshot(view, top));
    }

    void renderStanding(@NotNull HologramView view, @NotNull TopDefinition top, @NotNull String viewerName) {
        List<Cell> cells = view.standing;
        if (cells.isEmpty()) {
            return;
        }
        Standing standing = context.leaderboards().standing(view.viewerId, top.board(), view.period());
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
                PERIOD, HologramText.template(top.periodName(view.period())).content());
        FormatKey place = standing.ranked() ? FormatKey.PERSONAL_PLACE : FormatKey.PERSONAL_PLACE_UNRANKED;
        Player viewer = viewer(view);
        if (summary != null) {
            renderSummary(view, top, place, placeholders, viewer, cells.getFirst().part());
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
            setCell(view.frame, cells.get(index), columns.get(index), geometry.standingBottom(),
                    cellText(HologramText.parse(format, placeholders, viewer)),
                    hasTexture("personal-row"), 0D);
        }
        view.markStandingRendered(standing, key);
    }

    static boolean hasSizedSummary(TopDefinition top) {
        return SUMMARY_KEYS.stream().anyMatch(key -> HologramText.template(top.format(key)).scale() != 0D);
    }

    private void renderSummary(HologramView view, TopDefinition top, FormatKey place, Map<String, ?> placeholders,
                               @Nullable Player viewer, HologramPart part) {
        var name = HologramText.parse(top.format(FormatKey.PERSONAL_NAME), placeholders, viewer);
        var position = HologramText.parse(top.format(place), placeholders, viewer);
        var personal = new HologramText(name.component().append(Component.text(": ")).append(position.component()),
                name.scaleOr(position.scale()), name.scale() == 0D ? position.exact() : name.exact());
        String rawFooter = whiteMouseIcons(top.format(FormatKey.FOOTER));
        var footer = HologramText.parse(rawFooter, placeholders, viewer);
        HologramPart footerPart = view.footer;
        if (footerPart == null) {
            Component combined = rawFooter.isBlank() ? personal.component()
                    : personal.component().append(Component.newline()).append(footer.component());
            if (part.text(combined)) {
                fitPanelText(view.frame, part, new HologramText(combined, 0D, false), summary, table.textScale(),
                        BoardGeometry.TEXTURE_TEXT_DEPTH);
            }
            return;
        }
        double depth = BoardGeometry.TEXTURE_TEXT_DEPTH;
        var personalBox = new BoardGeometry.Box(0D, geometry.standingBottom(), table.width(), geometry.line());
        var footerBox = new BoardGeometry.Box(0D, spacing.padding(), table.width(), context.layout().footer().height());
        if (part.text(personal)) {
            fitPanelText(view.frame, part, personal, personalBox, table.textScale(), depth);
        }
        if (footerPart.text(footer)) {
            fitPanelText(view.frame, footerPart, footer, footerBox, table.textScale(), depth);
        }
    }

    static String whiteMouseIcons(String footer) {
        return footer
                .replace("<font:rvisualboards:controls>p</font>", "<font:rvisualboards:controls><white>p</white></font>")
                .replace("<font:rvisualboards:controls>s</font>", "<font:rvisualboards:controls><white>s</white></font>");
    }

    void renderButtons(@NotNull HologramView view, @NotNull TopDefinition selected) {
        if (!context.layout().paged()) view.reveal(Math.max(0, tops.indexOf(selected)), geometry.buttonCount());
        if (view.buttons.isEmpty()) return;
        Player viewer = viewer(view);
        List<HologramText> labels = geometry.buttonCount() == 0 ? List.of() : tops.stream()
                .map(top -> label(top, selected, top.id().equals(selected.id()), viewer)).toList();
        double labelScale = sharedScale(labels, geometry.buttonWidth(), context.layout().buttons().textScale());
        List<HologramText> tabs = geometry.tabCount() == 0 ? List.of() : selected.periods().stream()
                .map(period -> tabLabel(selected, period, true, viewer)).toList();
        double tabScale = tabs.isEmpty() ? 0D : sharedScale(tabs,
                geometry.box(geometry.buttonCount() + geometry.arrowCount()).width(), context.layout().tabs().textScale());
        for (Button button : view.buttons) {
            switch (button.action()) {
                case ButtonAction.Cycle cycle -> {
                    HologramText arrow = arrow(selected, cycle == ButtonAction.Cycle.PREVIOUS, viewer);
                    renderLabel(view.frame, button, arrow, context.layout().buttons().textScale());
                }
                case ButtonAction.Navigation nav -> {
                    HologramText text = switch (nav) {
                        case TOP_LABEL -> label(selected, selected, true, viewer);
                        case PERIOD_LABEL -> tabLabel(selected, view.period(), true, viewer);
                        default -> arrow(selected, leftArrow(nav), viewer);
                    };
                    button.label().text(text.component());
                    fitLabel(view.frame, button, buttonScale(text, button.box(), context.layout().buttons().textScale()));
                }
                case ButtonAction.Slot slot -> {
                    int index = view.buttonOffset() + slot.index();
                    renderLabel(view.frame, button, labels.get(index), labelScale);
                    Color active = selected.buttonColor() == null ? colors.buttonSelected() : selected.buttonColor();
                    button.panel().recolor(tops.get(index).id().equals(selected.id()) ? active : colors.button());
                }
                case ButtonAction.PeriodTab tab -> {
                    if (tab.index() >= tabs.size()) {
                        button.label().text(Component.empty());
                        button.panel().recolor(TRANSPARENT);
                        continue;
                    }
                    Period period = selected.periods().get(tab.index());
                    boolean active = period == view.period();
                    var text = active ? tabs.get(tab.index()) : tabLabel(selected, period, false, viewer);
                    renderLabel(view.frame, button, text, tabScale);
                    button.panel().recolor(active ? colors.tabSelected() : colors.tab());
                }
                case ButtonAction.Table table -> {
                }
            }
        }
    }

    private void renderLabel(@NotNull BoardFrame frame, @NotNull Button button, @NotNull HologramText text,
                             double scale) {
        button.label().text(text.component());
        fitLabel(frame, button, text.scale() == 0D ? scale : buttonScale(text, button.box(), scale));
    }

    private static boolean leftArrow(ButtonAction.Navigation nav) {
        return switch (nav) {
            case TOP_LEFT, PERIOD_LEFT, PAGE_LEFT -> true;
            default -> false;
        };
    }

    private static HologramText arrow(TopDefinition top, boolean left, @Nullable Player viewer) {
        return HologramText.parse(top.format(left ? FormatKey.ARROW_LEFT : FormatKey.ARROW_RIGHT), Map.of(), viewer);
    }

    private double sharedScale(@NotNull List<HologramText> labels, double width, double baseScale) {
        int widest = 0;
        for (HologramText label : labels) {
            if (label.scale() == 0D) widest = Math.max(widest, context.fontMetrics().width(label.component()));
        }
        return fittedScale(widest, width, baseScale);
    }

    private @NotNull HologramText label(@NotNull TopDefinition top, @NotNull TopDefinition selected, boolean active,
                                     @Nullable Player viewer) {
        return formattedLabel(selected.format(active ? FormatKey.BUTTON_SELECTED : FormatKey.BUTTON),
                LABEL, top.label(), viewer);
    }

    private @NotNull HologramText tabLabel(@NotNull TopDefinition top, @NotNull Period period, boolean active,
                                        @Nullable Player viewer) {
        return formattedLabel(top.format(active ? FormatKey.TAB_SELECTED : FormatKey.TAB),
                PERIOD, top.periodName(period), viewer);
    }

    private static HologramText formattedLabel(String format, String placeholder, String label, @Nullable Player viewer) {
        var template = HologramText.template(label);
        var text = HologramText.parse(format, Map.of(placeholder, template.content()), viewer);
        return new HologramText(text.component(), text.scaleOr(template.scale()),
                text.scale() == 0D ? template.exact() : text.exact());
    }

    private double buttonScale(HologramText text, BoardGeometry.Box box, double fallback) {
        if (text.exact()) return text.scale();
        double scale = text.scale() == 0D ? fallback : Math.min(text.scale(), box.height() / BoardGeometry.LINE);
        return fittedScale(context.fontMetrics().width(text.component()), box.width(), scale);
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
        Map<String, String> placeholders = Map.of(PERIOD, HologramText.template(top.periodName(view.period())).content());
        Player viewer = viewer(view);
        var title = HologramText.parse(top.title(), placeholders, viewer);
        boolean textured = hasTexture("title");
        var box = new BoardGeometry.Box(0D, geometry.titleBottom(), table.width(), spacing.titleHeight());
        renderPanelText(view.frame, view.title, title, box, table.titleScale(), textured,
                textured ? BoardGeometry.TEXTURE_TEXT_DEPTH : textDepth(),
                BoardGeometry.textBottom(box.bottom(), box.height(), table.titleScale()));
        if (!context.layout().paged()) renderSecondaryText(view, top, placeholders);
    }

    private void renderSecondaryText(HologramView view, TopDefinition top, Map<String, ?> placeholders) {
        Player viewer = viewer(view);
        HologramPart subtitle = view.subtitle;
        if (subtitle != null) {
            double baseScale = table.textScale() * (context.layout().paged() ? 0.72 : 1D);
            double height = spacing.subtitleHeight();
            var box = new BoardGeometry.Box(0D, geometry.titleBottom() - height, table.width(), height);
            renderPanelText(view.frame, subtitle, HologramText.parse(top.format(FormatKey.SUBTITLE), placeholders, viewer),
                    box, baseScale, false, textDepth(), BoardGeometry.textBottom(box.bottom(), height, baseScale));
        }
        HologramPart footer = view.footer;
        if (footer != null && summary == null) {
            String raw = top.format(FormatKey.FOOTER);
            var box = new BoardGeometry.Box(0D, spacing.padding(), table.width(), context.layout().footer().height());
            boolean textured = hasTexture("footer");
            renderPanelText(view.frame, footer, HologramText.parse(whiteMouseIcons(raw), placeholders, viewer),
                    box, table.textScale(), textured, textured ? BoardGeometry.TEXTURE_TEXT_DEPTH : textDepth(),
                    footerBottom(raw));
        }
    }

    private void renderPagedText(HologramView view, TopDefinition top, @Nullable LeaderboardSnapshot snapshot) {
        int players = snapshot == null ? 0 : snapshot.filledPlaces();
        String count = snapshot == null ? "…" : players + (snapshot.complete() ? "" : "+");
        renderSecondaryText(view, top, Map.of(
                PERIOD, HologramText.template(top.periodName(view.period())).content(),
                "players", count,
                "page", 1 + clampOffset(view.scrollOffset, snapshot) / geometry.rows(),
                "pages", Math.max(1, Math.ceilDiv(players, geometry.rows()))));
    }

    private boolean hasTexture(String panel) {
        var textures = context.layout().textures();
        return context.fontMetrics().bitmap(textures.font(), textures.get(panel)) != null;
    }

    private void renderPanelText(BoardFrame frame, HologramPart part, HologramText text, BoardGeometry.Box box,
                                 double defaultScale, boolean fitByDefault, double depth, double defaultBottom) {
        if (!part.text(text)) return;
        if (text.exact() || ((fitByDefault || text.scale() != 0D) && box.height() > 0D)) {
            fitPanelText(frame, part, text, box, defaultScale, depth);
            return;
        }
        boolean resized = part.rescale((float) (defaultScale * frame.scale()));
        boolean pivotChanged = part.zoomCenterY(BoardGeometry.LINE * defaultScale * frame.scale() / 2D);
        if (resized || pivotChanged) part.apply(0);
        part.moveTo(frame.point(box.x(), defaultBottom, depth));
    }

    private void fitPanelText(BoardFrame frame, HologramPart part, HologramText text, BoardGeometry.Box box,
                              double defaultScale, double depth) {
        var placement = placeText(context.fontMetrics().measure(text.component()), text, box, defaultScale);
        boolean resized = part.rescale((float) (placement.scale() * frame.scale()));
        boolean pivotChanged = part.zoomCenterY((box.bottom() + box.height() / 2D - placement.bottom()) * frame.scale());
        if (resized || pivotChanged) part.apply(0);
        part.moveTo(frame.point(box.x() - BoardGeometry.PIXEL * placement.scale(), placement.bottom(), depth));
    }

    private BoardGeometry.TextPlacement placeText(FontMetrics.TextBounds bounds, HologramText text, BoardGeometry.Box box,
                                                   double defaultScale) {
        if (text.exact()) return BoardGeometry.placeText(bounds, box.bottom(), box.height(), text.scale());
        return BoardGeometry.fitText(bounds,
                Math.max(BoardGeometry.PIXEL, box.width() - 2D * spacing.cellPadding()),
                box.bottom(), box.height(), text.scaleOr(defaultScale));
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
        List<HologramPart> headers = view.headers;
        Player viewer = viewer(view);
        for (int index = 0; index < headers.size(); index++) {
            Column column = columns.get(index);
            String format = column.content() == null ? top.format(HEADER_KEYS.get(index)) : column.content().header();
            HologramPart part = headers.get(index);
            HologramText text = HologramText.parse(format, Map.of(), viewer);
            var box = new BoardGeometry.Box(column.center(), geometry.headerBottom(), column.width(), spacing.headerHeight());
            renderPanelText(view.frame, part, text, box, table.textScale(), column.content() != null && !format.isBlank(),
                    textDepth(), BoardGeometry.textBottom(box.bottom(), box.height(), table.textScale()));
        }
    }

    private void renderRows(@NotNull HologramView view, @NotNull TopDefinition top,
                            @Nullable LeaderboardSnapshot snapshot) {
        view.scrollOffset = clampOffset(view.scrollOffset, snapshot);
        Key key = key(view, top);
        RowCache cache = rowCache(key, snapshot);
        for (int slot = 1; slot <= view.rows.size(); slot++) {
            renderRow(view, top, snapshot, cache, slot);
        }
        if (context.layout().paged()) renderPagedText(view, top, snapshot);
        renderThumb(view, snapshot);
        view.markRendered(key, cache.version());
    }

    private @Nullable Player viewer(@NotNull HologramView view) {
        if (!MessageUtil.hasAudienceResolvers()) {
            return null;
        }
        Player player = Bukkit.getPlayer(view.viewerId);
        return player != null && Bukkit.isOwnedByCurrentRegion(player) ? player : null;
    }

    private void renderThumb(@NotNull HologramView view, @Nullable LeaderboardSnapshot snapshot) {
        HologramPart thumb = view.thumb;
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
        double progress = (double) Math.min(view.scrollOffset, maxOffset) / maxOffset;
        thumb.stretchY(share);
        thumb.bounce(free * (1D - progress) * view.frame.scale());
        thumb.recolor(context.layout().scrollbar().thumb());
        thumb.apply(THUMB_TICKS);
    }

    private void renderRow(@NotNull HologramView view, @NotNull TopDefinition top,
                           @Nullable LeaderboardSnapshot snapshot, @NotNull RowCache cache, int slot) {
        List<Cell> row = view.rows.get(slot - 1);
        int place = view.scrollOffset + slot;
        List<CellText> texts = cache.rows().computeIfAbsent(place, index -> buildRow(top, snapshot, index));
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
                Component highlighted = text.text().component().replaceText(b -> b.matchLiteral(nick).replacement(styled));
                text = cellText(new HologramText(highlighted, text.text().scale(), text.text().exact()));
            }
            setCell(view.frame, cell, column, bottom, text, cell.textured(),
                    spacing.gap());
        }
    }

    private @NotNull RowCache rowCache(@NotNull Key key, @Nullable LeaderboardSnapshot snapshot) {
        long version = versionOf(snapshot);
        RowCache cache = rowCaches.get(key);
        if (cache == null || cache.version() != version) {
            cache = new RowCache(version, new HashMap<>());
            rowCaches.put(key, cache);
        }
        return cache;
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
            if (format.contains(PlayerHeads.TAG)) {
                var withHead = new HashMap<>(placeholders);
                withHead.put(HEAD, entry == null ? Component.empty() : entry.head());
                texts.add(cellText(HologramText.parse(format.replace(PlayerHeads.TAG, "{" + HEAD + "}"), withHead, null)));
            } else {
                texts.add(cellText(HologramText.parse(format, placeholders, null)));
            }
        }
        return List.copyOf(texts);
    }

    private @NotNull CellText cellText(@NotNull HologramText text) {
        return new CellText(text, context.fontMetrics().measure(text.component()));
    }

    private void setCell(@NotNull BoardFrame frame, @NotNull Cell cell, @NotNull Column column, double bottom,
                         @NotNull CellText cellText, boolean textured, double gap) {
        HologramPart part = cell.part();
        if (!part.text(cellText.text())) return;
        double baseScale = table.textScale();
        var bounds = cellText.bounds();
        BoardGeometry.Box box = textured ? geometry.rowCell(column, bottom, gap)
                : cellText.text().scale() != 0D ? new BoardGeometry.Box(column.center(), bottom, column.width(), geometry.line()) : null;
        var placement = box == null ? null : placeText(bounds, cellText.text(), box, baseScale);
        double scale = placement == null ? fittedScale(bounds.width(), column.width(), baseScale) : placement.scale();
        boolean resized = part.rescale((float) (scale * frame.scale()));
        double pivot = placement == null ? BoardGeometry.LINE * baseScale / 2D
                : box.bottom() + box.height() / 2D - placement.bottom();
        boolean pivotChanged = part.zoomCenterY(pivot * frame.scale());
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

    boolean usesPages() {
        var buttons = context.layout().buttons();
        return context.layout().paged() || tops.size() == 1 && buttons.enabled() && buttons.arrows();
    }

    private int maxOffset(int filled) {
        return usesPages() ? Math.max(0, filled - 1) / geometry.rows() * geometry.rows()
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

    private record CellText(@NotNull HologramText text, @NotNull FontMetrics.TextBounds bounds) {
    }

    private record RowCache(long version, @NotNull Map<Integer, List<CellText>> rows) {
    }
}
