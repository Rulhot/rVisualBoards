package ru.rulhot.rVisualBoards.hologram;

import ru.rulhot.rVisualBoards.util.PlayerHeads;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.flattener.ComponentFlattener;
import net.kyori.adventure.text.flattener.FlattenerListener;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextDecoration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.resourcepack.ResourcePackFonts.Bitmap;
import ru.rulhot.rVisualBoards.resourcepack.ResourcePackFonts.Font;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

public final class FontMetrics {
    private static final char OBJECT_GLYPH = '\u0001';
    private static final ComponentFlattener FLATTENER = flattener();

    private static final int DEFAULT_ADVANCE = 6;
    private static final Key DEFAULT_FONT = Key.key("minecraft", "default");
    private static final VerticalBounds UNKNOWN_INK = new VerticalBounds(0D, BoardGeometry.LINE_PIXELS);
    private static final Map<Integer, VerticalBounds> DEFAULT_INK = defaultInk();

    private final @NotNull Map<Integer, Integer> overrides;
    private final @NotNull Map<Key, Font> packFonts;

    public FontMetrics(@NotNull Map<Integer, Integer> overrides) {
        this(overrides, Map.of());
    }

    public FontMetrics(@NotNull Map<Integer, Integer> overrides, @NotNull Map<Key, Font> packFonts) {
        this.overrides = Map.copyOf(overrides);
        this.packFonts = Map.copyOf(packFonts);
    }

    public @Nullable Bitmap bitmap(@NotNull Key font, int character) {
        Font data = packFonts.get(font);
        return data == null ? null : data.bitmaps().get(character);
    }

    public int width(@NotNull Component component) {
        return count(component, false).width();
    }

    TextBounds measure(@NotNull Component component) {
        return count(component, true);
    }

    private TextBounds count(Component component, boolean measureHeight) {
        TextCounter counter = new TextCounter(measureHeight);
        FLATTENER.flatten(component, counter);
        return counter.bounds();
    }

    private static ComponentFlattener flattener() {
        var type = PlayerHeads.objectType();
        if (type == null) return ComponentFlattener.basic();
        return ComponentFlattener.basic().toBuilder().mapper(type, component -> String.valueOf(OBJECT_GLYPH)).build();
    }

    record TextBounds(int width, double bottom, double top) {
    }

    private record VerticalBounds(double bottom, double top) {
    }

    private static Map<Integer, VerticalBounds> defaultInk() {
        Map<Integer, VerticalBounds> bounds = new HashMap<>();
        registerInk(bounds, 2, 9, "ЂЅІЈЉЊЋАБВГЕЖЗИКЛМНОПРСТУХЧШЪЫЬЭЮЯбіЄёїћ!#$%&()/0123456789<>?ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]bdfhiklt{|}");
        registerInk(bounds, 1, 9, "ДФЦЩјђj");
        registerInk(bounds, 2, 7, "авгежзиклмнопстхчшъыьэюяєѕљњ:acemnorsuvwxz");
        registerInk(bounds, 1, 7, "друфцщ;gpqy");
        registerInk(bounds, 5, 6, "—-");
        registerInk(bounds, 2, 12, "ЀЃЌЍЎЙ");
        registerInk(bounds, 2, 11, "ЁЇ");
        registerInk(bounds, 2, 10, "йѐѓќѝ");
        registerInk(bounds, 1, 10, "ў");
        registerInk(bounds, 0, 7, "џ");
        registerInk(bounds, 0, 9, "Џ");
        registerInk(bounds, 7, 9, "\"'`~");
        registerInk(bounds, 6, 9, "*^");
        registerInk(bounds, 3, 8, "+");
        registerInk(bounds, 1, 3, ",");
        registerInk(bounds, 2, 3, ".");
        registerInk(bounds, 3, 7, "=");
        registerInk(bounds, 1, 8, "@");
        registerInk(bounds, 1, 2, "_");
        return Map.copyOf(bounds);
    }

