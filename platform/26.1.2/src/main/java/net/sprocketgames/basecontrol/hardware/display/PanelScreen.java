package net.sprocketgames.basecontrol.hardware.display;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.sprocketgames.basecontrol.client.ScreenFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.sprocketgames.basecontrol.client.DashboardPainter;

final class PanelScreen extends Screen{
    private final BlockPos pos;
    private Button close;
    private DisplayProfile.Mapping map;
    private int left,top;
    private net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Picture visible;
    PanelScreen(BlockPos pos){super(Component.translatable("block.basecontrol.display_panel"));this.pos=pos;}
    public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        close=addWidget(Button.builder(Component.literal("×"),b->onClose()).bounds(width-23,3,17,16).build());
    }
    public void tick(){
        if(minecraft.level==null || minecraft.player==null || !minecraft.level.hasChunkAt(pos) ||
                minecraft.player.distanceToSqr(pos.getCenter())>Math.pow(minecraft.player.blockInteractionRange()+1,2))onClose();
    }
    @Override public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g,int mx,int my,float partial){
        visible=null;
        var surface=new ScreenFrame.Surface(){
            public void rect(int x,int y,int w,int h,int color){g.fill(x,y,x+w,y+h,color);}
            public void text(net.minecraft.util.FormattedCharSequence value,int x,int y,int color){g.text(font,value,x,y,color,false);}
        };
        ScreenFrame.base(surface,width,height,getTitle().getString());
        if(minecraft.level==null || !(minecraft.level.getBlockEntity(pos) instanceof PanelEntity panel)){
            ScreenFrame.button(surface,font,close,mx,my,null,false,false);
            return;
        }
        var data=PanelClient.view(panel,true);
        if(data==null || panel.dashboardPicture==null){
            PanelClient.paintScreenStatus(data,font,width,height,surface);
            ScreenFrame.button(surface,font,close,mx,my,null,false,false);
            return;
        }
        visible=panel.dashboardPicture;var board=visible.board();
        double factor=Math.min((width-12)/(data.width()-.19),(height-12)/(data.height()-.12));
        int w=(int)((data.width()-.19)*factor),h=(int)((data.height()-.12)*factor);
        left=(width-w)/2;top=(height-h)/2;map=visible.profile().mapping(w,h,board.width(),board.height());
        g.enableScissor(left,top,left+w,top+h);
        g.pose().pushMatrix();g.pose().translate((float)(left+map.x()),(float)(top+map.y()));g.pose().scale((float)map.sx(),(float)map.sy());
        DashboardPainter.draw(board,visible.values(),visible.charts(),DashboardPainter.viewport(new DashboardPainter.Surface(){
            public void item(String id,int x,int y,int size){float scale=size/16f;g.pose().pushMatrix();g.pose().translate((float)x,(float)y);g.pose().scale(scale,scale);var item=net.sprocketgames.basecontrol.terminal.DesktopResource.lookup("item",id);if(item!=null && !item.stack().isEmpty())g.item(item.stack(),0,0);g.pose().popMatrix();}
            public void text(String s,int x,int y,int c){g.text(font,s,x,y,c,false);}
            public void text(String s,int x,int y,int c,int scale){g.pose().pushMatrix();g.pose().translate((float)x,(float)y);g.pose().scale(scale,scale);text(s,0,0,c);g.pose().popMatrix();}
            public void rect(int x,int y,int w,int h,int c){g.fill(x,y,x+w,y+h,c);}
        },map,visible.profile().brightness()),visible.profile().interactive() && mx>=left && my>=top && mx<left+w && my<top+h?board.commandAt((mx-left-map.x())/map.sx(),(my-top-map.y())/map.sy()):-1, net.minecraft.client.Minecraft.getInstance().mouseHandler.isLeftPressed());
        g.pose().popMatrix();g.disableScissor();
        g.nextStratum();
        ScreenFrame.button(surface,font,close,mx,my,null,false,false);
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick){double x=event.x(),y=event.y();int button=event.button();
        if(super.mouseClicked(event,doubleClick))return true;
        if(button==0 && visible!=null && visible.profile().interactive() && map!=null){
            double bx=(x-left-map.x())/map.sx(),by=(y-top-map.y())/map.sy();
            if(map.contains(bx,by) && visible.board().commandAt(bx,by)>=0)PanelRenderer.touch(new DisplayPacket.Touch(pos,visible.board().id(),
                    visible.board().revision(),visible.profile().revision(),true,bx,by));
        }
        return true;
    }
}
