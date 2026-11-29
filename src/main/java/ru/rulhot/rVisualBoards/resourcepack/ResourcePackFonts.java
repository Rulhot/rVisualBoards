package ru.rulhot.rVisualBoards.resourcepack;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import net.kyori.adventure.key.Key;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ResourcePackFonts {

    private static final JsonMapper JSON = new JsonMapper();
    private static final Pattern FONT_PATH = Pattern.compile("assets/([a-z0-9_.-]+)/font/([a-z0-9_./-]+)\\.json");
    private static final int MAX_FONTS = 512;
    private static final int MAX_DEFINITION_BYTES = 256 * 1024;
    private static final int MAX_IMAGE_PIXELS = 16 * 1024 * 1024;
    private static final int MAX_IMAGE_BYTES = 16 * 1024 * 1024;
    private static final int GLYPH_ATLAS_EDGE = 256;

    private final ZipFile pack;
    private final Map<Key, JsonNode> definitions = new HashMap<>();
    private final Map<Key, Font> fonts = new HashMap<>();

    private ResourcePackFonts(ZipFile pack) {
        this.pack = pack;
    }

    public static Map<Key, Font> read(Path path) throws IOException {
        try (var zip = new ZipFile(path.toFile())) {
            return new ResourcePackFonts(zip).readFonts();
        }
    }

    private byte[] readEntry(ZipEntry entry, int limit) throws IOException {
        try (var stream = pack.getInputStream(entry)) {
            byte[] bytes = stream.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("Слишком большой файл " + entry.getName());
            return bytes;
        }
    }

    private Map<Key, Font> readFonts() throws IOException {
        var entries = pack.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            var match = FONT_PATH.matcher(entry.getName());
            if (!match.matches()) continue;
            if (definitions.size() == MAX_FONTS) throw new IOException("Слишком много файлов шрифтов в ZIP");
            Key key = Key.key(match.group(1), match.group(2));
            definitions.put(key, JSON.readTree(readEntry(entry, MAX_DEFINITION_BYTES)).path("providers"));
        }
        Set<Key> visiting = new HashSet<>();
        for (Key key : definitions.keySet()) {
            readFont(key, visiting);
        }
        return Map.copyOf(fonts);
    }

    private Font readFont(Key key, Set<Key> visiting) throws IOException {
        Font cached = fonts.get(key);
        if (cached != null) return cached;
        JsonNode providers = definitions.get(key);
        if (providers == null || !providers.isArray() || !visiting.add(key)) return Font.EMPTY;

        Map<Integer, Float> widths = new HashMap<>();
        Map<Integer, Bitmap> bitmaps = new HashMap<>();
        for (JsonNode provider : providers) {
            JsonNode filter = provider.path("filter");
            if (filter.path("uniform").asBoolean() || filter.path("jp").asBoolean()) continue;
            switch (provider.path("type").asText()) {
                case "space", "minecraft:space" -> readSpaces(provider.path("advances"), widths);
                case "bitmap", "minecraft:bitmap" -> readBitmap(provider, widths, bitmaps);
                case "reference", "minecraft:reference" -> {
                    String id = provider.path("id").asText();
                    if (!id.isEmpty()) {
                        Font reference = readFont(Key.key(id), visiting);
                        reference.widths().forEach((character, width) -> {
                            if (widths.putIfAbsent(character, width) == null) {
                                Bitmap bitmap = reference.bitmaps().get(character);
                                if (bitmap != null) bitmaps.put(character, bitmap);
                            }
                        });
                    }
                }
                default -> { }
            }
        }
        visiting.remove(key);
        Font result = new Font(Map.copyOf(widths), Map.copyOf(bitmaps));
        fonts.put(key, result);
        return result;
    }

    private static void readSpaces(JsonNode advances, Map<Integer, Float> widths) {
        for (var entry : advances.properties()) {
            String character = entry.getKey();
            JsonNode width = entry.getValue();
            if (width.isNumber() && character.codePointCount(0, character.length()) == 1
                    && Float.isFinite(width.floatValue())) {
                widths.putIfAbsent(character.codePointAt(0), width.floatValue());
            }
        }
    }

    private void readBitmap(JsonNode provider, Map<Integer, Float> widths, Map<Integer, Bitmap> bitmaps)
            throws IOException {
        String file = provider.path("file").asText();
        int height = provider.path("height").asInt(8);
        int ascent = provider.path("ascent").asInt(height);
        List<int[]> rows = new ArrayList<>();
        for (JsonNode row : provider.path("chars")) {
            rows.add(row.asText().codePoints().toArray());
        }
        if (file.isEmpty() || height <= 0 || rows.isEmpty() || rows.getFirst().length == 0) return;
        int columns = rows.getFirst().length;
        if (rows.stream().anyMatch(row -> row.length != columns)) return;

        Key texture = Key.key(file);
        String name = "assets/" + texture.namespace() + "/textures/" + texture.value();
        ZipEntry entry = pack.getEntry(name);
        if (entry == null) return;
        byte[] bytes = readEntry(entry, MAX_IMAGE_BYTES);
        BufferedImage image = readPng(bytes, name);
        int cellWidth = image.getWidth() / columns;
        int cellHeight = image.getHeight() / rows.size();
        if (cellWidth == 0 || cellHeight == 0 || cellWidth > GLYPH_ATLAS_EDGE || cellHeight > GLYPH_ATLAS_EDGE) return;
        float scale = (float) height / cellHeight;
        for (int row = 0; row < rows.size(); row++) {
            for (int col = 0; col < columns; col++) {
                int character = rows.get(row)[col];
                if (character != 0 && !widths.containsKey(character)) {
                    int visibleWidth = visibleWidth(image, col * cellWidth, row * cellHeight, cellWidth, cellHeight);
                    int advance = Math.round(visibleWidth * scale) + 1;
                    widths.put(character, (float) advance);
                    if (visibleWidth > 0) {
                        bitmaps.put(character, new Bitmap(advance, cellWidth * scale, height, ascent));
                    }
                }
            }
        }
    }

    private static int visibleWidth(BufferedImage image, int x, int y, int width, int height) {
        for (int col = width - 1; col >= 0; col--) {
            for (int row = 0; row < height; row++) {
                if (image.getRGB(x + col, y + row) >>> 24 != 0) return col + 1;
            }
        }
        return 0;
    }

    private static BufferedImage readPng(byte[] bytes, String name) throws IOException {
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var reader = ImageIO.getImageReadersByFormatName("png").next();
            try {
                reader.setInput(stream);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_IMAGE_PIXELS) {
                    throw new IOException("Слишком большая текстура " + name);
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    public record Font(Map<Integer, Float> widths, Map<Integer, Bitmap> bitmaps) {
        private static final Font EMPTY = new Font(Map.of(), Map.of());

        public Font overlay(Font higher) {
            Map<Integer, Float> combinedWidths = new HashMap<>(widths);
            combinedWidths.putAll(higher.widths);
            Map<Integer, Bitmap> combinedBitmaps = new HashMap<>(bitmaps);
            higher.widths.keySet().forEach(combinedBitmaps::remove);
            combinedBitmaps.putAll(higher.bitmaps);
            return new Font(Map.copyOf(combinedWidths), Map.copyOf(combinedBitmaps));
        }
    }

    public record Bitmap(int advance, double width, int height, int ascent) {
    }
}
