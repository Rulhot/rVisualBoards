package ru.rulhot.rVisualBoards.hook;

import org.bukkit.plugin.PluginManager;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.model.PunishmentStatus;
import ru.rulhot.rVisualBoards.util.logger.Logger;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

public interface PunishmentHook {

    CompletionStage<PunishmentStatus> lookup(UUID id);

    default Runnable onBanChange(Consumer<String> invalidate) {
        return () -> {};
    }

    static @Nullable PunishmentHook find(PluginManager plugins) {
        for (String name : List.of("LiteBans", "LibertyBans", "AdvancedBan")) {
            if (!plugins.isPluginEnabled(name)) {
                continue;
            }
            try {
                PunishmentHook hook = switch (name) {
                    case "LiteBans" -> new LiteBansHook();
                    case "LibertyBans" -> new LibertyBansHook();
                    case "AdvancedBan" -> new AdvancedBanHook();
                    default -> throw new IllegalStateException(name);
                };
                Logger.info("Оформление наказаний подключено к " + name);
                return hook;
            } catch (RuntimeException | LinkageError error) {
                Logger.warn("Не удалось подключить " + name + " для оформления наказаний: " + error.getMessage());
            }
        }
        return null;
    }
}
