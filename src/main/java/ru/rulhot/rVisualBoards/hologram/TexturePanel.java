package ru.rulhot.rVisualBoards.hologram;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import ru.rulhot.rVisualBoards.resourcepack.ResourcePackFonts.Bitmap;

import java.util.List;

final class TexturePanel {

    private final HologramPart part;
    private final BoardFrame frame;
    private final BoardGeometry.Box box;
    private final double depth;
    private final List<Sprite> sprites;
    private Sprite shown;

    TexturePanel(HologramPart part, BoardFrame frame, BoardGeometry.Box box, double depth, List<Sprite> sprites) {
        this.part = part;
        this.frame = frame;
        this.box = box;
        this.depth = depth;
        this.sprites = List.copyOf(sprites);
        show(0);
    }

    HologramPart part() {
        return part;
    }

    void show(int rank) {
        Sprite sprite = rank < sprites.size() ? sprites.get(rank) : sprites.getFirst();
        if (sprite.equals(shown)) return;
        Placement next = place(box, sprite.bitmap());
        if (shown == null || !sprite.bitmap().equals(shown.bitmap())) {
            part.moveTo(frame.point(next.x(), next.y(), depth));
            part.resize((float) (next.scaleX() * frame.scale()), (float) (next.scaleY() * frame.scale()), 1F);
            part.zoomCenterY((box.bottom() + box.height() / 2D - next.y()) * frame.scale());
            part.apply(0);
        }
        part.text(sprite.text());
        shown = sprite;
    }

    static Placement place(BoardGeometry.Box box, Bitmap bitmap) {
        double scaleX = box.width() / (BoardGeometry.PIXEL * bitmap.width());
        double scaleY = box.height() / (BoardGeometry.PIXEL * bitmap.height());
        double center = 1D + (bitmap.width() - bitmap.advance()) / 2D;
        double bottom = BoardGeometry.FIRST_LINE_HEIGHT - BoardGeometry.FONT_BASELINE
                + bitmap.ascent() - bitmap.height();
        return new Placement(box.x() - center * BoardGeometry.PIXEL * scaleX,
                box.bottom() - bottom * BoardGeometry.PIXEL * scaleY, scaleX, scaleY);
    }

    record Placement(double x, double y, double scaleX, double scaleY) {
    }

    record Sprite(Component text, Bitmap bitmap) {

        Sprite(Key font, int character, Bitmap bitmap) {
            this(Component.text(Character.toString(character), NamedTextColor.WHITE).font(font), bitmap);
        }
    }
}
