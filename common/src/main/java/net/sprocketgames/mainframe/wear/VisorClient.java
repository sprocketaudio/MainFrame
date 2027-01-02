package net.sprocketgames.mainframe.wear;

import java.util.*;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import net.sprocketgames.mainframe.terminal.StationClient;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.sprocketgames.mainframe.cartography.MapClient;
import net.sprocketgames.mainframe.software.Software;
import net.sprocketgames.mainframe.terminal.StationPlatform;

public final class VisorClient {
    static final Map<Integer,Integer> tiers=new HashMap<>();
    static FieldNotes.View device;
    static OrderPins.Panel order;
    static int orderUntil;
    static List<FieldNotes.Note> notes=List.of();
    static String diagnostic="",destination="";
    static BlockPos target,fault;
    static int faultUntil;
    static String dimension="";
    static float partial;
    static FieldNotes.Note selection;
    static List<FieldNotes.Note> markers=List.of();
    public static int routeTint(){return FieldNotes.COLOURS[device==null?3:device.routeColour()];}
    public static int trailTint(){return FieldNotes.COLOURS[device==null?0:device.trailColour()];}
    public static boolean enabled(String key){return device!=null && !device.off().contains(key);}
    static boolean visible(FieldNotes.Note note){
        return note==null || !FieldNotes.landmark(note) || enabled(FieldNotes.marker(note))
                && enabled(note.type().equals("death")?"deaths":"waypoints");
    }
    static String icon(FieldNotes.Note note){
        if(note==null)return "flag";
        if(note.type().equals("death"))return "skull";
        return FieldNotes.ICONS.contains(note.description())?note.description():"flag";
    }
    static int colourIndex(FieldNotes.Note note){
        if(note==null || !FieldNotes.landmark(note))return 0;
        if(note.type().equals("death") && note.description().isEmpty())return 4;
        return Math.clamp(note.count(),0,FieldNotes.COLOURS.length-1);
    }
    static int colour(FieldNotes.Note note){return FieldNotes.COLOURS[colourIndex(note)];}
    static String waypointName(FieldNotes.Note note){
        return note.type().equals("death") && note.title().equals("Death")?tr("death"):note.title();
    }
    static void select(FieldNotes.Note note){
        target(BlockPos.of(note.pos()),waypointName(note));
        selection=note;
    }
    static void cancelNavigation(){
        MapClient.cancelRoute();
        selection=null;target=null;destination="";dimension="";
    }
    static void quickWaypoint(){
        if(device!=null && device.running().contains("navigation"))NativeDisplay.request("mark",device.device()+"::flag:0:");
    }
    static final int WHITE=0xffdce5df,MINT=0xff91d9cb,MUTED=0xffafc4c3,EDGE=0xff182328;
    interface Paint extends DesktopChrome.Surface {
        @Override default void rect(int x,int y,int w,int h,int c){box(x,y,w,h,c);}
        void visor(int x,int y);
        void item(net.minecraft.world.item.ItemStack stack,int x,int y);
        void itemTip(net.minecraft.world.item.ItemStack stack,int x,int y);
        void tip(String text,int x,int y);
        void box(int x,int y,int w,int h,int colour);
        void label(int x,int y,String text,int colour);
        default void shadow(int x,int y,String text,int colour){label(x,y,text,colour);}
        void scaledShadow(int x,int y,String text,int colour,float scale);
        void compactCoordinates(int x,int y,int width,String[] numbers);
    }
    public static void install(IEventBus bus){
        NativeDisplay.register(bus);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e)->{
            Overlay.clear();MapClient.resetDevice();tiers.clear();device=null;order=null;target=null;selection=null;markers=List.of();diagnostic="";notes=List.of();
        });
    }
    public static void target(BlockPos pos,String name){
        MapClient.cancelRoute();
        routeTarget(pos,name);
    }
    public static void routeTarget(BlockPos pos,String name){
        selection=null;target=pos;destination=name;
        dimension=StationPlatform.clientDimension(Minecraft.getInstance().level);
    }
    public static boolean running(String id){return device!=null && device.running().contains(id);}
    public static boolean chargedVisor(){return device!=null && device.battery()>0;}
    public record OrderTarget(BlockPos pos,boolean located){}
    public static List<OrderTarget> orderTargets(){
        var mc=Minecraft.getInstance();
        if(order==null || !chargedVisor() || mc.player==null || mc.level==null || mc.player.tickCount>=orderUntil
                || !StationPlatform.clientDimension(mc.level).equals(order.dimension()))return List.of();
        var targets=new ArrayList<OrderTarget>();
        var located=enabled("pinned_order")?order.located():null;
        if(enabled("order_machines"))for(long packed:order.required()){
            if(located==null || packed!=located.pos())targets.add(new OrderTarget(BlockPos.of(packed),false));
        }
        if(located!=null)targets.add(new OrderTarget(BlockPos.of(located.pos()),true));
        return targets;
    }
    public static boolean hud(String id){return running(id) && !device.hidden().contains(id);}
    static void receive(WearPacket packet){
        switch(packet.op()){
            case "#wear"->{
                String[] data=packet.value().split(",");
                int id=Integer.parseInt(data[0]),tier=Integer.parseInt(data[1]);
                if(tier==0)tiers.remove(id);else tiers.put(id,tier);
            }
            case "#structure"->Overlay.receive(FieldNotes.JSON.fromJson(packet.value(),StructuralScan.Snapshot.class));
            case "#held_order"->{
                if(Minecraft.getInstance().screen instanceof Panel panel && panel.quickHand!=null)
                    panel.heldOrders=List.of(FieldNotes.JSON.fromJson(packet.value(),OrderPins.Summary[].class));
            }
            case "#view"->{
                var before=device;
                device=FieldNotes.JSON.fromJson(packet.value(),FieldNotes.View.class);
                if(!hud(StructuralScan.APP) || device.battery()<=0)Overlay.clearStructure();
                if(before==null || !device.device().equals(before.device())){
                    if(before!=null && Minecraft.getInstance().screen instanceof Panel)Minecraft.getInstance().setScreen(null);
                    MapClient.resetDevice();order=null;markers=List.of();selection=null;fault=null;Overlay.clear();
                    notes=List.of();target=null;diagnostic="";
                }
                if(selection!=null && FieldNotes.landmark(selection) && (!device.apps().contains("navigation") || !visible(selection)))
                    cancelNavigation();
                if(device.tier()==0){
                    device=null;target=null;diagnostic="";notes=List.of();
                    if(Minecraft.getInstance().screen instanceof Panel)Minecraft.getInstance().setScreen(null);
                }
            }
            case "#fault"->{
                fault=BlockPos.of(Long.parseLong(packet.value()));
                var viewer=Minecraft.getInstance().player;
                if(viewer!=null)faultUntil=viewer.tickCount+12;
            }
            case "#order_alive"->{
                var player=Minecraft.getInstance().player;
                if(player!=null && order!=null)orderUntil=player.tickCount+60;
            }
            case "#order"->{
                var player=Minecraft.getInstance().player;
                order=player==null || packet.value().isEmpty()?null:FieldNotes.JSON.fromJson(packet.value(),OrderPins.Panel.class);
                orderUntil=player==null?0:player.tickCount+60;
            }
            case "#inspect"->diagnostic=packet.value();
            case "#profile"->Overlay.profile(packet.value());
            case "#markers"->{
                markers=List.of(FieldNotes.JSON.fromJson(packet.value(),FieldNotes.Note[].class));
                if(selection!=null && FieldNotes.landmark(selection)){
                    String key=FieldNotes.marker(selection);
                    selection=markers.stream().filter(n->FieldNotes.marker(n).equals(key)).findFirst().orElse(null);
                    if(selection==null || !visible(selection))cancelNavigation();
                    else destination=waypointName(selection);
                }
            }
            case "#waypoint_full"->{
                var mc=Minecraft.getInstance();
                if(mc.screen instanceof Panel panel)panel.full=true;
                else if(mc.player!=null)mc.gui.setOverlayMessage(Component.literal(tr("waypoint_full")),false);
            }
            case "#threat"->ThreatHud.receive(packet.value());
            case "#more_threats"->{
                var all=new ArrayList<>(notes);
                all.addAll(List.of(FieldNotes.JSON.fromJson(packet.value(),FieldNotes.Note[].class)));
                notes=List.copyOf(all);
            }
            case "#notes"->notes=List.of(FieldNotes.JSON.fromJson(packet.value(),FieldNotes.Note[].class));
        }
    }
    static void hud(Paint paint){
        var mc=Minecraft.getInstance();
        if(device==null || mc.player==null || mc.level==null || mc.screen!=null || mc.options.hideGui)return;
        int width=mc.getWindow().getGuiScaledWidth(),height=mc.getWindow().getGuiScaledHeight();
        // A minimised or resizing game window can briefly report a 1 x 1 framebuffer.
        if(width<240 || height<160)return;
        Overlay.draw(paint,mc,width,height);
    }
    static String tr(String id){return Component.translatable("mainframe.visor."+id).getString();}
    static abstract class Panel extends Screen {
        private final List<Button> buttons=new ArrayList<>();
        private record Button(int x,int y,int width,int height,Runnable action){
            Button(int x,int y,int width,Runnable action){this(x,y,width,15,action);}
            boolean contains(double mx,double my){return mx>=x && mx<x+width && my>=y && my<y+height;}
        }
        String hoverTip;
        Threats.Profile profile;
        int listOffset;
        void recordRow(int x,int y,int width,FieldNotes.Note note){
            buttons.add(new Button(x,y,width,25,()->{
                profile=FieldNotes.JSON.fromJson(note.description(),Threats.Profile.class);
                listOffset=offset;
                offset=0;
                search.setVisible(false);
                setFocused(null);
                buttons.clear();
            }));
        }
        Font font(){return font;}
        void hint(int mx,int my,String key,Object... args){
            if(buttons.getLast().contains(mx,my))
                hoverTip=Component.translatable("mainframe.visor."+key,args).getString();
        }
        void checkbox(Paint g,int x,int y,int width,boolean checked,Runnable action,int mx,int my){
            var hit=new Button(x,y,width,14,action);
            buttons.add(hit);
            g.sprite("checkbox_"+(checked?"on_":"off_")+(hit.contains(mx,my)?"hover":"idle"),x+3,y+2,10,10);
        }
        private boolean pinned(){return OrderPins.APP.equals(preferences) && order!=null;}
        private int settingRows(){
            int rows=pinned()?1:0;
            for(var section:FieldNotes.SECTIONS.get(preferences))rows+=1+section.keys().size();
            return rows;
        }
        private static final int APP_SPACE=73, SETTINGS_SPACE=55;
        private int settingHeight(){return Math.clamp((height-8-SETTINGS_SPACE)/settingRows(),pinned()?15:14,17);}

        EditBox search,rename;
        net.minecraft.world.InteractionHand quickHand;
        private List<OrderPins.Summary> heldOrders=List.of();
        private boolean orderDropdown;
        private int menuTicks;
        @Override public void tick(){
            super.tick();
            if(quickHand!=null && ++menuTicks%20==0)NativeDisplay.request("held_order_pref",heldHand()+":status");
        }
        private String heldHand(){return quickHand==net.minecraft.world.InteractionHand.MAIN_HAND?"main":"off";}
        private String editing;
        String page="apps",preferences;
        EditBox waypointName;
        String waypointIcon;
        int waypointColour;
        private FieldNotes.Note original;
        private boolean deleting,full,dragging;
        private record ScrollTrack(int x,int y,int height,int thumb,int travel){
            boolean contains(double mx,double my){return mx>=x && mx<x+7 && my>=y && my<y+height;}
        }
        private ScrollTrack track;
        private double grab;
        int offset,limit,appOffset;
        Panel(){super(Component.translatable("item.mainframe.optical_visor"));}
        @Override public boolean isPauseScreen(){return false;}
        private static final int WIDTH=312;
        int left(){return (width-WIDTH)/2;}
        private int panelHeight(){
            int rows=device==null?1:Math.clamp(device.apps().size(),1,9);
            int target=preferences!=null?SETTINGS_SPACE+settingHeight()*settingRows():
                    page.equals("apps")?APP_SPACE+20*rows:page.equals("editor")?193:240;
            return Math.min(height-8,target);
        }
        int top(){return (height-panelHeight())/2;}
        @Override protected void init(){
            if(quickHand!=null)NativeDisplay.request("held_order_pref",heldHand()+":status");
            String draft=editing==null?"":rename.getValue();
            rename=addRenderableWidget(new EditBox(font,left()+22,top()+2,212,16,Component.translatable("mainframe.station.rename")));
            rename.setMaxLength(Visors.NAME_LIMIT);
            rename.setValue(draft);
            rename.setVisible(editing!=null);
            String query=search==null?"":search.getValue();
            search=addRenderableWidget(new EditBox(font,left()+9,top()+52,230,15,Component.literal(tr("search"))));
            search.setMaxLength(42);
            searchHint();
            search.setValue(query);
            search.setResponder(value->offset=0);
            search.setVisible(profile==null && !page.equals("apps") && !page.equals("editor"));
            String value=waypointName==null?"":waypointName.getValue();
            waypointName=addRenderableWidget(new EditBox(font,left()+71,top()+49,233,16,Component.literal(tr("name"))));
            waypointName.setMaxLength(FieldNotes.NAME_LIMIT);
            waypointName.setValue(value);
            waypointName.setHint(Component.translatable("mainframe.visor.name_hint").withStyle(ChatFormatting.GRAY));
            waypointName.setVisible(page.equals("editor") && !deleting);
        }
        private void searchHint(){
            search.setHint(Component.translatable(page.equals("navigation") || page.equals("editor")
                    ?"mainframe.visor.search_waypoints":"mainframe.visor.search").withStyle(ChatFormatting.GRAY));
        }
        void page(String name){
            if(page.equals("apps"))appOffset=offset;
            track=null;dragging=false;
            profile=null;page=name;offset=0;search.setValue("");search.setVisible(!name.equals("apps"));
            searchHint();
            if(name.equals("apps"))offset=appOffset;
            setFocused(null);
            buttons.clear();
            if(!name.equals("apps") && !name.equals("navigation")){
                notes=List.of();
                NativeDisplay.request(page.equals(Profiles.APP)?"profiles":"notes","");
            }
        }
        void button(Paint g,int x,int y,int width,String title,boolean selected,Runnable action,int mx,int my){
            button(g,x,y,width,title,selected,action,mx,my,false);
        }
        void button(Paint g,int x,int y,int width,String title,boolean selected,Runnable action,int mx,int my,boolean remove){
            boolean hot=mx>=x && mx<x+width && my>=y && my<y+15;
            int colour=remove?0xff795842:hot?0xff46676a:selected?ScreenFrame.TITLE:0xff34474a;
            boolean down=hot && minecraft.mouseHandler.isLeftPressed();
            DesktopChrome.surface(g,down?"inset":"raised",x,y,width,15,colour);
            g.label(x+(width-font.width(title))/2,y+4,title,selected?MINT:ScreenFrame.TEXT);
            buttons.add(new Button(x,y,width,action));
        }
        void iconButton(Paint g,int x,int y,int w,String key,int tint,Runnable action,int mx,int my){
            var hit=new Button(x,y,w,action);
            buttons.add(hit);
            boolean hot=hit.contains(mx,my);
            DesktopChrome.surface(g,hot && minecraft.mouseHandler.isLeftPressed()?"inset":"raised",x,y,w,15,hot?ScreenFrame.TITLE:0xff34474a);
            if(key.equals("rename"))DesktopChrome.icon(g,key,x,y,w,15);
            else VisorArt.icon(g,key,x+(w-11)/2,y+2,tint);
        }
        void scrollbar(Paint g,int right,int y,int h,int rows,int total,int mx,int my){
            limit=Math.max(0,total-rows);
            offset=Math.min(offset,limit);
            if(limit==0){dragging=false;return;}
            int thumb=Math.max(10,h*rows/total),travel=Math.max(1,h-thumb);
            int top=y+travel*offset/limit;
            track=new ScrollTrack(right-7,y,h,thumb,travel);
            DesktopChrome.surface(g,"inset",right-6,y,6,h,ScreenFrame.FIELD);
            DesktopChrome.surface(g,"raised",right-6,top,6,thumb,dragging || track.contains(mx,my)?MINT:0xff648783);
        }
        @Override public boolean mouseScrolled(double x,double y,double sx,double sy){
            if(quickHand!=null && !orderDropdown)return true;
            if(!page.equals("editor"))offset=Math.clamp(offset-(int)Math.signum(sy),0,limit);
            return true;
        }
        boolean dragScroll(double y){
            if(!dragging || track==null)return false;
            offset=Math.clamp(Math.round((y-track.y-grab)*limit/track.travel),0,limit);
            return true;
        }
        boolean releaseScroll(){
            boolean captured=dragging;
            dragging=false;
            return captured;
        }
        boolean click(double x,double y,int mouseButton){
            if(mouseButton==0 && track!=null && track.contains(x,y)){
                int top=track.y+track.travel*offset/limit;
                dragging=true;
                if(y>=top && y<top+track.thumb){
                    grab=y-top;
                    return true;
                }
                grab=track.thumb/2.0;
                return dragScroll(y);
            }
            for(var button:buttons)if(button.contains(x,y)){
                button.action.run();return true;
            }
            if(orderDropdown){
                closeOrderDropdown();
                return true;
            }
            return false;
        }
        private void titleControl(Paint g,int x,int y,String icon,int mx,int my,Runnable action){
            boolean hot=mx>=x && mx<x+14 && my>=y && my<y+12;
            DesktopChrome.iconButton(g,icon,x,y,14,12,hot,hot && minecraft.mouseHandler.isLeftPressed(),0xff34474a,ScreenFrame.TITLE);
            buttons.add(new Button(x,y,14,action));
        }
        private void toggleRename(){
            if(editing!=null){renameKey(257);return;}
            editing=device.device();
            rename.setValue(device.name());
            rename.setHint(Component.literal(VisorIndicator.name("")));
            rename.setVisible(true);
            setFocused(rename);
            rename.moveCursorTo(rename.getValue().length(),false);
            rename.setHighlightPos(0);
        }
        boolean renameKey(int key){
            if(key==256 && orderDropdown){
                closeOrderDropdown();
                return true;
            }
            if(key!=256 && key!=257 && key!=335)return false;
            if(editing==null && page.equals("editor")){
                if(key==256)leaveEditor();
                else if(!deleting)saveWaypoint();
                return true;
            }
            if(editing==null)return false;
            if(key!=256 && device!=null && editing.equals(device.device()))
                NativeDisplay.request("rename",editing+":"+rename.getValue().strip());
            editing=null;
            rename.setVisible(false);
            setFocused(null);
            return true;
        }
        private void meter(Paint g,int x,int y,String name,int used,int total){
            String value=used+" / "+total+" MB";
            g.label(x,y,name,MINT);
            g.label(x+143-font.width(value),y,value,WHITE);
            DesktopChrome.progress(g,x,y+11,143,3,(double)used/total,ScreenFrame.ACCENT);
        }
        private void palette(Paint g,int right,int y,int mx,int my,String key,int selectedIndex){
            for(int i=0;i<FieldNotes.COLOURS.length;i++){
                int left=right-16*(FieldNotes.COLOURS.length-i)+2;
                int index=i;
                var hit=new Button(left,y,14,14,()->NativeDisplay.request(key,Integer.toString(index)));
                buttons.add(hit);
                boolean selected=selectedIndex==i;
                g.box(left,y,14,14,selected?WHITE:hit.contains(mx,my)?MINT:ScreenFrame.LINE);
                g.box(left+1,y+1,12,12,EDGE);
                g.box(left+3,y+3,8,8,FieldNotes.COLOURS[i]);
                hint(mx,my,"tip."+key,tr("colour."+i));
            }
        }
        private void settings(Paint g,int x,int y,int mx,int my){
            var app=Software.app(preferences);
            if(app!=null)g.sprite("software_"+preferences,x+8,y+24,16,16);
            g.label(x+(app==null?8:29),y+28,app==null?preferences:app.displayName().getString(),ScreenFrame.TEXT);
            g.box(x+8,y+42,WIDTH-16,1,ScreenFrame.LINE);
            button(g,x+248,y+24,56,tr("back"),false,()->{preferences=null;offset=appOffset;},mx,my);
            int pitch=settingHeight(),rows=Math.max(1,(panelHeight()-SETTINGS_SPACE)/pitch);
            limit=Math.max(0,settingRows()-rows);offset=Math.min(offset,limit);
            if(limit>0){
                int track=rows*pitch,thumb=Math.max(8,track*rows/settingRows());
                g.box(x+306,y+48,2,track,EDGE);
                g.box(x+306,y+48+(track-thumb)*offset/limit,2,thumb,MINT);
            }
            int right=x+WIDTH-8;
            int row=-offset;
            for(var section:FieldNotes.SECTIONS.get(preferences)){
                if(row>=0 && row<rows)g.label(x+8,y+52+row*pitch,tr("section."+section.name()),MINT);
                row++;
                for(String option:section.keys()){
                    int index=row++;
                    if(index<0 || index>=rows)continue;
                    int yy=y+48+index*pitch;
                    boolean value=enabled(option);
                    Runnable change=()->NativeDisplay.request("preference",option);
                    boolean scope=option.equals("all_networks");
                    if(scope || option.equals("order_right")){
                        g.label(x+15,yy+4,tr(option),WHITE);
                        String a=tr(scope?"nearest":"left"),b=tr(scope?"all":"right");
                        int start=right-Math.max(42,font.width(a)+10)-3-Math.max(42,font.width(b)+10);
                        for(int i=0;i<2;i++){
                            String name=i==0?a:b;
                            boolean selected=value==(i==1);
                            int width=Math.max(42,font.width(name)+10);
                            button(g,start,yy,width,name,selected,selected?()->{}:change,mx,my);
                            start+=width+3;
                        }
                        if(mx>=x+12 && mx<right && my>=yy && my<yy+15)hoverTip=tr("tip."+option);
                    }else{
                        String label=tr(option);
                        checkbox(g,x+12,yy,Math.min(232,22+font.width(label)),value,change,mx,my);
                        g.label(x+31,yy+4,label,WHITE);
                        hint(mx,my,"tip."+option);
                        switch(option){
                            case "breadcrumbs"->palette(g,right,yy,mx,my,"trail_colour",device.trailColour());
                            case "route_guidance"->palette(g,right,yy,mx,my,"route_colour",device.routeColour());
                            case "path"->palette(g,right,yy,mx,my,"trajectory_colour",device.trajectoryColour());
                        }
                    }
                }
                if(section.name().equals("orders") && pinned()){
                    if(row>=0 && row<rows){
                        int yy=y+48+row*pitch;
                        String target=order.product().isEmpty() || minecraft.player==null || minecraft.player.tickCount>=orderUntil?tr("pinned_order"):net.sprocketgames.mainframe.manufacturing.MaterialRouteText.item(order.product()).getString();
                        g.label(x+15,yy+4,font.plainSubstrByWidth(target,right-56-x-22),MINT);
                        button(g,right-56,yy,56,tr("unpin"),false,()->NativeDisplay.request("unpin",""),mx,my,true);
                        hint(mx,my,"tip.unpin");
                    }
                    row++;
                }
            }
        }
        void field(Paint g,EditBox box,int x,int y,int width){
            DesktopChrome.surface(g,"inset",x,y,width,15,ScreenFrame.FIELD);
            if(box.isFocused())g.box(x+1,y+13,width-2,1,ScreenFrame.ACCENT);
            box.setBordered(false);
            box.setX(x+4);box.setY(y+4);
            box.setWidth(width-8);box.setHeight(10);
        }
        private void disabled(Paint g,int x,int y,int w,String text,String reason,int mx,int my){
            DesktopChrome.surface(g,"inset",x,y,w,15,0xff28393c);
            g.label(x+(w-font.width(text))/2,y+4,text,ScreenFrame.MUTED);
            if(mx>=x && mx<x+w && my>=y && my<y+15)hoverTip=tr(reason);
        }
        private void waypoints(Paint g,int x,int y,int bottom,int mx,int my){
            g.sprite("software_navigation",x+8,y+24,16,16);
            g.label(x+29,y+28,tr("waypoints"),MINT);
            if(target!=null){
                button(g,x+138,y+24,106,tr("cancel_navigation"),false,VisorClient::cancelNavigation,mx,my,true);
                hint(mx,my,"cancel_tip",destination);
            }
            button(g,x+248,y+24,56,tr("back"),false,()->page("apps"),mx,my);
            g.box(x+8,y+42,296,1,ScreenFrame.LINE);
            field(g,search,x+8,y+48,198);
            if(device.running().contains("navigation")){
                button(g,x+210,y+48,94,"",false,()->editWaypoint(null),mx,my);
                g.label(x+227,y+52,tr("add_waypoint"),ScreenFrame.TEXT);
                VisorArt.icon(g,"plus",x+214,y+50,MINT);
                hint(mx,my,"add_tip");
            }else disabled(g,x+210,y+48,94,tr("add_waypoint"),"enable_navigation",mx,my);
            if(full){
                g.label(x+8,y+70,tr("waypoint_full"),VisorArt.GOLD);
                y+=15;
            }
            String query=search.getValue().strip().toLowerCase(Locale.ROOT);
            var filtered=query.isEmpty()?markers:markers.stream().filter(n->(waypointName(n)+" "+VisorArt.dimension(n.dimension())
                    +" "+BlockPos.of(n.pos()).toShortString()).toLowerCase(Locale.ROOT).contains(query)).toList();
            int rows=Math.max(1,(bottom-y-68)/27);
            scrollbar(g,x+304,y+68,rows*27-1,rows,filtered.size(),mx,my);
            if(filtered.isEmpty())g.label(x+8,y+74,tr(query.isEmpty()?"no_waypoints":"no_matches"),MUTED);
            int right=x+304-(limit>0?9:0);
            String here=StationPlatform.clientDimension(minecraft.level);
            for(int i=offset;i<Math.min(offset+rows,filtered.size());i++){
                var note=filtered.get(i);
                int yy=y+68+(i-offset)*27;
                boolean local=note.dimension().equals(here),active=note.equals(selection);
                boolean death=note.type().equals("death");
                var pos=BlockPos.of(note.pos());
                int tint=colour(note);
                String name=waypointName(note);
                if(death && !name.equals(tr("death")))name=tr("death")+"  "+name;
                String dim=VisorArt.dimension(note.dimension()),coords=pos.toShortString();
                String distance=local?Math.round(Math.sqrt(pos.distSqr(minecraft.player.blockPosition())))+" m":"";
                g.box(x+8,yy,right-x-8,26,active?0xff234453:i%2==0?0xff1a292d:0xff1e2e32);
                if(active)g.box(x+8,yy,2,26,VisorArt.SKY);
                VisorArt.icon(g,icon(note),x+13,yy+7,tint);
                int edge=right-96;
                String shownName=VisorArt.fit(name,edge-x-33-font.width(distance));
                String shownDim=VisorArt.fit(dim,edge-x-35-font.width(coords));
                g.label(x+29,yy+4,shownName,death?tint:WHITE);
                g.label(edge-font.width(distance),yy+4,distance,VisorArt.SKY);
                g.label(x+29,yy+15,shownDim,MUTED);
                g.label(edge-font.width(coords),yy+15,coords,MUTED);
                if(mx>=x+8 && mx<edge && my>=yy && my<yy+26 && (!shownName.equals(name) || !shownDim.equals(dim)))
                    hoverTip=name+"   "+dim+"   "+coords;
                String key=FieldNotes.marker(note);
                checkbox(g,right-93,yy+6,16,enabled(key),()->NativeDisplay.request("preference",key),mx,my);
                hint(mx,my,"tip.marker");
                if(active)button(g,right-74,yy+5,51,tr("stop"),true,VisorClient::cancelNavigation,mx,my,true);
                else if(!local)disabled(g,right-74,yy+5,51,tr("navigate"),"other_dimension",mx,my);
                else if(!hud("navigation") || !enabled("route_guidance") || !visible(note))
                    disabled(g,right-74,yy+5,51,tr("navigate"),"enable_guidance",mx,my);
                else{
                    button(g,right-74,yy+5,51,tr("navigate"),false,()->{select(note);onClose();},mx,my);
                    hint(mx,my,"tip.guide");
                }
                iconButton(g,right-20,yy+5,18,"rename",MINT,()->editWaypoint(note),mx,my);
                hint(mx,my,"edit_waypoint");
            }
        }
        void editWaypoint(FieldNotes.Note note){
            if(editing!=null)renameKey(256);
            original=note;
            waypointIcon=icon(note);
            waypointColour=colourIndex(note);
            full=false;deleting=false;page="editor";
            search.setVisible(false);
            waypointName.setY(top()+49);
            waypointName.setValue(note==null?"":waypointName(note));
            waypointName.setVisible(true);
            setFocused(waypointName);
            waypointName.moveCursorTo(waypointName.getValue().length(),false);
            waypointName.setHighlightPos(0);
            buttons.clear();
        }
        private void leaveEditor(){
            buttons.clear();
            if(deleting){
                deleting=false;waypointName.setVisible(true);
                setFocused(waypointName);
                return;
            }
            page="navigation";
            waypointName.setVisible(false);
            search.setVisible(true);
            setFocused(null);
            original=null;
        }
        void saveWaypoint(){
            String name=waypointName.getValue().strip();
            if(name.isEmpty() || device==null || original==null && !device.running().contains("navigation"))return;
            String key=original==null?"":FieldNotes.marker(original);
            NativeDisplay.request("mark",device.device()+":"+key+":"+waypointIcon+":"+waypointColour+":"+name);
            if(original==null){search.setValue("");offset=0;}
            leaveEditor();
        }
        private void deleteWaypoint(){
            if(!deleting){
                deleting=true;waypointName.setVisible(false);setFocused(null);buttons.clear();
                return;
            }
            NativeDisplay.request("delete_mark",device.device()+":"+FieldNotes.marker(original)+":::");
            deleting=false;full=false;
            leaveEditor();
        }
        private void editor(Paint g,int x,int y,int mx,int my){
            boolean death=original!=null && original.type().equals("death");
            String heading=deleting?"confirm_waypoint":original==null?"add_waypoint":death?"edit_death":"edit_waypoint";
            g.label(x+8,y+28,tr(heading),deleting?VisorArt.DANGER:MINT);
            button(g,x+248,y+24,56,tr("back"),false,this::leaveEditor,mx,my);
            g.box(x+8,y+42,296,1,ScreenFrame.LINE);
            BlockPos pos=original==null?minecraft.player.blockPosition():BlockPos.of(original.pos());
            String dim=VisorArt.dimension(original==null?StationPlatform.clientDimension(minecraft.level):original.dimension());
            g.label(x+8,y+76,tr("position"),MUTED);
            g.label(x+71,y+76,VisorArt.fit(dim+"   "+pos.toShortString(),233),WHITE);
            if(deleting){
                VisorArt.icon(g,icon(original),x+8,y+52,colour(original));
                g.label(x+24,y+54,VisorArt.fit(waypointName(original),280),WHITE);
                g.label(x+8,y+103,tr("delete_warning"),VisorArt.GOLD);
                button(g,x+8,y+164,58,tr("cancel"),false,this::leaveEditor,mx,my);
            }else{
                field(g,waypointName,x+71,y+49,233);
                g.label(x+8,y+53,tr("name"),MUTED);
                g.label(x+8,y+105,tr("icon"),MUTED);
                g.label(x+8,y+133,tr("colour"),MUTED);
                for(int i=0;i<FieldNotes.ICONS.size();i++){
                    String key=FieldNotes.ICONS.get(i);
                    if(death && !key.equals("skull"))continue;
                    int xx=death?x+71:x+71+i*28;
                    choice(g,xx,y+99,key.equals(waypointIcon),()->waypointIcon=key,mx,my);
                    VisorArt.icon(g,key,xx+6,y+104,FieldNotes.COLOURS[waypointColour]);
                    hint(mx,my,"icon."+key);
                }
                if(death)g.label(x+102,y+105,tr("death_icon"),MUTED);
                for(int i=0;i<FieldNotes.COLOURS.length;i++){
                    int n=i,xx=x+71+i*28;
                    choice(g,xx,y+127,i==waypointColour,()->waypointColour=n,mx,my);
                    g.box(xx+5,y+132,14,10,FieldNotes.COLOURS[i]);
                    hint(mx,my,"colour."+i);
                }
                if(waypointName.getValue().isBlank())disabled(g,x+8,y+164,58,tr("save"),"name_hint",mx,my);
                else if(original==null && !device.running().contains("navigation"))disabled(g,x+8,y+164,58,tr("save"),"enable_navigation",mx,my);
                else button(g,x+8,y+164,58,tr("save"),true,this::saveWaypoint,mx,my);
            }
            g.box(x+8,y+156,296,1,ScreenFrame.LINE);
            if(original!=null){
                var delete=new Button(x+239,y+164,65,this::deleteWaypoint);
                buttons.add(delete);
                boolean hot=delete.contains(mx,my);
                DesktopChrome.surface(g,hot && minecraft.mouseHandler.isLeftPressed()?"inset":"raised",x+239,y+164,65,15,hot?0xff985045:0xff793b35);
                VisorArt.icon(g,"trash",x+245,y+166,WHITE);
                g.label(x+261,y+168,tr("delete"),ScreenFrame.TEXT);
            }
        }
        private void choice(Paint g,int x,int y,boolean chosen,Runnable action,int mx,int my){
            var hit=new Button(x,y,24,21,action);
            buttons.add(hit);
            boolean hot=hit.contains(mx,my);
            DesktopChrome.surface(g,chosen || hot && minecraft.mouseHandler.isLeftPressed()?"inset":"raised",x,y,24,21,
                    hot?0xff46676a:chosen?ScreenFrame.TITLE:0xff34474a);
            if(chosen)g.box(x+4,y+17,16,2,MINT);
        }
        void draw(Paint g,int mx,int my){
            hoverTip=null;
            buttons.clear();track=null;
            if(quickHand!=null){
                drawQuickMenu(g,mx,my);
                return;
            }
            if(device==null)return;
            int x=left(),y=top(),bottom=y+panelHeight()-6;
            DesktopChrome.window(g,x,y,WIDTH,panelHeight(),ScreenFrame.PANEL,ScreenFrame.TITLE,ScreenFrame.ACCENT);
            g.visor(x+4,y+2);
            if(editing!=null && !editing.equals(device.device()))renameKey(256);
            int pencilX=x+WIDTH-DesktopChrome.HELP_FROM_RIGHT-17;
            int batteryX=pencilX-23;
            String name=VisorIndicator.name(device.name());
            if(editing==null)g.label(x+24,y+6,font.plainSubstrByWidth(name,batteryX-x-30),ScreenFrame.TEXT);
            rename.setY(y+2);
            int capacity=Visors.BATTERY;
            VisorIndicator.battery(g,batteryX,y+5,device.battery(),capacity);
            if(mx>=batteryX-2 && mx<batteryX+19 && my>=y+3 && my<y+17)
                g.tip(VisorIndicator.charge(device.battery(),capacity).getString(),mx,my);
            titleControl(g,pencilX,y+4,editing==null?"rename":"batch_confirm",mx,my,this::toggleRename);
            if(mx>=pencilX && mx<pencilX+14 && my>=y+4 && my<y+16)
                g.tip(Component.translatable(editing==null?"mainframe.station.rename":"mainframe.station.apply").getString(),mx,my);
            titleControl(g,x+WIDTH-DesktopChrome.HELP_FROM_RIGHT,y+4,"help_button",mx,my,()->StationClient.openContextHelp(this,"app.visor"));
            titleControl(g,x+WIDTH-DesktopChrome.CLOSE_FROM_RIGHT,y+4,"close",mx,my,this::onClose);
            if(preferences!=null || !page.equals("apps")){
                if(preferences!=null)settings(g,x,y,mx,my);
                else if(page.equals("navigation"))waypoints(g,x,y,bottom,mx,my);
                else if(page.equals("editor"))editor(g,x,y,mx,my);
                else Records.draw(this,g,x,y,bottom,mx,my);
                if(hoverTip!=null)g.tip(hoverTip,mx,my);
                return;
            }
            meter(g,x+8,y+25,tr("ram"),Visors.usage(device.running(),true),Visors.RAM);
            meter(g,x+161,y+25,tr("storage"),Visors.usage(device.apps(),false),Visors.STORAGE);
            g.box(x+8,y+45,WIDTH-16,1,ScreenFrame.LINE);
            var apps=List.copyOf(device.apps());
            int rows=Math.max(1,(panelHeight()-APP_SPACE)/20);
            g.label(x+10,y+51,tr("application"),MINT);
            g.label(x+193-font.width(tr("ram")),y+51,tr("ram"),MINT);
            g.label(x+219-font.width(tr("enabled"))/2,y+51,tr("enabled"),MINT);
            g.label(x+254-font.width(tr("hud"))/2,y+51,tr("hud"),MINT);
            limit=Math.max(0,apps.size()-rows);offset=Math.min(offset,limit);
            if(apps.isEmpty())g.label(x+8,y+69,tr("empty"),MUTED);
            for(int i=offset;i<Math.min(apps.size(),offset+rows);i++){
                int yy=y+66+(i-offset)*20;
                String id=apps.get(i);
                var app=Software.app(id);
                boolean on=device.running().contains(id),show=!device.hidden().contains(id);
                String title=app==null?id:app.displayName().getString();
                g.box(x+8,yy-1,296,18,i%2==0?0xff1a292d:0xff1e2e32);
                if(app!=null)g.sprite("software_"+id,x+10,yy,16,16);
                g.label(x+30,yy+4,font.plainSubstrByWidth(title,135),on?MINT:WHITE);
                if(app!=null){
                    String memory=app.ram()+" MB";
                    g.label(x+193-font.width(memory),yy+4,memory,MUTED);
                }
                checkbox(g,x+211,yy,16,on,()->NativeDisplay.request("running",id),mx,my);
                hint(mx,my,on?"disable_tip":"enable_tip",title);
                if(!Visors.overlayOnly(id)){
                    checkbox(g,x+246,yy,16,show,()->NativeDisplay.request("hidden",id),mx,my);
                    hint(mx,my,show?"hide_tip":"show_tip");
                }
                if(FieldNotes.SECTIONS.containsKey(id)){
                    iconButton(g,x+269,yy,16,"settings",MINT,()->{appOffset=offset;offset=0;preferences=id;},mx,my);
                    hint(mx,my,"settings_tip",title);
                }
                switch(id){
                    case "cartography","geological_survey"->{
                        if(on){
                            boolean survey=id.equals("geological_survey");
                            iconButton(g,x+287,yy,16,"open",MINT,()->{
                                if(survey)MapClient.openSurvey(this);
                                else MapClient.open(this);
                            },mx,my);
                            hint(mx,my,survey?"open.survey":"open.map");
                        }
                    }
                    case "navigation","threat_analysis","biological_analysis"->{
                        iconButton(g,x+287,yy,16,"open",MINT,()->page(id),mx,my);
                        hint(mx,my,"open."+id);
                    }
                }
            }
            if(limit>0){
                int track=rows*20-2,thumb=track*rows/apps.size();
                g.box(x+306,y+65,2,track,EDGE);
                g.box(x+306,y+65+(track-thumb)*offset/limit,2,thumb,MINT);
            }
            if(hoverTip!=null)g.tip(hoverTip,mx,my);
        }
        private void drawQuickMenu(Paint g,int mx,int my){
            if(minecraft.player==null)return;
            var visor=minecraft.player.getItemInHand(quickHand);
            if(!Visors.isVisor(visor))return;
            String label=tr("show_pinned_order");
            String unpin=tr("unpin");
            String machines=tr("order_machines");
            String title=Component.translatable("mainframe.station.orders").getString();
            int labelWidth=Math.max(font.width(title)+8,Math.max(font.width(label),font.width(machines)));
            int menuWidth=Math.min(width-8,Math.max(264,labelWidth+40));
            int menuHeight=94;
            int x=(width-menuWidth)/2,y=(height-menuHeight)/2;
            DesktopChrome.window(g,x,y,menuWidth,menuHeight,ScreenFrame.PANEL,ScreenFrame.TITLE,ScreenFrame.ACCENT);
            g.visor(x+4,y+2);
            g.label(x+24,y+6,font.plainSubstrByWidth(title,menuWidth-48),ScreenFrame.TEXT);
            if(!orderDropdown && mx>=x && mx<x+menuWidth-DesktopChrome.CLOSE_FROM_RIGHT && my>=y && my<y+19)
                g.tip(tr("tip.production_orders"),mx,my);
            titleControl(g,x+menuWidth-DesktopChrome.CLOSE_FROM_RIGHT,y+4,"close",mx,my,this::onClose);
            boolean visible=!Visors.list(visor,"off").contains("pinned_order");
            checkbox(g,x+9,y+25,menuWidth-18,visible,()->NativeDisplay.request("held_order_pref",heldHand()+":pinned_order"),mx,my);
            g.label(x+28,y+29,font.plainSubstrByWidth(label,menuWidth-37),WHITE);
            checkbox(g,x+9,y+43,menuWidth-18,!Visors.list(visor,"off").contains("order_machines"),
                    ()->NativeDisplay.request("held_order_pref",heldHand()+":order_machines"),mx,my);
            g.label(x+28,y+47,font.plainSubstrByWidth(machines,menuWidth-37),WHITE);
            g.box(x+8,y+60,menuWidth-16,1,ScreenFrame.LINE);
            if(heldOrders.isEmpty()){
                closeOrderDropdown();
                g.label(x+12,y+73,tr("no_pinned_order"),MUTED);
                return;
            }
            int selected=0;
            for(int i=0;i<heldOrders.size();i++)if(heldOrders.get(i).selected()){selected=i;break;}
            var pin=heldOrders.get(selected);
            int rowX=x+8,rowY=y+64,buttonWidth=Math.max(48,font.width(unpin)+12);
            int rowWidth=menuWidth-20-buttonWidth;
            int selectedIndex=selected;
            var toggle=new Button(rowX,rowY,rowWidth,24,()->{offset=selectedIndex;orderDropdown=true;});
            buttons.add(toggle);
            boolean hot=!orderDropdown && toggle.contains(mx,my);
            DesktopChrome.surface(g,orderDropdown?"inset":"raised",rowX,rowY,rowWidth,24,hot?ScreenFrame.TITLE:0xff34474a);
            pinLabel(g,pin,selected,rowX,rowY,rowWidth-13,true,hot,mx,my);
            g.box(rowX+rowWidth-12,rowY+10,7,1,MINT);
            g.box(rowX+rowWidth-11,rowY+11,5,1,MINT);
            g.box(rowX+rowWidth-10,rowY+12,3,1,MINT);
            g.box(rowX+rowWidth-9,rowY+13,1,1,MINT);
            button(g,rowX+rowWidth+4,rowY+4,buttonWidth,unpin,false,
                    ()->NativeDisplay.request("held_order_pref",heldHand()+":unpin:"+pin.id()),mx,my,true);
            if(orderDropdown)drawOrderDropdown(g,rowX,rowY,rowWidth,selected,mx,my);
        }
        private void closeOrderDropdown(){
            orderDropdown=false;
            dragging=false;
            track=null;
        }
        private void drawOrderDropdown(Paint g,int x,int anchor,int width,int selected,int mx,int my){
            int pitch=24;
            int below=height-anchor-30,above=anchor-6;
            boolean down=below>=heldOrders.size()*pitch+4 || below>=above;
            int rows=Math.min(heldOrders.size(),Math.max(1,((down?below:above)-4)/pitch));
            int h=rows*pitch+4,y=down?anchor+26:anchor-h-2;
            buttons.clear();
            g.box(x,y,width,h,ScreenFrame.ACCENT);
            g.box(x+1,y+1,width-2,h-2,ScreenFrame.FIELD);
            scrollbar(g,x+width-1,y+2,rows*pitch,rows,heldOrders.size(),mx,my);
            int rowWidth=width-(limit>0?10:4);
            for(int i=offset;i<offset+rows;i++){
                var pin=heldOrders.get(i);
                int yy=y+2+(i-offset)*pitch;
                var hit=new Button(x+2,yy,rowWidth,pitch,()->{
                    closeOrderDropdown();
                    NativeDisplay.request("held_order_pref",heldHand()+":select:"+pin.id());
                });
                buttons.add(hit);
                boolean hot=hit.contains(mx,my);
                if(i==selected || hot)g.box(x+2,yy,rowWidth,pitch,ScreenFrame.TITLE);
                pinLabel(g,pin,i,x+2,yy,rowWidth,i==selected,hot,mx,my);
            }
        }
        private void pinLabel(Paint g,OrderPins.Summary pin,int index,int x,int y,int width,boolean selected,boolean hot,int mx,int my){
            String product=pin.output().isEmpty()?tr("order_offline"):
                    pin.quantity()+" × "+net.sprocketgames.mainframe.manufacturing.MaterialRouteText.item(pin.output()).getString();
            String name=(index+1)+" · "+product;
            String state=Component.translatable("mainframe.station.orders.status."+pin.status()).getString();
            g.label(x+4,y+3,font.plainSubstrByWidth(name,width-8),selected?MINT:WHITE);
            g.label(x+4,y+13,font.plainSubstrByWidth(state,width-8),MUTED);
            if(hot && Math.max(font.width(name),font.width(state))>width-8)g.tip(name+" - "+state,mx,my);
        }
    }
}
