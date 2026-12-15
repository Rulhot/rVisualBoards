package ru.rulhot.rVisualBoards.model;

import net.kyori.adventure.text.Component;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public record LeaderboardSnapshot(long version, @NotNull List<Entry> entries, boolean complete) {

    public static final int UNRANKED = 0;

    private static final @NotNull Pattern NON_DIGITS = Pattern.compile("[^0-9]");

    public LeaderboardSnapshot {
        entries = List.copyOf(entries);
    }

    public static int parsePosition(@NotNull String raw) {
        String digits = NON_DIGITS.matcher(raw).replaceAll("");
        if (digits.isEmpty()) {
            return UNRANKED;
        }
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException exception) {
            return UNRANKED;
        }
    }

    public @Nullable Entry entry(int place) {
        int index = place - 1;
        if (index < 0 || index >= entries.size()) {
            return null;
        }
        return entries.get(index);
    }

    public int filledPlaces() {
        return entries.size();
    }

    public boolean confirmsPlace(int place, @NotNull String playerName) {
        if (place <= UNRANKED) {
            return false;
        }
        Entry entry = entry(place);
        if (entry == null) {
            return !complete;
        }
        return entry.name().equalsIgnoreCase(playerName);
    }

    public record Key(@NotNull String id, @NotNull TopDefinition.Period period) {
    }

    public record Entry(int place, @NotNull String prefix, @NotNull String name, @NotNull String value,
                        @NotNull PunishmentStatus punishment, @NotNull Map<String, String> fields,
                        @NotNull Component head) {

        public Entry {
            fields = Map.copyOf(fields);
        }

        public Entry(int place, @NotNull String prefix, @NotNull String name, @NotNull String value,
                     @NotNull PunishmentStatus punishment, @NotNull Map<String, String> fields) {
            this(place, prefix, name, value, punishment, fields, Component.empty());
        }

        public Entry(int place, @NotNull String prefix, @NotNull String name, @NotNull String value,
                     @NotNull PunishmentStatus punishment) {
            this(place, prefix, name, value, punishment, Map.of());
        }

        public Entry(int place, @NotNull String prefix, @NotNull String name, @NotNull String value) {
            this(place, prefix, name, value, PunishmentStatus.NONE);
        }
    }

    public record Standing(@NotNull String position, @NotNull String value, boolean ranked,
                           @NotNull PunishmentStatus punishment) {

        public static final @NotNull Standing UNKNOWN = new Standing("0", "0", false);

        public Standing(@NotNull String position, @NotNull String value, boolean ranked) {
            this(position, value, ranked, PunishmentStatus.NONE);
        }
    }
}
