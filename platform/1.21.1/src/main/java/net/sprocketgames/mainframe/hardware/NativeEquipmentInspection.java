package net.sprocketgames.mainframe.hardware;

import net.sprocketgames.mainframe.terminal.ItemHover;
import net.sprocketgames.mainframe.terminal.NativeResources;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

final class NativeEquipmentInspection extends CpuInspectionScreen {
    private static final java.util.Map<String,ResourceLocation> SPRITES=new java.util.HashMap<>();
    NativeEquipmentInspection(CpuInspectionPacket packet) { super(packet); }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float tick){}
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        return pageKey(key) || super.keyPressed(key,scan,modifiers);
    }
    @Override void unsubscribe() { net.neoforged.neoforge.network.PacketDistributor.sendToServer(new CpuInspectionPacket.Close(control)); }
    @Override void requestGuide() {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new BoardPacket(BoardPacket.Action.OPEN,control,control,BoardLayout.COMPACT.ordinal(),0));
    }
    @Override void requestLocation(net.minecraft.core.BlockPos fault) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new CpuInspectionPacket.Locate(control,fault));
    }
    @Override public void render(GuiGraphics g,int x,int y,float tick) {
        ItemHover.begin(this,x,y);
        super.render(g,x,y,tick);
        var surface=new Surface(){
            public void item(net.minecraft.world.item.ItemStack stack,int x,int y){NativeResources.item(g,stack,x,y);}
            public void clip(int x,int y,int w,int h){g.enableScissor(x,y,x+w,y+h);}
            public void unclip(){g.disableScissor();}
            public void sprite(String id,int x,int y,int w,int h){
                var texture=SPRITES.computeIfAbsent(id,key->ResourceLocation.fromNamespaceAndPath("mainframe","desktop/"+key));
                g.blitSprite(texture,x,y,w,h);
            }
            public void rect(int x,int y,int w,int h,int color){g.fill(x,y,x+w,y+h,color);}
            public void text(net.minecraft.util.FormattedCharSequence value,int x,int y,int color){g.drawString(font,value,x,y,color,false);}
        };
        draw(surface,x,y);
    }
}

