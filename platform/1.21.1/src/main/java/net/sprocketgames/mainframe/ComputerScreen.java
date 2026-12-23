package net.sprocketgames.mainframe;

import net.sprocketgames.mainframe.terminal.ItemHover;
import net.sprocketgames.mainframe.terminal.NativeResources;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.sprocketgames.mainframe.client.BasicConsole;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.terminal.ConfigurationFloppy;

public final class ComputerScreen extends AbstractContainerScreen<ComputerMenu> {
    private BasicConsole console;

    ComputerScreen(ComputerMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title);
        imageHeight=BasicConsole.HEIGHT;
    }

    @Override protected void init(){
        imageWidth=BasicConsole.fitWidth(width);
        imageHeight=BasicConsole.fitHeight(height);
        super.init();
        console=new BasicConsole(font,leftPos,topPos,imageWidth,imageHeight,menu.portData,()->net.sprocketgames.mainframe.terminal.StationClient.openContextHelp(this,"start.first"),this::addWidget,this::addWidget,
                action->{if(minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,action);},
                edit->net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                        new net.sprocketgames.mainframe.runtime.BasicComputerSync.Numbers(menu.containerId,edit.threshold(),edit.margin(),edit.strength(),edit.enable())),
                net.neoforged.neoforge.network.PacketDistributor::sendToServer,
                this::onClose,MachineMeasurements::chemicalName);
    }

    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(console.dropdownKey(key))return true;
        if((key==257 || key==335) && console.enter())return true;
        if(getFocused() instanceof net.minecraft.client.gui.components.EditBox box && box.isVisible()
                && box.keyPressed(key,scan,modifiers))return true;
        return super.keyPressed(key,scan,modifiers);
    }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        return console.scroll(x,y,dy) || super.mouseScrolled(x,y,dx,dy);
    }

    @Override public boolean mouseClicked(double x,double y,int button){
        return button==0 && console.click(x,y) || super.mouseClicked(x,y,button);
    }

    private int value(int index){return menu.data.get(index);}

    private BasicConsole.State state(){
        return new BasicConsole.State(value(0),value(1),value(2),value(3),
                value(4)==1,(value(7)<<16)|(value(6)&65535),value(5),value(18)&65535);
    }

    @Override public void renderBackground(GuiGraphics graphics,int mouseX,int mouseY,float partial) {
        renderBg(graphics,partial,mouseX,mouseY);
    }

    @Override protected void renderBg(GuiGraphics graphics,float tick,int mouseX,int mouseY){
        ItemHover.begin(this,mouseX,mouseY);
        var surface=new BasicConsole.ChromeSurface(){
            public void sprite(String id,int x,int y,int w,int h){graphics.blitSprite(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mainframe","desktop/"+id),x,y,w,h);}
            public void overlay(Runnable paint){
                graphics.flush();
                graphics.pose().pushPose();
                graphics.pose().translate(0,0,100);
                try{paint.run();}finally{graphics.pose().popPose();}
            }
            public void smallText(FormattedCharSequence value,int x,int y,int colour){
                graphics.pose().pushPose(); graphics.pose().translate(x,y,0); graphics.pose().scale(.8f,.8f,1);
                try{text(value,0,0,colour);}finally{graphics.pose().popPose();}
            }
            public void clip(int x,int y,int w,int h){graphics.enableScissor(x,y,x+w,y+h);}
            public void unclip(){graphics.disableScissor();}
            public void item(String id,int x,int y){
                var item=net.sprocketgames.mainframe.terminal.DesktopResource.lookup("item",id);
                if(item!=null && !item.stack().isEmpty())NativeResources.item(graphics,item.stack(),x,y);
            }
            public void field(net.minecraft.client.gui.components.EditBox box){box.render(graphics,mouseX,mouseY,tick);}
            public void tooltip(Component message,int x,int y){graphics.renderTooltip(font,message,x,y);}
            public void rect(int x,int y,int width,int height,int colour){
                graphics.fill(x,y,x+width,y+height,colour);
            }
            public void text(FormattedCharSequence text,int x,int y,int colour){
                graphics.drawString(font,text,x,y,colour,false);
            }
        };
        var disk=ConfigurationFloppy.held(minecraft.player);
        console.render(surface,title,state(),menu.console,!disk.isEmpty(),!disk.isEmpty() && !ConfigurationFloppy.occupied(disk),mouseX,mouseY);
    }

    @Override protected void renderLabels(GuiGraphics graphics,int mouseX,int mouseY){}
}
