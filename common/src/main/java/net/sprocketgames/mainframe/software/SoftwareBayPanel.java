package net.sprocketgames.mainframe.software;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import net.sprocketgames.mainframe.terminal.StationClient;

import java.util.*;
import java.util.function.Consumer;
import net.sprocketgames.mainframe.wear.VisorIndicator;
import net.sprocketgames.mainframe.client.ActionTone;
import static net.sprocketgames.mainframe.client.ScreenFrame.*;
import static net.sprocketgames.mainframe.software.SoftwareBayMenu.*;

final class SoftwareBayPanel {
    interface Surface extends ScreenFrame.Surface, DesktopChrome.Surface {
        void item(ItemStack icon,int x,int y);
    }

    private final ItemStack icon=net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.stack(SoftwareBay.ID,1);
    private final int left,top;
    final Button help,close;
    boolean openingHelp;

    static boolean compact(){
        return Minecraft.getInstance().getWindow().getGuiScaledHeight()<316;
    }
    static int preferredWidth(){
        return Minecraft.getInstance().getWindow().getGuiScaledWidth()>=394?388:316;
    }
    private final SoftwareBayMenu menu;
    private final Consumer<Software.Request> send;
    Component tip;
    private record Hit(int x,int y,int w,int h,Runnable action){
        boolean contains(double mx,double my){return mx>=x && my>=y && mx<x+w && my<y+h;}
    }
    private final List<Hit> hits=new ArrayList<>();
    SoftwareBayPanel(Screen screen,SoftwareBayMenu menu,int left,int top,Consumer<Software.Request> send){
        this.menu=menu;
        this.send=send;
        this.left=left;
        this.top=top;
        help=button(DesktopChrome.HELP_FROM_RIGHT,"mainframe.station.help",
                ()->openHelp(screen));
        close=button(DesktopChrome.CLOSE_FROM_RIGHT,"gui.mainframe.peripheral.close",screen::onClose);
    }

    private void openHelp(Screen parent){
        openingHelp=true;
        try{
            StationClient.openContextHelp(parent,"app.software");
        }finally{
            openingHelp=false;
        }
    }

    private Button button(int offset,String label,Runnable action){
        return Button.builder(Component.translatable(label),b->action.run())
                .bounds(left+menu.width-offset,top+DesktopChrome.TITLE_CONTROL_Y,
                        DesktopChrome.TITLE_CONTROL_WIDTH,DesktopChrome.TITLE_CONTROL_HEIGHT).build();
    }

    private void drawButton(Surface s,Button button,String sprite,int mx,int my){
        boolean hover=button.isMouseOver(mx,my);
        DesktopChrome.iconButton(s,sprite,button.getX(),button.getY(),button.getWidth(),button.getHeight(),
                hover || button.isFocused(),hover && Minecraft.getInstance().mouseHandler.isLeftPressed(),
                0xff34474a,ScreenFrame.TITLE);
    }

    void tick(){
        if(menu.ticks++%10==0)request("inspect",device());
    }
    private static final int VISIBLE_DOCKS=8;
    private boolean choosing;
    private int firstDock;
    private final List<Hit> choices=new ArrayList<>();

    boolean dismiss(){
        if(!choosing)return false;
        choosing=false;
        return true;
    }
    boolean scroll(double dy){
        if(!choosing)return false;
        int limit=Math.max(0,menu.view.devices().size()-VISIBLE_DOCKS);
        firstDock=Math.clamp(firstDock-(int)Math.signum(dy),0,limit);
        return true;
    }
    boolean click(double x,double y){
        if(dismiss()){
            for(var choice:choices)if(choice.contains(x,y)){
                choice.action.run();
                break;
            }
            return true;
        }
        if(!menu.getCarried().isEmpty())return false;
        for(var hit:hits)if(hit.contains(x,y)){
            if(hit.action!=null)hit.action.run();
            return true;
        }
        return false;
    }
    private Software.Device device(){
        if(menu.view==null || menu.view.devices().isEmpty())return null;
        for(var d:menu.view.devices())if(d.dock().equals(menu.dock))return d;
        return menu.view.devices().getFirst();
    }
    private void request(String action,Software.Device d){
        send.accept(new Software.Request(menu.containerId,action,menu.selected,d==null?"":d.dock(),d==null?"":d.id()));
    }
    private String label(String key,Object... args){return Component.translatable("software.mainframe."+key,args).getString();}
    private void control(Surface s,Font font,int x,int width,String text,String reason,Runnable action,int mx,int my){
        int y=top+menu.mainHeight-20;
        boolean active=reason.isEmpty();
        var hit=new Hit(x,y,width,16,active?action:null);
        hits.add(hit);
        boolean hot=hit.contains(mx,my);
        boolean remove=text.equals(label("remove"));
        int colour=remove?(hot?ActionTone.REMOVE.hover:ActionTone.REMOVE.normal):(hot?0xff436466:0xff34474a);
        DesktopChrome.surface(s,"raised",x,y,width,16,active?colour:0xff28393c);
        s.text(text,x+(width-font.width(text))/2,y+4,!active?0xff778b89:remove?(0xff000000|ActionTone.REMOVE.text):TEXT);
        if(hot && !active)tip=Component.literal(reason);
    }

