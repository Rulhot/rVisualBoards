package ru.rulhot.rVisualBoards.hook;

import com.nexomc.nexo.glyphs.GlyphTag;
import com.nexomc.nexo.glyphs.ShiftTag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

final class NexoHook {

    private NexoHook() {
    }

    static TagResolver resolver() {
        return TagResolver.resolver(GlyphTag.INSTANCE.getRESOLVER(), ShiftTag.INSTANCE.getRESOLVER());
    }
}
