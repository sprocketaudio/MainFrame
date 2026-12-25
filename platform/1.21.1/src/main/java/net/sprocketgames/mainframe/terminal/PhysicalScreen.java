package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** JEI reads the parent container. Delegate drawing and gestures to the original station desktop. */
final class PhysicalScreen extends AbstractContainerScreen<PhysicalMenu> {
    final StationScreen station;
    PhysicalScreen(StationScreen station){
        super(new PhysicalMenu(station),Minecraft.getInstance().player.getInventory(),station.getTitle());
        this.station=station;
    }
    static void stock(StationPacket.StockRecipe packet){net.neoforged.neoforge.network.PacketDistributor.sendToServer(packet);}
    @Override protected void init(){
        station.init(minecraft,width,height);
        var area=station.jeiArea();
        if(area!=null){leftPos=area.x();topPos=area.y();imageWidth=area.w();imageHeight=area.h();}
    }
    @Override public void removed(){if(!StationClient.viewing(station))station.removed();}
    @Override public void onClose(){station.onClose();}
    @Override protected void containerTick(){station.tick();}
    @Override public void mouseMoved(double x,double y){station.mouseMoved(x,y);}
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){return station.mouseScrolled(x,y,dx,dy);}
    @Override public boolean mouseClicked(double x,double y,int button){return station.mouseClicked(x,y,button);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){return station.mouseDragged(x,y,button,dx,dy);}
    @Override public boolean mouseReleased(double x,double y,int button){return station.mouseReleased(x,y,button);}
    @Override public boolean keyPressed(int key,int scancode,int modifiers){return station.keyPressed(key,scancode,modifiers);}
    @Override public boolean charTyped(char c,int modifiers){return station.charTyped(c,modifiers);}
    @Override protected void renderBg(net.minecraft.client.gui.GuiGraphics g,float tick,int x,int y){}
    @Override public void render(net.minecraft.client.gui.GuiGraphics g,int x,int y,float tick){
        station.render(g,x,y,tick);
        // The delegated render bypasses the container events used by recipe overlays.
        NeoForge.EVENT_BUS.post(new ContainerScreenEvent.Render.Background(this,g,x,y));
        NeoForge.EVENT_BUS.post(new ContainerScreenEvent.Render.Foreground(this,g,x,y));
    }
}
