package ru.rulhot.rVisualBoards.hook;

import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.plugin.PluginManager;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.util.logger.Logger;

import java.util.function.Supplier;

public final class ResourcePackHooks {

    private ResourcePackHooks() {
    }

    public static @Nullable TagResolver find(PluginManager plugins) {
        TagResolver itemsAdder = load(plugins, "ItemsAdder", ItemsAdderHook::resolver);
        TagResolver nexo = load(plugins, "Nexo", NexoHook::resolver);
        if (itemsAdder == null) return nexo;
        return nexo == null ? itemsAdder : TagResolver.resolver(itemsAdder, nexo);
    }

    private static @Nullable TagResolver load(PluginManager plugins, String name, Supplier<TagResolver> resolver) {
        if (!plugins.isPluginEnabled(name)) return null;
        try {
            return resolver.get();
        } catch (RuntimeException | LinkageError error) {
            Logger.warn("Не удалось подключить иконки " + name + ": " + error.getMessage());
            return null;
        }
    }
}
