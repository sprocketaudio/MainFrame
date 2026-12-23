package net.sprocketgames.mainframe.watch;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

public final class ModuleGlyph {
    private ModuleGlyph(){}
    public static Component of(Ability ability){
        return glyph(0xe100+ability.ordinal());
    }
    public static Component software(String id){
        int index=net.sprocketgames.mainframe.software.Software.glyphIndex(id);
        return index<0?Component.empty():glyph(0xe110+index);
    }
    private static Component glyph(int code){
        return Component.literal(String.valueOf((char)code))
                .setStyle(Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.fromNamespaceAndPath("mainframe","augments"))));
    }
}
