package ru.rulhot.rVisualBoards.util;

import lombok.experimental.UtilityClass;
import me.imdanix.text.MiniTranslator;
import me.imdanix.text.MiniTranslator.Option;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.hook.MiniPlaceholdersHook;
import ru.rulhot.rVisualBoards.model.PunishmentStatus;
import ru.rulhot.rVisualBoards.model.Settings.Nicknames;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@UtilityClass
public class MessageUtil {

    private final @NotNull MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private final @NotNull MiniMessage EXTERNAL_MINI_MESSAGE = MiniMessage.builder()
            .tags(TagResolver.resolver(
                    StandardTags.color(),
                    StandardTags.shadowColor(),
                    StandardTags.font(),
                    StandardTags.decorations(),
                    StandardTags.gradient(),
                    StandardTags.rainbow(),
                    StandardTags.transition(),
                    StandardTags.reset()))
            .build();
    private final @NotNull String TAG_PREFIX = "rvb_";
    private final @NotNull String EXTERNAL_SEPARATOR = " ";
    private final @NotNull Set<Option> LEGACY_OPTIONS = Set.of(Option.COLOR, Option.FORMAT,
            Option.RESET, Option.GRADIENT, Option.DOUBLE_TO_ESCAPE);
    private final @NotNull Set<Option> LEGACY_ONLY_OPTIONS = Set.of(Option.COLOR, Option.FORMAT,
            Option.RESET, Option.GRADIENT, Option.DOUBLE_TO_ESCAPE, Option.CLOSE_COLORS);
    private final @NotNull String TAG_PATTERN = "</?[a-zA-Z#!?](?:[^<>'\"]|'(?:\\\\.|[^'\\\\])*'|\"(?:\\\\.|[^\"\\\\])*\")*>";
    private final @NotNull Pattern MINI_TAG = Pattern.compile(TAG_PATTERN);
    private final @NotNull Pattern TRAILING_FORMAT = Pattern.compile("(?:" + TAG_PATTERN + ")+$");
    private volatile @Nullable MiniPlaceholdersHook miniPlaceholders;
    private volatile @Nullable TagResolver glyphs;

    public void setMiniPlaceholders(@Nullable MiniPlaceholdersHook hook) {
        miniPlaceholders = hook;
    }

    public void setGlyphs(@Nullable TagResolver resolver) {
        glyphs = resolver;
    }

    public boolean hasAudienceResolvers() {
        return miniPlaceholders != null || glyphs != null;
    }

    public @NotNull Component parseText(@NotNull String text) {
        return parseText(text, Map.of(), null);
    }

    public @NotNull Component nickname(@NotNull String name, @NotNull Nicknames formats,
                                       @NotNull PunishmentStatus status, boolean own) {
        String template = formats.format(status, own);
        return template.equals("{name}") ? Component.text(name) : parseText(template, Map.of("name", name));
    }

    public @NotNull Component parseText(@NotNull String template, @NotNull Map<String, ?> placeholders) {
        return parseText(template, placeholders, null);
    }

    public @NotNull Component parseText(@NotNull String template, @NotNull Map<String, ?> placeholders,
                                       @Nullable Audience audience) {
        String prepared = translate(template);
        MiniPlaceholdersHook hook = miniPlaceholders;
        TagResolver icons = glyphs;
        boolean hasTags = template.indexOf('<') >= 0;
        boolean externalTags = hook != null && hasTags && template.indexOf('_') >= 0;
        boolean glyphTags = icons != null && hasTags;
        if (!externalTags && !glyphTags && placeholders.isEmpty()) {
            return MINI_MESSAGE.deserialize(prepared);
        }
        TagResolver.Builder resolvers = TagResolver.builder();
        if (externalTags) {
            resolvers.resolver(hook.resolver(audience));
        }
        if (glyphTags) {
            resolvers.resolver(icons);
        }
        for (Map.Entry<String, ?> entry : placeholders.entrySet()) {
            String tag = TAG_PREFIX + entry.getKey().toLowerCase(Locale.ROOT);
            prepared = prepared.replace("{" + entry.getKey() + "}", "<" + tag + ">");
            resolvers.resolver(entry.getValue() instanceof ComponentLike component
                    ? Placeholder.component(tag, component)
                    : Placeholder.unparsed(tag, String.valueOf(entry.getValue())));
        }
        return audience == null ? MINI_MESSAGE.deserialize(prepared, resolvers.build())
                : MINI_MESSAGE.deserialize(prepared, audience, resolvers.build());
    }

    public @NotNull Component parseExternal(@NotNull String raw) {
        if (raw.isBlank()) {
            return Component.empty();
        }
        String text = translate(raw);
        String visible = TRAILING_FORMAT.matcher(text).replaceFirst("");
        return EXTERNAL_MINI_MESSAGE.deserialize(visible.endsWith(EXTERNAL_SEPARATOR)
                ? text : text + EXTERNAL_SEPARATOR);
    }

    private @NotNull String translate(@NotNull String text) {
        if (text.indexOf('&') < 0 && text.indexOf('§') < 0) {
            return text;
        }
        Matcher tags = MINI_TAG.matcher(text);
        if (!tags.find()) {
            return MiniTranslator.toMini(text, LEGACY_ONLY_OPTIONS);
        }
        StringBuilder translated = new StringBuilder(text.length());
        int start = 0;
        do {
            translated.append(MiniTranslator.toMini(text.substring(start, tags.start()), LEGACY_OPTIONS));
            translated.append(tags.group());
            start = tags.end();
        } while (tags.find());
        return translated.append(MiniTranslator.toMini(text.substring(start), LEGACY_OPTIONS)).toString();
    }
}
