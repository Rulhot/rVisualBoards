package ru.rulhot.rVisualBoards.hologram;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.model.BoardLayout;
import ru.rulhot.rVisualBoards.util.MessageUtil;

import java.util.Map;

record HologramText(@NotNull Component component, double scale, boolean exact) {

    private static final String OPEN = "<scale:";
    private static final String CLOSE = "</scale>";

    static @NotNull Template template(@NotNull String raw) {
        int end = raw.startsWith(OPEN) ? raw.indexOf('>', OPEN.length()) : -1;
        if (end < 0) return new Template(raw, 0D, false);

        String argument = raw.substring(OPEN.length(), end);
        boolean exact = argument.endsWith(":exact") || argument.endsWith(":free");
        double scale;
        try {
            double number = Double.parseDouble(exact ? argument.substring(0, argument.lastIndexOf(':')) : argument);
            scale = number >= BoardLayout.MIN_SCALE && number <= BoardLayout.MAX_SCALE ? number : 0D;
        } catch (NumberFormatException ignored) {
            scale = 0D;
        }
        int contentEnd = raw.endsWith(CLOSE) ? raw.length() - CLOSE.length() : raw.length();
        return new Template(raw.substring(end + 1, contentEnd), scale, exact && scale != 0D);
    }

    static @NotNull HologramText parse(@NotNull String raw, @NotNull Map<String, ?> placeholders,
                                       @Nullable Audience viewer) {
        var template = template(raw);
        return new HologramText(MessageUtil.parseText(template.content(), placeholders, viewer), template.scale(), template.exact());
    }

    double scaleOr(double fallback) {
        return scale == 0D ? fallback : scale;
    }

    record Template(@NotNull String content, double scale, boolean exact) {
    }
}
