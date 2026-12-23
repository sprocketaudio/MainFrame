package net.sprocketgames.mainframe.wear;

import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.terminal.DesktopChrome;

/** Shared by the worn visor and the Software Expansion Bay. */
public final class VisorIndicator {
    private VisorIndicator(){}

    public static String name(String custom){
        if(!custom.isBlank())return custom;
        return Component.translatable("item.mainframe.optical_visor").getString();
    }

    public static Component charge(int energy,int capacity){
        return Component.translatable("software.mainframe.charge",energy,capacity).append(" ("+energy*100/capacity+"%)");
    }

    public static void battery(DesktopChrome.Surface g,int x,int y,int energy,int capacity){
        int bars=Math.ceilDiv(energy*3,capacity);
        boolean low=energy*5<capacity;
        int colour=energy*10<capacity?0xffef8980:low?0xffedbb73:0xff91d9cb;
        int shell=low?colour:0xffdce5df;
        g.rect(x,y,15,10,shell);
        g.rect(x+15,y+3,2,4,shell);
        g.rect(x+1,y+1,13,8,0xff182328);
        for(int i=0;i<3;i++)g.rect(x+2+i*4,y+2,3,6,i<bars?colour:0xff435659);
    }
}