    private void metric(Surface s,Font font,int x,int end,int start,int row,String key,String value){
        int h=menu.compact?12:19;
        int y=start+row*h;
        s.rect(x,y,end-x,h-1,FIELD);
        y+=(h-19)/2;
        s.text(label(key),x+3,y+5,MUTED);
        s.text(value,end-3-font.width(value),y+5,TEXT);
    }

    void draw(Surface s,Font font,Component title,SoftwareBayMenu menu,int mx,int my){
        hits.clear();tip=null;
        boolean narrow=menu.width<388;
        int padding=narrow?6:7;
        int x=left+padding,end=left+menu.width-padding,col=left+menu.right,split=col-(narrow?5:7);
        DesktopChrome.window(s,left,top,menu.width,menu.height,PANEL,TITLE,ACCENT);
        s.item(icon,left+4,top+3);
        s.text(title.getVisualOrderText(),left+24,top+7,TEXT);
        drawButton(s,help,"help_button",mx,my);
        drawButton(s,close,"close",mx,my);
        int footer=top+menu.mainHeight-37;
        int listTop=top+22;
        s.rect(split,listTop,1,menu.pitch*9-1,LINE);
        int playerY=top+menu.playerY;
        var inventory=Component.translatable("mainframe.station.production.inventory");
        if(!menu.compact)s.rect(x,playerY-18,end-x,1,LINE);
        s.text(inventory.getVisualOrderText(),left+menu.playerX+(162-font.width(inventory))/2,playerY-13,ACCENT);
        var view=menu.view;
        var device=device();
        if(device!=null)menu.dock=device.dock();
        if(Software.app(menu.selected)==null && !Software.all().isEmpty())menu.selected=Software.all().iterator().next().id();
        int nameX=left+27,right=split-3;
        for(int row=0;row<SoftwareBay.SIZE;row++){
            String id=Software.MODULE_ORDER.get(row);
            var app=Software.app(id);
            if(app==null)continue;
            int y=listTop+row*menu.pitch,h=menu.pitch-1,cy=y+5;
            var hit=new Hit(left+25,y,right-left-25,h,()->{menu.selected=id;menu.until=0;});
            hits.add(hit);
            boolean hot=hit.contains(mx,my);
            boolean selected=menu.selected.equals(id);
            s.rect(left+25,y,right-left-25,h,selected?0xff436466:hot?0xff34474a:FIELD);
            var lines=font.split(app.displayName(),right-13-nameX);
            for(int i=0;i<Math.min(2,lines.size());i++)
                s.text(lines.get(i),nameX,y+(lines.size()==1?5:i*9),TEXT);
            boolean installed=device!=null && device.installed().contains(app.id());
            boolean available=view!=null && view.modules().contains(app.id());
            if(installed){
                for(int k=0;k<3;k++)s.rect(right-11+k,cy+3+k,2,2,0xff8bda93);
                for(int k=0;k<5;k++)s.rect(right-8+k,cy+4-k,2,2,0xff8bda93);
            }
            if(hot)tip=Component.literal(app.displayName().getString()+"   "+label(available?"available":"missing")+(installed?"   "+label("installed"):""));
        }
        var app=Software.app(menu.selected);
        if(app!=null){
            int heading=listTop+(menu.compact?0:3);
            s.text(app.displayName().getString(),col,heading,ACCENT);
            int body=heading+(menu.compact?11:17),leading=menu.compact?10:11;
            var lines=font.split(app.displayDescription(),end-col);
            int stats=menu.compact?top+66:footer-65;
            int count=(stats-body)/leading;
            for(int i=0;i<Math.min(count,lines.size());i++)s.text(lines.get(i),col,body+i*leading,TEXT);
            if(lines.size()>count && mx>=col && mx<end && my>=heading && my<stats)tip=app.displayDescription();
            if(!menu.compact)s.text(label("usage_title"),col,stats-15,ACCENT);
            metric(s,font,col,end,stats,0,"storage",app.storage()+" MB");
            metric(s,font,col,end,stats,1,"memory",app.ram()+" MB");
            metric(s,font,col,end,stats,2,"power",app.power()+" FE/s");
        }
        for(int i=0;i<menu.slots.size();i++){
            var slot=menu.slots.get(i);
            int u=left+slot.x-1,v=top+slot.y-1;
            DesktopChrome.surface(s,"inset",u,v,18,18,FIELD);
            if(i>=SoftwareBay.SIZE)continue;
            String id=Software.MODULE_ORDER.get(i);
            if(!slot.hasItem()){
                s.sprite("software_"+id,u+1,v+1,16,16);
                s.rect(u+1,v+1,16,16,0xa918282b);
            }
            if(menu.selected.equals(id)){
                s.rect(u,v,18,1,ACCENT);
                s.rect(u,v+17,18,1,ACCENT);
                s.rect(u,v,1,18,ACCENT);
                s.rect(u+17,v,1,18,ACCENT);
            }
        }
        s.rect(x,footer,end-x,1,LINE);
        String reason=view==null?label("loading"):!view.connected()?label("offline"):device==null?label("insert"):"";
        if(device!=null){
            VisorIndicator.battery(s,x,footer+5,device.battery(),device.capacity());
            if(mx>=x && mx<x+18 && my>=footer+4 && my<footer+16)tip=VisorIndicator.charge(device.battery(),device.capacity());
            String free=label("storage_free",device.free());
            int limit=end-font.width(free);
            s.text(free,limit,footer+6,MUTED);
            String name=VisorIndicator.name(device.visorName());
            if(menu.ticks<menu.until){
                String message=label(menu.notice);
                limit-=font.width(message)+12;
                s.text(message,limit,footer+6,ACCENT);
            }
            s.text(font.plainSubstrByWidth(name,limit-x-30),x+22,footer+6,TEXT);
            if(mx>=x+20 && mx<limit && my>=footer+4 && my<footer+16)tip=Component.literal(name);
        }else s.text(reason,x,footer+6,MUTED);
        int size=menu.width==388?66:60;
        int restore=end-2*size-4,backup=restore-size-4;
        if(device!=null)selector(s,font,device,x,backup-6,mx,my);
        else choosing=false;
        boolean installed=device!=null && device.installed().contains(menu.selected);
        String unavailable=!reason.isEmpty()?reason:installed?"":app==null || !view.modules().contains(menu.selected)?
                label("missing"):device.free()<app.storage()?label("full"):"";
        control(s,font,backup,size,label("sync"),!reason.isEmpty()?reason:!view.storage()?label("storage_required"):view.canSync()?"":label("sync_space"),()->request("sync",device),mx,my);
        control(s,font,restore,size,label("restore"),!reason.isEmpty()?reason:!view.storage()?label("storage_required"):view.canRestore()?"":label("no_backup"),()->request("restore",device),mx,my);
        String action=installed?"remove":"install";
        control(s,font,end-size,size,label(action),unavailable,()->request(action,device),mx,my);
    }

