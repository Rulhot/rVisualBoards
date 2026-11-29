package ru.rulhot.rVisualBoards.hook;

import io.github.miniplaceholders.api.MiniPlaceholders;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.plugin.PluginManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.util.logger.Logger;

public final class MiniPlaceholdersHook {

    MiniPlaceholdersHook() {
    }

    public static @Nullable MiniPlaceholdersHook find(@NotNull PluginManager plugins) {
        if (!plugins.isPluginEnabled("MiniPlaceholders")) {
            return null;
        }
        try {
            MiniPlaceholders.globalPlaceholders();
            MiniPlaceholders.audienceGlobalPlaceholders();
            return new MiniPlaceholdersHook();
        } catch (RuntimeException | LinkageError error) {
            Logger.warn("Не удалось подключить MiniPlaceholders: " + error.getMessage());
            return null;
        }
    }

    public @NotNull TagResolver resolver(@Nullable Audience audience) {
        return audience == null ? MiniPlaceholders.globalPlaceholders() : MiniPlaceholders.audienceGlobalPlaceholders();
    }
}
