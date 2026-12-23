package net.sprocketgames.mainframe.platform;

import net.sprocketgames.mainframe.terminal.ItemHover;
import net.sprocketgames.mainframe.terminal.NativeResources;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.sprocketgames.mainframe.client.BasicConsole;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.terminal.ConfigurationFloppy;

public final class ComputerScreen extends AbstractContainerScreen<ComputerMenu> {
    private BasicConsole console;

    @Override public void extractBackground(GuiGraphicsExtractor graphics,int mouseX,int mouseY,float partial) {}

    ComputerScreen(ComputerMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title,BasicConsole.WIDTH,BasicConsole.HEIGHT);
    }

    @Override protected void init(){
        super.init();
        int consoleWidth=BasicConsole.fitWidth(width),consoleHeight=BasicConsole.fitHeight(height);
        console=new BasicConsole(font,(width-consoleWidth)/2,(height-consoleHeight)/2,consoleWidth,consoleHeight,menu.portData,()->net.sprocketgames.mainframe.terminal.StationClient.openContextHelp(this,"start.first"),this::addWidget,this::addWidget,
                action->{if(minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,action);},
                edit->net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                        new net.sprocketgames.mainframe.runtime.BasicComputerSync.Numbers(menu.containerId,edit.threshold(),edit.margin(),edit.strength(),edit.enable())),
                net.neoforged.neoforge.client.network.ClientPacketDistributor::sendToServer,
                this::onClose,ignored->"");
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event){
        if(console.dropdownKey(event.key()))return true;
        if((event.key()==257 || event.key()==335) && console.enter())return true;
        if(getFocused() instanceof net.minecraft.client.gui.components.EditBox box && box.isVisible()
                && box.keyPressed(event))return true;
        return super.keyPressed(event);
    }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        return console.scroll(x,y,dy) || super.mouseScrolled(x,y,dx,dy);
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean twice){
        return event.button()==0 && console.click(event.x(),event.y()) || super.mouseClicked(event,twice);
    }

    private int value(int index){return menu.data.get(index);}

    private BasicConsole.State state(){
        return new BasicConsole.State(value(2),value(3),value(4),value(5),value(6)==1,value(7),value(8),value(11)&65535);
    }

    @Override public void extractContents(GuiGraphicsExtractor graphics,int mouseX,int mouseY,float tick){
        ItemHover.begin(this,mouseX,mouseY);
        var surface=new BasicConsole.ChromeSurface(){
            public void sprite(String id,int x,int y,int w,int h){graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,net.minecraft.resources.Identifier.fromNamespaceAndPath("mainframe","desktop/"+id),x,y,w,h);}
            public void overlay(Runnable paint){
                graphics.nextStratum();
                paint.run();
            }
            public void smallText(FormattedCharSequence value,int x,int y,int colour){
                graphics.pose().pushMatrix(); graphics.pose().translate(x,y); graphics.pose().scale(.8f,.8f);
                try{text(value,0,0,colour);}finally{graphics.pose().popMatrix();}
            }
            public void clip(int x,int y,int w,int h){graphics.enableScissor(x,y,x+w,y+h);}
            public void unclip(){graphics.disableScissor();}
            public void item(String id,int x,int y){
                var item=net.sprocketgames.mainframe.terminal.DesktopResource.lookup("item",id);
                if(item!=null && !item.stack().isEmpty())NativeResources.item(graphics,item.stack(),x,y);
            }
            public void field(net.minecraft.client.gui.components.EditBox box){box.extractRenderState(graphics,mouseX,mouseY,0);}
            public void tooltip(Component message,int x,int y){graphics.setTooltipForNextFrame(font,message,x,y);}
            public void rect(int x,int y,int width,int height,int colour){
                graphics.fill(x,y,x+width,y+height,colour);
            }
            public void text(FormattedCharSequence text,int x,int y,int colour){
                graphics.text(font,text,x,y,colour,false);
            }
        };
        var disk=ConfigurationFloppy.held(minecraft.player);
        console.render(surface,title,state(),menu.console,!disk.isEmpty(),!disk.isEmpty() && !ConfigurationFloppy.occupied(disk),mouseX,mouseY);
        super.extractContents(graphics,mouseX,mouseY,tick);
    }

    @Override protected void extractLabels(GuiGraphicsExtractor graphics,int mouseX,int mouseY){}
}