    private void selector(Surface s,Font font,Software.Device selected,int x,int end,int mx,int my){
        var devices=menu.view.devices();
        boolean multiple=devices.size()>1;
        int y=top+menu.mainHeight-20;
        int width=Math.min(end-x,100);
        var button=new Hit(x,y,width,16,()->{
            firstDock=Math.max(0,devices.indexOf(selected)-VISIBLE_DOCKS+1);
            choosing=true;
        });
        boolean hot=button.contains(mx,my);
        if(multiple){
            hits.add(button);
            DesktopChrome.surface(s,"raised",x,y,width,16,hot||choosing?0xff436466:0xff34474a);
            for(int i=0;i<3;i++)s.rect(x+width-10+i,y+6+i,6-2*i,1,ACCENT);
        }else choosing=false;
        int available=multiple?width-17:width;
        String name=font.plainSubstrByWidth(selected.name(),available);
        s.text(name,x+(multiple?4:0),y+4,TEXT);
        if(hot){
            String full=selected.name()+"   "+selected.position();
            tip=Component.literal(hot && multiple?label("switch_dock")+" · "+full:full);
        }
        if(!choosing)return;
        choices.clear();
        tip=null;
        int count=Math.min(VISIBLE_DOCKS,devices.size());
        firstDock=Math.min(firstDock,devices.size()-count);
        // Leave the native item slots clear, including the compact inventory.
        boolean below=!menu.compact && x+width<left+menu.playerX && y+22+count*15<=top+menu.height;
        int leftEdge=below?x+2:left+25,w=below?width-4:menu.right-32;
        int start=below?y+18:y-2-count*15;
        DesktopChrome.surface(s,"raised",leftEdge-2,start-2,w+4,count*15+4,PANEL);
        for(int i=0;i<count;i++){
            var dock=devices.get(firstDock+i);
            int row=start+15*i;
            var option=new Hit(leftEdge,row,w,15,()->{
                menu.dock=dock.dock();
                menu.until=0;
                request("select",dock);
            });
            choices.add(option);
            boolean hover=option.contains(mx,my);
            s.rect(leftEdge,row,w,15,hover?0xff436466:dock==selected?0xff34474a:FIELD);
            s.text(font.plainSubstrByWidth(dock.name(),w-10),leftEdge+4,row+4,dock==selected?ACCENT:TEXT);
            if(hover)tip=Component.literal(dock.name()+"   "+dock.position());
        }
        if(count<devices.size()){
            int track=count*15,thumb=Math.max(8,track*count/devices.size());
            s.rect(leftEdge+w-3,start+(track-thumb)*firstDock/(devices.size()-count),2,thumb,ACCENT);
        }
    }
}
