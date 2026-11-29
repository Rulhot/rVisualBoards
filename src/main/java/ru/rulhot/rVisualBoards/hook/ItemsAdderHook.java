package ru.rulhot.rVisualBoards.hook;

import dev.lone.itemsadder.api.FontImages.FontImageWrapper;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

final class ItemsAdderHook {

    private static final Key DEFAULT_FONT = Key.key("minecraft", "default");

    private ItemsAdderHook() {
    }

    static TagResolver resolver() {
        return TagResolver.resolver("ia", (args, context) -> {
            String id = args.popOr("Укажи ID иконки ItemsAdder").value();
            if (args.hasNext()) id += ":" + args.pop().value();
            FontImageWrapper image = FontImageWrapper.instance(id);
            if (image == null) throw context.newException("Нет иконки ItemsAdder " + id, args);
            return Tag.selfClosingInserting(Component.text(image.getString(), NamedTextColor.WHITE).font(DEFAULT_FONT));
        });
    }
}
