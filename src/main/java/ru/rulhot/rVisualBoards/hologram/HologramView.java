package ru.rulhot.rVisualBoards.hologram;

import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot.Key;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot.Standing;
import ru.rulhot.rVisualBoards.model.TopDefinition.Period;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.concurrent.atomic.AtomicInteger;

final class HologramView {

    private static final long MILLIS_PER_TICK = 50L;
    private static final long BUSY_MARGIN_TICKS = 2L;

    private final @NotNull User viewer;
    private final @NotNull HitboxRegistry registry;
    private final @NotNull List<PacketHitbox> hitboxes;
    private final @NotNull UUID viewerId;
    private final @NotNull HologramPart title;
    private final @Nullable HologramPart subtitle;
    private final @NotNull List<HologramPart> headers;
    private final @NotNull List<List<Cell>> rows;
    private final @Nullable HologramPart footer;
    private final @Nullable HologramPart thumb;
    private final @NotNull List<Cell> standing;
    private final @NotNull List<Button> buttons;
    private final @NotNull List<Group> groups;
    private final int @NotNull [] entityIds;
    private final @NotNull BoardFrame frame;
    private final @NotNull AtomicInteger generation = new AtomicInteger();

    private volatile @NotNull String topId;
    private volatile @NotNull Period period;
    private volatile long busyUntilMillis;
    private volatile boolean detached;
    private @Nullable Key renderedKey;
    private long renderedVersion = -1L;
    private int renderedOffset;
    private volatile int scrollOffset;
    private volatile int buttonOffset;
    private @Nullable Standing renderedStanding;
    private @Nullable Key renderedStandingKey;

    private int hoveredButton = BoardGeometry.NO_BUTTON;
    int hoveredColumn = -1;
    int wheelTarget;
    volatile boolean wheelMoving;
    private int hoveredRow = BoardGeometry.NO_ROW;
    private int hintedRow = BoardGeometry.NO_ROW;

    HologramView(@NotNull User viewer, @NotNull BoardFrame frame, @NotNull UUID viewerId, @NotNull String topId,
                 @NotNull Period period, @NotNull HologramPart title, @Nullable HologramPart subtitle,
                 @NotNull List<HologramPart> headers, @NotNull List<List<Cell>> rows,
                 @Nullable HologramPart footer, @Nullable HologramPart thumb, @NotNull List<Cell> standing,
                 @NotNull List<Button> buttons, @NotNull List<Group> groups, @NotNull List<PacketHitbox> hitboxes,
                 @NotNull HitboxRegistry registry) {
        this.viewer = viewer;
        this.frame = frame;
        this.registry = registry;
        this.hitboxes = List.copyOf(hitboxes);
        this.viewerId = viewerId;
        this.topId = topId;
        this.period = period;
        this.title = title;
        this.subtitle = subtitle;
        this.headers = List.copyOf(headers);
        this.rows = List.copyOf(rows);
        this.footer = footer;
        this.thumb = thumb;
        this.standing = List.copyOf(standing);
        this.buttons = List.copyOf(buttons);
        this.groups = List.copyOf(groups);

        this.entityIds = IntStream.concat(
                        Stream.concat(
                                        groups.stream().flatMap(group -> group.parts().stream()),
                                        buttons.stream().flatMap(button -> button.parts().stream()))
                                .mapToInt(HologramPart::entityId),
                        this.hitboxes.stream().mapToInt(PacketHitbox::entityId))
                .toArray();
    }

    @NotNull UUID viewerId() {
        return viewerId;
    }

    @NotNull String topId() {
        return topId;
    }

    @NotNull Period period() {
        return period;
    }

    void select(@NotNull String topId, @NotNull Period period) {
        this.topId = topId;
        this.period = period;
    }

    @NotNull HologramPart title() {
        return title;
    }

    @Nullable HologramPart subtitle() {
        return subtitle;
    }

    @NotNull List<HologramPart> headers() {
        return headers;
    }

    @NotNull List<List<Cell>> rows() {
        return rows;
    }

    @Nullable HologramPart footer() {
        return footer;
    }

    @Nullable HologramPart thumb() {
        return thumb;
    }

    @NotNull List<Cell> standing() {
        return standing;
    }

    @NotNull List<Button> buttons() {
        return buttons;
    }

