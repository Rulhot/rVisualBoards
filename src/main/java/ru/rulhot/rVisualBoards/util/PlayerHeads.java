package ru.rulhot.rVisualBoards.util;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public final class PlayerHeads {

    public static final String TAG = "<sprite:head>";
    private static final @Nullable Class<? extends Component> OBJECT_COMPONENT = findObjectComponent();
    private final @NotNull Function<UUID, Component> lookup;
    private final @NotNull Cache<UUID, Component> cache = CacheBuilder.newBuilder()
            .maximumSize(4096).expireAfterWrite(1, TimeUnit.MINUTES).build();

    public PlayerHeads(@NotNull Function<UUID, Component> lookup) {
        this.lookup = lookup;
    }

    public static boolean supported() {
        return OBJECT_COMPONENT != null;
    }

    public static boolean isObject(@NotNull Component component) {
        return OBJECT_COMPONENT != null && OBJECT_COMPONENT.isInstance(component);
    }

    public static @Nullable Class<? extends Component> objectType() {
        return OBJECT_COMPONENT;
    }

    private static @Nullable Class<? extends Component> findObjectComponent() {
        try {
            return Class.forName("net.kyori.adventure.text.ObjectComponent", false, Component.class.getClassLoader())
                    .asSubclass(Component.class);
        } catch (ClassNotFoundException ignored) {
            return null;
        }
    }

    public @NotNull Component find(@NotNull String rawId) {
        if (rawId.length() != 36) return Component.empty();
        UUID id;
        try {
            id = UUID.fromString(rawId);
        } catch (IllegalArgumentException ignored) {
            return Component.empty();
        }
        return cache.asMap().computeIfAbsent(id, lookup);
    }

    public static @NotNull Component create(@NotNull UUID id, @Nullable String value, @Nullable String signature) {
        if (!supported()) return Component.empty();
        JsonArray encodedId = new JsonArray();
        encodedId.add((int) (id.getMostSignificantBits() >>> 32));
        encodedId.add((int) id.getMostSignificantBits());
        encodedId.add((int) (id.getLeastSignificantBits() >>> 32));
        encodedId.add((int) id.getLeastSignificantBits());
        JsonObject profile = new JsonObject();
        profile.add("id", encodedId);
        if (value != null && !value.isBlank()) {
            JsonObject property = new JsonObject();
            property.addProperty("name", "textures");
            property.addProperty("value", value);
            if (signature != null && !signature.isBlank()) property.addProperty("signature", signature);
            JsonArray properties = new JsonArray();
            properties.add(property);
            profile.add("properties", properties);
        }
        JsonObject component = new JsonObject();
        component.addProperty("type", "object");
        component.add("player", profile);
        return GsonComponentSerializer.gson().deserializeFromTree(component);
    }
}
