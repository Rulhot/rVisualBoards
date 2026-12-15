package ru.rulhot.rVisualBoards.hologram;

import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class HologramPart {

    private static final byte FADED_OPACITY = 5;
    private static final byte FULL_OPACITY = -1;

    private final @NotNull PacketDisplay display;

    private float scaleX;
    private float scaleY;
    private float scaleZ;
    private @Nullable Color background;
    private @Nullable Component displayedText;
    private double requestedTextScale;
    private boolean exactTextScale;
    private double offsetX;
    private double offsetY;
    private double zoom = 1D;
    private double zoomCenterY;
    private boolean faded;
    private double bounce;
    private double stretchY = 1D;

    HologramPart(@NotNull PacketDisplay display, float scaleX, float scaleY, float scaleZ, double height,
                 @Nullable Color background) {
        this.display = display;
        this.scaleX = scaleX;
        this.scaleY = scaleY;
        this.scaleZ = scaleZ;
        this.zoomCenterY = height / 2D;
        this.background = background;
    }

    int entityId() {
        return display.entityId();
    }

    boolean text(@NotNull Component text) {
        if (text.equals(displayedText)) return false;
        display.send(List.of(PacketDisplay.text(text)));
        displayedText = text;
        return true;
    }

    boolean text(@NotNull HologramText text) {
        boolean changed = text(text.component());
        if (text.scale() == requestedTextScale && text.exact() == exactTextScale) return changed;
        requestedTextScale = text.scale();
        exactTextScale = text.exact();
        return true;
    }

    void moveTo(@NotNull Location location) {
        display.teleport(location);
    }

    void recolor(@NotNull Color color) {
        if (!faded && color.equals(background)) return;
        background = color;
        display.send(List.of(PacketDisplay.background(color)));
    }

    boolean rescale(float scale) {
        return resize(scale, scale, scale);
    }

    boolean resize(float x, float y, float z) {
        if (x == scaleX && y == scaleY && z == scaleZ) {
            return false;
        }
        scaleX = x;
        scaleY = y;
        scaleZ = z;
        return true;
    }

    void resetPose() {
        offsetX = 0D;
        offsetY = 0D;
        zoom = 1D;
        faded = false;
    }

    void shift(double offsetX) {
        this.offsetX = offsetX;
    }

    void shiftY(double offsetY) {
        this.offsetY = offsetY;
    }

    void zoom(double zoom) {
        this.zoom = zoom;
    }

    boolean zoomCenterY(double center) {
        if (center == zoomCenterY) return false;
        zoomCenterY = center;
        return true;
    }

    void fade() {
        faded = true;
    }

    void bounce(double bounce) {
        this.bounce = bounce;
    }

    void stretchY(double stretchY) {
        this.stretchY = stretchY;
    }

    void apply(int durationTicks) {
        float factor = (float) zoom;
        float lift = (float) (-(zoom - 1D) * zoomCenterY * stretchY + bounce + offsetY);
        Color current = background;
        display.send(List.of(
                PacketDisplay.interpolationDelay(0),
                PacketDisplay.interpolationDuration(durationTicks),
                PacketDisplay.translation((float) offsetX, lift, 0F),
                PacketDisplay.scale(scaleX * factor, (float) (scaleY * factor * stretchY), scaleZ),
                current == null
                        ? PacketDisplay.opacity(faded ? FADED_OPACITY : FULL_OPACITY)
                        : PacketDisplay.background(faded
                        ? Color.fromARGB(0, current.getRed(), current.getGreen(), current.getBlue())
                        : current)));
    }
}
