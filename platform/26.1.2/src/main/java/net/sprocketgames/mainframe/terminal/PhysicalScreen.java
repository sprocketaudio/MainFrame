package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** JEI reads the parent container. Delegate drawing and gestures to the original station desktop. */
final class PhysicalScreen extends AbstractContainerScreen<PhysicalMenu> {
    final StationScreen station;
    PhysicalScreen(StationScreen station){
        super(new PhysicalMenu(station),Minecraft.getInstance().player.getInventory(),station.getTitle(),station.machineWidth(),station.machineHeight());
        this.station=station;
    }
    static void stock(StationPacket.StockRecipe packet){net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(packet);}
    @Override protected void init(){
        station.init(width,height);
        var area=station.jeiArea();
        if(area!=null){leftPos=area.x();topPos=area.y();}
    }
    @Override public void removed(){if(!StationClient.viewing(station))station.removed();}
    @Override public void onClose(){station.onClose();}
    @Override protected void containerTick(){station.tick();}
    @Override public void mouseMoved(double x,double y){station.mouseMoved(x,y);}
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){return station.mouseScrolled(x,y,dx,dy);}
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick){return station.mouseClicked(event,doubleClick);}
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,double dx,double dy){return station.mouseDragged(event,dx,dy);}
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event){return station.mouseReleased(event);}
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event){return station.keyPressed(event);}
    @Override public boolean charTyped(net.minecraft.client.input.CharacterEvent event){return station.charTyped(event);}
    @Override public void extractBackground(net.minecraft.client.gui.GuiGraphicsExtractor g,int x,int y,float tick){
        station.extractBackground(g,x,y,tick);
    }
    @Override public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g,int x,int y,float tick){
        station.extractRenderState(g,x,y,tick);
        // Screen emits this event itself only for screens outside the container hierarchy.
        NeoForge.EVENT_BUS.post(new ScreenEvent.Render.Foreground(this,g,x,y,tick));
    }
}
