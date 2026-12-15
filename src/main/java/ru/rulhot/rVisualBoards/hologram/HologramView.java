package ru.rulhot.rVisualBoards.hologram;

import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot.Key;
import ru.rulhot.rVisualBoards.model.LeaderboardSnapshot.Standing;
import ru.rulhot.rVisualBoards.model.TopDefinition.Period;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.concurrent.atomic.AtomicInteger;

@Accessors(fluent = true)
final class HologramView {

    private static final long MILLIS_PER_TICK = 50L;
    private static final long BUSY_MARGIN_TICKS = 2L;

    private final @NotNull User viewer;
    private final @NotNull HitboxRegistry registry;
    private final int hitboxStart;
    final @NotNull UUID viewerId;
    final @NotNull HologramPart title;
    final @Nullable HologramPart subtitle;
    final @NotNull List<HologramPart> headers;
    final @NotNull List<List<Cell>> rows;
    final @Nullable HologramPart footer;
    final @Nullable HologramPart thumb;
    final @NotNull List<Cell> standing;
    final @NotNull List<Button> buttons;
    final @NotNull List<Group> groups;
    private final int @NotNull [] entityIds;
    final @NotNull BoardFrame frame;
    private final @NotNull AtomicInteger generation = new AtomicInteger();

    @Getter(AccessLevel.PACKAGE)
    private volatile @NotNull String topId;
    @Getter(AccessLevel.PACKAGE)
    private volatile @NotNull Period period;
    private volatile long busyUntilMillis;
    private volatile long lastInteraction = System.currentTimeMillis();
    private volatile boolean detached;
    private @Nullable Key renderedKey;
    private long renderedVersion = -1L;
    private int renderedOffset;
    volatile int scrollOffset;
    @Getter(AccessLevel.PACKAGE)
    private volatile int buttonOffset;
    private @Nullable Standing renderedStanding;
    private @Nullable Key renderedStandingKey;

    int hoveredButton = BoardGeometry.NO_BUTTON;
    int hoveredColumn = -1;
    int wheelTarget;
    volatile boolean wheelMoving;
    int hoveredRow = BoardGeometry.NO_ROW;
    long lastSeen;
    int hintedRow = BoardGeometry.NO_ROW;

    HologramView(@NotNull User viewer, @NotNull BoardFrame frame, @NotNull UUID viewerId, @NotNull String topId,
                 @NotNull Period period, @NotNull HologramPart title, @Nullable HologramPart subtitle,
                 @NotNull List<HologramPart> headers, @NotNull List<List<Cell>> rows,
                 @Nullable HologramPart footer, @Nullable HologramPart thumb, @NotNull List<Cell> standing,
                 @NotNull List<Button> buttons, @NotNull List<Group> groups, int @NotNull [] hitboxes,
                 @NotNull HitboxRegistry registry) {
        this.viewer = viewer;
        this.frame = frame;
        this.registry = registry;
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

        var ids = IntStream.builder();
        for (Group group : groups) {
            for (HologramPart part : group.parts()) ids.add(part.entityId());
        }
        for (Button button : buttons) ids.add(button.panel().entityId()).add(button.label().entityId());
        for (int id : hitboxes) ids.add(id);
        entityIds = ids.build().toArray();
        hitboxStart = entityIds.length - hitboxes.length;
    }

    void select(@NotNull String topId, @NotNull Period period) {
        this.topId = topId;
        this.period = period;
    }

    @NotNull String viewerName() {
        return viewer.getName();
    }

    void destroy() {
        detached = true;
        generation.incrementAndGet();
        for (int i = hitboxStart; i < entityIds.length; i++) registry.remove(entityIds[i]);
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

    boolean isCurrent(int expected) {
        return !detached && generation.get() == expected;
    }

    void markBusy(long ticks) {
        busyUntilMillis = System.currentTimeMillis() + (ticks + BUSY_MARGIN_TICKS) * MILLIS_PER_TICK;
    }

    boolean isAnimating() {
        return System.currentTimeMillis() < busyUntilMillis;
    }

    void touched() {
        lastInteraction = System.currentTimeMillis();
    }

    boolean canAutoSwitch(long intervalMillis) {
        return !wheelMoving && !isAnimating() && System.currentTimeMillis() - lastInteraction >= intervalMillis;
    }

    boolean isRendered(@NotNull Key key, long version) {
        return version == renderedVersion && showsSame(key);
    }

    void markRendered(@NotNull Key key, long version) {
        renderedKey = key;
        renderedVersion = version;
        renderedOffset = scrollOffset;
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

    void reveal(int topIndex, int visible) {
        buttonOffset = BoardGeometry.windowStart(buttonOffset, topIndex, visible);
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

    record Button(@NotNull ButtonAction action, @NotNull BoardGeometry.Box box, @NotNull HologramPart panel,
                  @NotNull HologramPart label) {

        @NotNull List<HologramPart> parts() {
            return List.of(panel, label);
        }
    }

    static final class Cell {

        private final @NotNull HologramPart part;
        final @Nullable TexturePanel background;
        private double x = Double.NaN;
        private double y = Double.NaN;

        Cell(@NotNull HologramPart part, @Nullable TexturePanel background) {
            this.part = part;
            this.background = background;
        }

        @NotNull HologramPart part() {
            return part;
        }

        void rank(int rank) {
            if (background != null) background.show(rank);
        }

        boolean textured() {
            return background != null;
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
