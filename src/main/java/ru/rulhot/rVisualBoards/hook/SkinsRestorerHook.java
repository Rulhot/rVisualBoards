package ru.rulhot.rVisualBoards.hook;

import net.kyori.adventure.text.Component;
import net.skinsrestorer.api.SkinsRestorerProvider;
import org.bukkit.plugin.PluginManager;
import org.jetbrains.annotations.NotNull;
import ru.rulhot.rVisualBoards.util.PlayerHeads;
import ru.rulhot.rVisualBoards.util.logger.Logger;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SkinsRestorerHook {

    private SkinsRestorerHook() {
    }

    public static @NotNull PlayerHeads playerHeads(@NotNull PluginManager plugins) {
        if (plugins.isPluginEnabled("SkinsRestorer")) {
            try {
                return connected();
            } catch (RuntimeException | LinkageError error) {
                Logger.warn("Не удалось подключить SkinsRestorer: " + error.getMessage());
            }
        }
        return new PlayerHeads(SkinsRestorerHook::defaultHead);
    }

    private static @NotNull PlayerHeads connected() {
        var storage = SkinsRestorerProvider.get().getPlayerStorage();
        var warned = new AtomicBoolean();
        return new PlayerHeads(id -> {
            try {
                return storage.getSkinOfPlayer(id)
                        .map(skin -> PlayerHeads.create(id, skin.getValue(), skin.getSignature()))
                        .orElseGet(() -> defaultHead(id));
            } catch (RuntimeException | LinkageError error) {
                if (warned.compareAndSet(false, true)) {
                    Logger.warn("Не удалось прочитать скин из SkinsRestorer: " + error.getMessage());
                }
                return defaultHead(id);
            }
        });
    }

    private static @NotNull Component defaultHead(UUID id) {
        return PlayerHeads.create(id, null, null);
    }
}
