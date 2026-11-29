package ru.rulhot.rVisualBoards.hook;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.util.logger.Logger;

public final class PlaceholderApiHook {

    private PlaceholderApiHook() {
    }

    public static @NotNull String resolve(@Nullable OfflinePlayer player, @NotNull String text) {
        try {
            String result = PlaceholderAPI.setPlaceholders(player, text);
            return result == null ? "" : result;
        } catch (RuntimeException exception) {
            Logger.debug("Ошибка PlaceholderAPI для '" + text + "': " + exception.getMessage());
            return "";
        }
    }
}
