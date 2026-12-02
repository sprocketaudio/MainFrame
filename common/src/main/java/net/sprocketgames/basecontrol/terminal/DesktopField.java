package net.sprocketgames.basecontrol.terminal;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.util.function.Consumer;

final class DesktopField extends EditBox {
    int anchor;
    private String lastText;
    DesktopField(Font font,int x,int y,int width,int height,Component label){super(font,x,y,width,height,label);}
    @Override public void setResponder(Consumer<String> responder){
        lastText=getValue();
        // EditBox also notifies on cursor movement, including when the desktop restores focus.
        super.setResponder(responder==null?null:text->{
            if(text.equals(lastText))return;
            lastText=text;
            responder.accept(text);
        });
    }
    @Override public void setHighlightPos(int value){super.setHighlightPos(value);anchor=value;}
}
