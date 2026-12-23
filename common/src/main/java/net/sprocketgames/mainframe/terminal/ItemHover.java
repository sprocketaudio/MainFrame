package net.sprocketgames.mainframe.terminal;

import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;

/** The topmost custom item drawn under the cursor. Vanilla slots stay with Minecraft. */
public final class ItemHover {
    private static WeakReference<Screen> owner=new WeakReference<>(null);
    private static StationScreenBase.HoverItem hit;
    static int mouseX,mouseY;

    private ItemHover(){}

    public static void begin(Screen screen,int x,int y){
        // Embedded software panels share the desktop's coordinates and frame.
        if(Minecraft.getInstance().screen!=screen)return;
        if(owner.get()!=screen)owner=new WeakReference<>(screen);
        mouseX=x;
        mouseY=y;
        hit=null;
    }

    static void cover(int x,int y,int w,int h){
        if(mouseX>=x && mouseX<x+w && mouseY>=y && mouseY<y+h)hit=null;
    }

    static void item(ItemStack stack,int x,int y,int w,int h){
        if(mouseX>=x && mouseX<x+w && mouseY>=y && mouseY<y+h && !stack.isEmpty())
            hit=new StationScreenBase.HoverItem(stack,new StationScreenBase.Bounds(x,y,w,h));
    }

    static boolean typing(Screen screen){
        return screen.getFocused() instanceof EditBox box && box.isFocused();
    }

    static StationScreenBase.HoverItem get(Screen screen,double x,double y){
        return screen!=null && owner.get()==screen && hit!=null && hit.area().contains(x,y)
                && !typing(screen)?hit:null;
    }
}
