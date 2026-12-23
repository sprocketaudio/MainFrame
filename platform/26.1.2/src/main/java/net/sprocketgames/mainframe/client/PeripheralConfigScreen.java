package net.sprocketgames.mainframe.client;

import net.sprocketgames.mainframe.terminal.ItemHover;
import net.sprocketgames.mainframe.terminal.NativeResources;
import java.util.function.IntFunction;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.sprocketgames.mainframe.runtime.PeripheralConfig;
import net.sprocketgames.mainframe.runtime.PeripheralConfig.Operation;

public final class PeripheralConfigScreen extends Screen {
    @Override public void extractBackground(GuiGraphicsExtractor g,int x,int y,float tick){}
    private PeripheralConfig.View view;
    private final IntFunction<String> chemicalName;
    private PeripheralPanel panel;
    private int ticks;
    private Screen parent;
    public void parent(Screen parent){this.parent=parent;}

    public PeripheralConfigScreen(PeripheralConfig.View initial,IntFunction<String> chemicalName){
        super(Component.translatable(initial.resourceInterface()?"block.mainframe.resource_interface":initial.sensor()?"block.mainframe.sensor":"block.mainframe.actuator"));
        this.view=initial;this.chemicalName=chemicalName;
    }
    public void receive(PeripheralConfig.View update){
        if(!view.session().equals(update.session()))return;
        if(update.name().isEmpty()){onClose();return;}
        view=update;
        if(panel!=null)panel.receive(update);
    }
    @Override protected void init(){
        panel=new PeripheralPanel(font,width,height,view,this::addWidget,this::addWidget,this::setFocused,
                net.neoforged.neoforge.client.network.ClientPacketDistributor::sendToServer,this::onClose,()->net.sprocketgames.mainframe.terminal.StationClient.openContextHelp(this,view.resourceInterface()?"hardware.resource_interface":"app.devices"),chemicalName);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        if(minecraft.level==null || minecraft.player==null || !view.remote() && (!minecraft.level.hasChunkAt(view.pos()) ||
                minecraft.player.distanceToSqr(view.pos().getCenter())>Math.pow(minecraft.player.blockInteractionRange()+1,2))){
            onClose();return;
        }
        if(++ticks%10==0)panel.request(Operation.REFRESH,0,"");
    }
    @Override public void onClose(){
        if(panel!=null && minecraft.getConnection()!=null)panel.request(Operation.CLOSE,0,"");
        if(parent==null)super.onClose();else minecraft.setScreen(parent);
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean twice){
        return event.button()==0 && panel.click(event.x(),event.y()) || super.mouseClicked(event,twice);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event){
        return panel.key(event.key()) || super.keyPressed(event);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        return panel.scroll(dy) || super.mouseScrolled(x,y,dx,dy);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float tick){
        ItemHover.begin(this,mx,my);
        super.extractRenderState(g,mx,my,tick);
        panel.paint(new BasicConsole.ChromeSurface(){
            public void sprite(String id,int x,int y,int w,int h){g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,net.minecraft.resources.Identifier.fromNamespaceAndPath("mainframe","desktop/"+id),x,y,w,h);}
            public void rect(int x,int y,int w,int h,int colour){g.fill(x,y,x+w,y+h,colour);}
            public void text(FormattedCharSequence value,int x,int y,int colour){g.text(font,value,x,y,colour,false);}
            public void smallText(FormattedCharSequence value,int x,int y,int colour){
                g.pose().pushMatrix(); g.pose().translate(x,y); g.pose().scale(.8f,.8f);
                try{text(value,0,0,colour);}finally{g.pose().popMatrix();}
            }
            public void clip(int x,int y,int w,int h){g.enableScissor(x,y,x+w,y+h);}
            public void unclip(){g.disableScissor();}
            public void resource(net.sprocketgames.mainframe.terminal.DesktopResource entry,int x,int y){NativeResources.draw(g,entry,x,y);}
            public void item(String id,int x,int y){
                var resource=net.sprocketgames.mainframe.terminal.DesktopResource.lookup("item",id);
                if(resource!=null && !resource.stack().isEmpty())NativeResources.item(g,resource.stack(),x,y);
            }
            public void field(EditBox box){box.extractRenderState(g,mx,my,tick);}
            public void tooltip(Component message,int x,int y){g.setTooltipForNextFrame(font,message,x,y);}
        },mx,my,net.minecraft.client.Minecraft.getInstance().mouseHandler.isLeftPressed());
    }
}