    private static void registerInk(Map<Integer, VerticalBounds> bounds, double bottom, double top, String glyphs) {
        VerticalBounds ink = new VerticalBounds(bottom, top);
        glyphs.codePoints().forEach(glyph -> bounds.put(glyph, ink));
    }

    private final class TextCounter implements FlattenerListener {
        private final ArrayDeque<FontStyle> styles = new ArrayDeque<>();
        private final boolean measureHeight;
        private double widest;
        private double line;
        private double lineOffset;
        private double bottom = Double.POSITIVE_INFINITY;
        private double top = Double.NEGATIVE_INFINITY;

        TextCounter(boolean measureHeight) {
            this.measureHeight = measureHeight;
        }

        TextBounds bounds() {
            int width = (int) Math.ceil(Math.max(widest, line));
            return bottom > top ? new TextBounds(width, 0D, 0D)
                    : new TextBounds(width, bottom + lineOffset, top + lineOffset);
        }

        @Override
        public void pushStyle(@NotNull Style style) {
            FontStyle parent = styles.peek();
            boolean bold = switch (style.decoration(TextDecoration.BOLD)) {
                case TRUE -> true;
                case FALSE -> false;
                case NOT_SET -> parent != null && parent.bold();
            };
            Key font = style.font() != null ? style.font() : parent == null ? DEFAULT_FONT : parent.font();
            styles.push(new FontStyle(font, bold));
        }

        @Override
        public void popStyle(@NotNull Style style) {
            styles.pop();
        }

        @Override
        public void component(@NotNull String text) {
            FontStyle current = styles.peek();
            int extra = current != null && current.bold() ? 1 : 0;
            Key fontKey = current == null ? DEFAULT_FONT : current.font();
            Font font = packFonts.get(fontKey);
            Map<Integer, Float> widths = font == null ? null : font.widths();
            text.codePoints().forEach(c -> {
                if (c == '\n') {
                    widest = Math.max(widest, line);
                    line = 0;
                    lineOffset += BoardGeometry.LINE_PIXELS;
                } else if (c == OBJECT_GLYPH) {
                    line += 9;
                    if (measureHeight) {
                        top = Math.max(top, 10 - lineOffset);
                        bottom = Math.min(bottom, 2 - lineOffset);
                    }
                } else {
                    line += advance(c, widths) + extra;
                    if (measureHeight && !Character.isWhitespace(c)) {
                        Bitmap bitmap = font == null ? null : font.bitmaps().get(c);
                        double glyphTop;
                        double glyphBottom;
                        if (bitmap == null) {
                            VerticalBounds ink = DEFAULT_FONT.equals(fontKey)
                                    ? DEFAULT_INK.getOrDefault(c, UNKNOWN_INK) : UNKNOWN_INK;
                            glyphTop = ink.top();
                            glyphBottom = ink.bottom();
                        } else {
                            glyphTop = BoardGeometry.FIRST_LINE_HEIGHT - BoardGeometry.FONT_BASELINE + bitmap.ascent();
                            glyphBottom = glyphTop - bitmap.height();
                        }
                        top = Math.max(top, glyphTop - lineOffset);
                        bottom = Math.min(bottom, glyphBottom - lineOffset);
                    }
                }
            });
        }
    }

    private float advance(int codePoint, Map<Integer, Float> widths) {
        Integer override = overrides.get(codePoint);
        if (override != null) {
            return override;
        }
        Float advance = widths == null ? null : widths.get(codePoint);
        if (advance != null) {
            return advance;
        }
        return switch (codePoint) {
            case '!', '\'', ',', '.', ':', ';', '|', 'i' -> 2;
            case '`', 'l' -> 3;
            case ' ', '"', '(', ')', '*', 'I', '[', ']', 't', '{', '}' -> 4;
            case '<', '>', 'f', 'k' -> 5;
            case '@', '~' -> 7;
            default -> DEFAULT_ADVANCE;
        };
    }

    private record FontStyle(Key font, boolean bold) {
    }
}