    @NotNull List<Group> groups() {
        return groups;
    }

    @NotNull BoardFrame frame() {
        return frame;
    }

    String viewerName() { return viewer.getName(); }


    void destroy() {
        detach();
        for (PacketHitbox hitbox : hitboxes) {
            registry.remove(hitbox.entityId());
        }
        viewer.sendPacket(new WrapperPlayServerDestroyEntities(entityIds));
    }

    int nextGeneration() {
        return generation.incrementAndGet();
    }

    int generation() {
        return generation.get();
    }

    boolean isDetached() {
        return detached;
    }

    boolean hasData() {
        return renderedVersion > 0L;
    }

    boolean showsSame(@NotNull Key key) {
        return key.equals(renderedKey) && scrollOffset == renderedOffset;
    }

    int hintedRow() {
        return hintedRow;
    }

    void hintedRow(int slot) {
        hintedRow = slot;
    }

    boolean isCurrent(int expected) {
        return !detached && generation.get() == expected;
    }

    void detach() {
        detached = true;
        generation.incrementAndGet();
    }

    void markBusy(long ticks) {
        busyUntilMillis = System.currentTimeMillis() + (ticks + BUSY_MARGIN_TICKS) * MILLIS_PER_TICK;
    }

    boolean isAnimating() {
        return System.currentTimeMillis() < busyUntilMillis;
    }

    boolean isRendered(@NotNull Key key, long version) {
        return key.equals(renderedKey) && version == renderedVersion && scrollOffset == renderedOffset;
    }

    void markRendered(@NotNull Key key, long version) {
        renderedKey = key;
        renderedVersion = version;
        renderedOffset = scrollOffset;
    }

    int scrollOffset() {
        return scrollOffset;
    }

    void scrollOffset(int offset) {
        scrollOffset = offset;
    }

    boolean isStandingRendered(@NotNull Standing standing, @NotNull Key key) {
        return standing.equals(renderedStanding) && key.equals(renderedStandingKey);
    }

    void markStandingRendered(@NotNull Standing standing, @NotNull Key key) {
        renderedStanding = standing;
        renderedStandingKey = key;
    }

    void resetStanding() {
        renderedStanding = null;
        renderedStandingKey = null;
    }

    int buttonOffset() {
        return buttonOffset;
    }

    void reveal(int topIndex, int visible) {
        buttonOffset = BoardGeometry.windowStart(buttonOffset, topIndex, visible);
    }

    int hoveredButton() {
        return hoveredButton;
    }

    void hoveredButton(int index) {
        hoveredButton = index;
    }

    int hoveredRow() {
        return hoveredRow;
    }

    void hoveredRow(int slot) {
        hoveredRow = slot;
    }

    enum GroupKind {
        TITLE,
        HEADERS,
        COLUMNS,
        ROW,
        STANDING
    }

    record Group(@NotNull GroupKind kind, int slot, @NotNull List<HologramPart> parts) {
    }

    record Button(@NotNull ButtonAction action, @NotNull BoardGeometry.Box box, @NotNull List<HologramPart> panels,
                  @NotNull HologramPart label) {

        Button {
            panels = List.copyOf(panels);
        }

        @NotNull List<HologramPart> parts() {
            return Stream.concat(panels.stream(), Stream.of(label)).toList();
        }
    }

    static final class Cell {

        private final @NotNull HologramPart part;
        private final @Nullable TexturePanel background;
        private final @NotNull List<HologramPart> parts;
        private @Nullable Component shown;
        private double x = Double.NaN;
        private double y = Double.NaN;

        Cell(@NotNull HologramPart part, @Nullable TexturePanel background) {
            this.part = part;
            this.background = background;
            this.parts = background == null ? List.of(part) : List.of(background.part(), part);
        }

        @NotNull HologramPart part() {
            return part;
        }

        @NotNull List<HologramPart> parts() {
            return parts;
        }

        void rank(int rank) {
            if (background != null) background.show(rank);
        }

        boolean textured() {
            return background != null;
        }

        boolean show(@NotNull Component text) {
            if (text.equals(shown)) {
                return false;
            }
            shown = text;
            return true;
        }

        boolean moveTo(double x, double y) {
            if (x == this.x && y == this.y) {
                return false;
            }
            this.x = x;
            this.y = y;
            return true;
        }
    }
}
