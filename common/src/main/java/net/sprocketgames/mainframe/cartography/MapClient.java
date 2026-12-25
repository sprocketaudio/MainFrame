package net.sprocketgames.mainframe.cartography;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import net.sprocketgames.mainframe.terminal.StationScreen;
import net.sprocketgames.mainframe.terminal.DesktopResource;
import net.sprocketgames.mainframe.wear.VisorClient;
import net.sprocketgames.mainframe.wear.VisorArt;
import static net.sprocketgames.mainframe.cartography.Atlas.*;

public final class MapClient {
    public interface Box {void fill(int x,int y,int w,int h,int colour);}
    public interface Text {void draw(int x,int y,String text,int colour);}
    static String label(String key,Object... args){return Component.translatable("mainframe.map."+key,args).getString();}
    private static String coordinates(Point p){return "X "+p.x()+"   Y "+p.y()+"   Z "+p.z();}
    private static String readable(String id){
        var words=id.substring(id.indexOf(':')+1).split("[_/]+");
        var result=new StringJoiner(" ");
        for(String word:words)if(!word.isEmpty())result.add(Character.toUpperCase(word.charAt(0))+word.substring(1));
        return result.toString();
    }
    private static String dimensionName(){
        return Component.translatableWithFallback("dimension."+dimension.replace(':','.').replace('/','.'),readable(dimension)).getString();
    }
    private static String blockName(String id){
        var block=DesktopResource.lookup("block",id);
        if(block==null || block.name().equals(id) || block.name().startsWith("block."))return readable(id);
        return block.name();
    }
    private static String spotName(Spot spot){
        if(spot.terrain())return blockName(spot.label());
        if(spot.type()==MARK && spot.p().toString().equals(spot.label()))return "";
        return spot.label();
    }
    public interface Marker { void mark(net.minecraft.world.phys.Vec3 position,String label,int colour); }
    private static Point deposit;
    private static final Map<BlockPos,net.minecraft.world.level.block.Block> surveyed=new HashMap<>();
    private static int checkAt;
    private static void readSurvey(MapPacket result){
        surveyed.clear();
        checkAt=0;
        var level=Minecraft.getInstance().level;
        byte[] data=result.bytes();
        for(int i=0;i+2<Math.min(data.length,MapPacket.MAX_OUTLINES*3);i+=3){
            var pos=new BlockPos(result.x()+data[i],result.y()+data[i+1],result.z()+data[i+2]);
            if(!level.hasChunkAt(pos))continue;
            var state=level.getBlockState(pos);
            if(!state.isAir())surveyed.put(pos,state.getBlock());
        }
    }
    public static Set<BlockPos> surveyBlocks(){
        var mc=Minecraft.getInstance();
        if(deposit==null || timeout<=mc.player.tickCount || !depositDimension.equals(current()))return Set.of();
        if(mc.player.tickCount>=checkAt){
            checkAt=mc.player.tickCount+5;
            surveyed.entrySet().removeIf(e->!mc.level.hasChunkAt(e.getKey()) ||
                    mc.level.getBlockState(e.getKey()).getBlock()!=e.getValue());
        }
        return surveyed.keySet();
    }
    private static String depositDimension="",depositLabel="";
    public static void deposit(Marker marker){
        if(!surveyBlocks().isEmpty())
            marker.mark(new net.minecraft.world.phys.Vec3(deposit.x()+.5,deposit.y()+.5,deposit.z()+.5),depositLabel,0xffffc570);
    }
    private static String dimension="";
    private static java.lang.ref.WeakReference<Object> connection=new java.lang.ref.WeakReference<>(null);
    private static int revision,flags,last=-1000,timeout;
    private static String notice="",offer="";
    private static int offerUntil;
    private static boolean offline,os,initial;
    private static List<String> dimensions=List.of();
    private record Mineral(String key,String block){}
    private static List<Mineral> minerals=List.of();
    private static final LinkedHashMap<Point,Page> pages=new LinkedHashMap<>();
    private static List<Point> path=List.of();
    private static Plan plan=Plan.EMPTY;
    private static int navTick=-1,miniVersion=-1,navIndex;
    private static Point lastPos;
    private static final int[] MINI_NEIGHBOURS={1,-1,36,-36};
    private static final int[] mini=new int[36*36],miniHeights=new int[mini.length],miniQueue=new int[mini.length];
    private static final BitSet miniVisited=new BitSet(mini.length);
    private static String routeDimension="",routeName="";
    private static double remaining;
    private static boolean flight;
    public static String compactGoal(){
        Point p=path.getLast();
        return p.x()+", "+p.y()+", "+p.z();
    }
    public static boolean flightRoute(){return flight && guiding();}
    public static double routeOffset(int index,boolean x){return plan.offset(index,x);}
    private static int scanStart=-1,scanDuration,surveyRange,readyAt;
    private static boolean surveyNotice;
    public static int routeIndex(){return navIndex;}
    public static BlockPos routePoint(int index){
        if(index<0 || index>=path.size())return null;
        Point p=path.get(index);
        return new BlockPos(p.x(),p.y(),p.z());
    }
    public static BlockPos destinationBlock(){return routePoint(path.size()-1);}
    public static boolean guiding(){return !path.isEmpty() && routeDimension.equals(current());}
    public static double remaining(){return remaining;}
    public static String message(){
        if(timeout<=Minecraft.getInstance().player.tickCount || surveyNotice && (!VisorClient.hud("geological_survey") || !depositDimension.equals(current())))return "";
        if(surveyNotice && deposit!=null)return surveyBlocks().isEmpty()?"":coordinates(deposit);
        return notice;
    }
    public static boolean surveyNotice(){return surveyNotice;}
    public static double scanProgress(){
        int elapsed=Minecraft.getInstance().player.tickCount-scanStart;
        return scanStart<0 || elapsed<0 || elapsed>scanDuration+20 || !depositDimension.equals(current())?-1:Math.min(.99,(double)elapsed/scanDuration);
    }
    private static String current(){return StationPlatform.clientDimension(Minecraft.getInstance().level);}
    private static Point here(){
        var p=Minecraft.getInstance().player.blockPosition();
        return new Point(p.getX(),p.getY(),p.getZ());
    }
    private static String preferredOre="";
    public static void quickSurvey(){
        if(scanProgress()<0)NativeMap.send(new MapPacket("scan","",here()));
    }
    public static void openSurvey(Screen parent){
        if(!VisorClient.running("geological_survey"))return;
        var mc=Minecraft.getInstance();
        if(connection.get()!=mc.getConnection() || os || !dimension.equals(current()))reset(false,current());
        mc.setScreen(new NativeMap(parent,true));
        NativeMap.send(new MapPacket("ore_list","",here()));
    }
    public static void open(Screen parent){
        if(!VisorClient.running("cartography"))return;
        var mc=Minecraft.getInstance();
        if(connection.get()!=mc.getConnection() || os || !dimension.equals(current()) || offline
                || !initial && ((flags&4)!=0)!=VisorClient.running("geological_survey"))reset(false,current());
        mc.setScreen(new NativeMap(parent,false));
    }
    public static Chart embedded(Screen parent){
        reset(true,current());
        return new NativeMap(parent,false);
    }
    private static boolean chartOpen(){
        var screen=Minecraft.getInstance().screen;
        return screen instanceof NativeMap || screen instanceof StationScreen desktop && desktop.hasMapWindow();
    }
    public static void cancelRoute(){
        if(!path.isEmpty() && Minecraft.getInstance().level!=null)VisorClient.routeTarget(null,"");
        path=List.of();plan=Plan.EMPTY;navIndex=0;flight=false;
    }
    public static void resetDevice(){
        cancelRoute();surveyed.clear();scanStart=-1;readyAt=0;deposit=null;notice="";timeout=0;offer="";offerUntil=0;
        if(!os || !chartOpen()){
            pages.clear();revision++;last=-1000;initial=true;flags=0;dimensions=List.of();minerals=List.of();
        }
    }
    private static void reset(boolean desktop,String dim){
        var mc=Minecraft.getInstance();
        if(connection.get()!=mc.getConnection()){path=List.of();notice="";deposit=null;timeout=0;}
        connection=new java.lang.ref.WeakReference<>(mc.getConnection());pages.clear();revision++;flags=0;last=-1000;
        dimension=dim;os=desktop;initial=true;offline=false;dimensions=List.of();minerals=List.of();
    }
    private static void fetch(Point centre,int period){
        int tick=Minecraft.getInstance().player.tickCount;
        if(tick>=last && tick-last<period)return;
        last=tick;
        NativeMap.send(new MapPacket((os?"os":"dev")+(initial?"open":"view"),dimension,centre));
    }
    static void receive(MapPacket packet){
        if(Minecraft.getInstance().level==null || Minecraft.getInstance().player==null)return;
        if(packet.op().equals("#choose_ore")){
            var mc=Minecraft.getInstance();
            if(mc.screen==null && packet.target().equals(current())){
                openSurvey(null);
            }
            return;
        }
        if(packet.op().equals("#offer")){
            offer=packet.target();offerUntil=Minecraft.getInstance().player.tickCount+1200;return;
        }
        if(packet.op().equals("#result")){
            surveyNotice=false;notice=label(packet.target());timeout=Minecraft.getInstance().player.tickCount+100;
            deposit=null;
            if(packet.target().equals("done"))reset(os,dimension.isEmpty()?current():dimension);
            return;
        }
        if(packet.op().equals("#scan_cancel")){
            scanStart=-1;surveyNotice=true;notice=label("scan_cancel");timeout=Minecraft.getInstance().player.tickCount+60;
            return;
        }
        if(packet.op().equals("#survey")){
            scanStart=Minecraft.getInstance().player.tickCount;
            readyAt=scanStart+packet.y();
            scanDuration=Math.max(1,packet.x());deposit=null;timeout=0;depositDimension=current();
            return;
        }
        if(packet.op().equals("#deposit")){
            scanStart=-1;surveyNotice=true;
            deposit=packet.target().endsWith("(0)")?null:packet.point();
            if(!depositDimension.equals(current())){deposit=null;return;}
            readSurvey(packet);
            depositLabel=VisorArt.readable(packet.target());
            notice=depositLabel+(deposit==null?"":"   "+coordinates(packet.point()));
            timeout=Minecraft.getInstance().player.tickCount+160;
            return;
        }
        if(connection.get()!=Minecraft.getInstance().getConnection())return;
        if(packet.op().equals("#offline")){offline=true;initial=true;flags=0;pages.clear();revision++;return;}
        if(!dimension.equals(packet.target()))return;
        if(packet.op().equals("#settings") || packet.op().equals("#ores")){
            boolean picker=packet.op().equals("#ores");
            if(picker && (!(Minecraft.getInstance().screen instanceof Chart c) || !c.compactSurvey))return;
            var parsed=new com.google.gson.Gson().fromJson(new String(packet.bytes(),StandardCharsets.UTF_8),String[][].class);

            var choices=new ArrayList<Mineral>();
            for(int i=0;i<parsed[1].length;i++)choices.add(new Mineral(parsed[1][i],parsed[2][i]));
            choices.sort(Comparator.comparing(m->blockName(m.block()),String.CASE_INSENSITIVE_ORDER));
            minerals=choices;
            preferredOre=parsed[3][0];
            surveyRange=packet.z();
            if(picker){
                readyAt=Minecraft.getInstance().player.tickCount+packet.y();
                ((Chart)Minecraft.getInstance().screen).listReady=true;
                return;
            }
            dimensions=List.of(parsed[0]);pages.clear();
            flags=packet.x();initial=false;offline=false;revision++;
        }
        if(packet.op().equals("#page") && !initial && !offline){
            try{
                var page=Page.read(packet.point(),packet.bytes());
                pages.remove(packet.point());
                pages.put(packet.point(),page);
                if(pages.size()>512)pages.pollFirstEntry();
                revision++;
            }catch(IOException e){com.mojang.logging.LogUtils.getLogger().warn("Invalid atlas page",e);}
        }
    }
    public static void updateHud(){
        var mc=Minecraft.getInstance();
        if(mc.player==null || chartOpen())return;
        if(connection.get()!=mc.getConnection() || os || !dimension.equals(current()))reset(false,current());
        Point player=here();
        if(!path.isEmpty() && routeDimension.equals(current()) && VisorClient.hud("navigation") && navTick!=mc.player.tickCount){
            navTick=mc.player.tickCount;
            if(!flight)navIndex=progress(path,navIndex,player);
            if(player.distance(path.getLast())<2)cancelRoute();
            else{
                Point next=path.get(Math.min(navIndex+2,path.size()-1));
                Point from=flight?next:path.get(navIndex);
                remaining=Math.hypot(Math.hypot(player.x()-from.x(),player.z()-from.z()),player.y()-from.y())
                        +(flight?0:path.size()-1-navIndex);
                VisorClient.routeTarget(new BlockPos(next.x(),next.y(),next.z()),routeName.isEmpty()?label("route"):routeName);
            }
        }
    }
    public static void miniMap(DesktopChrome.Surface g,Text text,int x,int y,double facing){
        Point player=here();
        if(!VisorClient.hud("cartography"))return;
        fetch(player,4);

        if(miniVersion!=revision || !player.equals(lastPos)){
            miniVersion=revision;lastPos=player;
            Arrays.fill(mini,0);
            int[] heights=miniHeights;
            BitSet visited=miniVisited;visited.clear();
            Arrays.fill(heights,Integer.MIN_VALUE);
            var centre=player.region();
            var level=Minecraft.getInstance().level;
            var column=level.getChunkSource().getChunkNow(centre.x(),centre.z());
            boolean outside=column!=null && !level.dimensionType().hasCeiling() && player.y()>=column.getHeight(
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,player.x(),player.z());
            for(int a=-2;a<=2;a++)for(int b=-2;b<=2;b++)for(int c=outside?-4:-2;c<=(outside?3:1);c++){
                var page=pages.get(centre.plus(a,c,b));if(page==null)continue;
                for(var spot:page.cells.values()){
                    Point p=spot.p();
                    int dx=p.x()-player.x(),dz=p.z()-player.z(),dy=p.y()-player.y();
                    if(dx< -18 || dx>=18 || dz< -18 || dz>=18 || (!(outside && spot.type()==SURFACE) && (dy>3 || dy< -32)))continue;
                    int index=18+dx+36*(18+dz);
                    if(spot.type()==FOOT){visited.set(index);continue;}
                    if(spot.type()==SURFACE)visited.set(index);
                    if(spot.type()==MARK && dy>=-3){
                        heights[index]=Integer.MAX_VALUE;
                        mini[index]=0xff000000|spot.rgb();
                    }else if(spot.terrain() && dy>heights[index]){
                        heights[index]=dy;
                        mini[index]=Viewport.terrainColour(spot.rgb());
                    }
                }
            }
            int[] queue=miniQueue;
            int count=0;
            visited.set(18+36*18);
            for(int i=visited.nextSetBit(0);i>=0;i=visited.nextSetBit(i+1)){
                if(heights[i]!=Integer.MIN_VALUE)queue[count++]=i;
            }
            for(int j=0;j<count;j++){
                int i=queue[j];
                for(int offset:MINI_NEIGHBOURS){
                    int next=i+offset;
                    if(next<0 || next>=mini.length || Math.abs(i%36-next%36)>1
                            || heights[next]==Integer.MIN_VALUE || visited.get(next))continue;
                    visited.set(next);queue[count++]=next;
                }
            }
            for(int i=0;i<mini.length;i++){
                int h=heights[i];
                if(!visited.get(i) && h!=Integer.MAX_VALUE){mini[i]=0;continue;}
                if(h==Integer.MIN_VALUE || h==Integer.MAX_VALUE)continue;
                boolean north=i>=36 && heights[i-36]!=Integer.MIN_VALUE;
                boolean west=i%36!=0 && heights[i-1]!=Integer.MIN_VALUE;
                double light=1+Math.clamp(h+1,-6,3)*.027;
                if(north)light+=Integer.compare(h,heights[i-36])*.10;
                if(west)light+=Integer.compare(h,heights[i-1])*.055;
                mini[i]=Viewport.shade(mini[i],light);
            }
        }
        for(int i=4;i<72;i+=16){
            g.rect(x+i,y,1,72,0x157dc6c2);
            g.rect(x,y+i,72,1,0x157dc6c2);
        }
        for(int i=0;i<mini.length;){
            int span=1;
            while((i+span)%36!=0 && mini[i+span]==mini[i])span++;
            if(mini[i]!=0)g.rect(x+i%36*2,y+i/36*2,span*2,2,mini[i]);
            i+=span;
        }
        if(flightRoute()){
            Point goal=path.getLast();
            double dx=goal.x()-player.x(),dz=goal.z()-player.z();
            double length=Math.max(Math.abs(dx),Math.abs(dz));
            for(int i=1;i<=Math.min(17,length);i++)
                g.rect(x+36+(int)Math.round(dx*2*i/length),y+36+(int)Math.round(dz*2*i/length),2,2,VisorClient.routeTint());
        }else if(guiding()){
            for(int i=navIndex;i<Math.min(path.size(),navIndex+60);i++){
                var step=path.get(i);
                int dx=step.x()-player.x(),dz=step.z()-player.z();
                if(Math.abs(dx)<18 && Math.abs(dz)<18)
                    g.rect(x+36+dx*2+(int)Math.round(2*routeOffset(i,true)),y+36+dz*2+(int)Math.round(2*routeOffset(i,false)),2,2,VisorClient.routeTint());
            }
        }
        VisorArt.arrow(g,x+36,y+36,facing,6,0xff78f1db);
        g.rect(x+30,y,12,10,0xd0101c21);
        text.draw(x+33,y+1,"N",0xffb7eee2);
    }
    interface Canvas extends Box,DesktopChrome.Surface {
        void item(net.minecraft.world.item.ItemStack stack,int x,int y);
        default void rect(int x,int y,int w,int h,int colour){fill(x,y,w,h,colour);}
    }
    public abstract static class Chart extends Screen {
        private final Screen parent;
        private static final int SCENE_LIMIT=120000;
        private Point pagesAt;
        private int version=-1,layer,tool=2,material,person;
        private String info="";
        private boolean dirty=true,help;
        private Point anchor,other,selected,player;
        private java.util.concurrent.CompletableFuture<Plan> routing;
        // Received pages are replaced wholesale. Retain only their immutable
        // cell order and height bounds while the client still holds the page.
        private static final class Slice {
            final Spot[] cells;
            int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
            Slice(Page page){
                cells=page.cells.values().toArray(Spot[]::new);
                for(var spot:cells)if(spot.terrain()){
                    low=Math.min(low,spot.p().y());
                    high=Math.max(high,spot.p().y());
                }
            }
        }
        private final Map<Page,Slice> slices=new WeakHashMap<>();
        private List<Spot> scene=List.of();
        
        private Map<Point,Viewport.Style> styles=Map.of();
        private final List<Key> keys=new ArrayList<>();
        private record Key(int x,int y,int w,Runnable click){}
        private Viewport view,front,back;
        private java.util.concurrent.CompletableFuture<Viewport> render;
        private String renderedDimension="";

        private final boolean compactSurvey;
        private boolean listReady;
        private int listWait;
        private int x,y,w,h;
        private boolean wrap;
        private int minY,maxY;
        private boolean sliding;
        private Spot pendingPick;
        private double pressX,pressY;
        Chart(Screen parent,boolean compactSurvey){
            super(Component.translatable(compactSurvey?"mainframe.map.tool6":"mainframe.map.title"));
            this.parent=parent;
            this.compactSurvey=compactSurvey;
        }
        abstract void upload(int x,int y,int w,int h,Viewport viewport,boolean changed);
        @Override public boolean isPauseScreen(){return false;}
        @Override public void onClose(){minecraft.setScreen(parent);}
        @Override protected void init(){
            if(compactSurvey){
                w=Math.min(248,this.width-16);h=96;x=(width-w)/2;y=(height-h)/2;
                choosing=scrolling=false;
                return;
            }
            int width=Math.min(880,this.width-16),height=Math.min(610,this.height-16);
            bounds((this.width-width)/2,(this.height-height)/2,width,height);
        }
        public boolean inMap(double mx,double my){
            return !compactSurvey && mx>=x+7 && mx<x+w-7 && my>=y+42 && my<y+42+view.h;
        }
        private boolean incoming(){return !os && !offer.isBlank() && minecraft.player!=null && minecraft.player.tickCount<offerUntil;}
        private boolean wrapToolbar(int width){
            boolean people=cartography() && (flags&16)!=0 && minecraft.getConnection()!=null
                    && minecraft.getConnection().getOnlinePlayers().size()>1;
            return (people || incoming()) && width<(people && incoming()?660:490);
        }
        private boolean separateHint(int width){
            return width<400 || (width<630 && ((flags&12)!=0 || incoming()
                    || minecraft.getConnection()!=null && minecraft.getConnection().getOnlinePlayers().size()>1));
        }
        private boolean hintRow;
        public void bounds(int left,int top,int width,int height){
            x=left;y=top;
            boolean narrow=wrapToolbar(width);
            if(w==width && h==height && view!=null && wrap==narrow && hintRow==separateHint(width))return;
            hintRow=separateHint(width);
            wrap=narrow;
            w=width;h=height;
            var old=view;
            view=new Viewport(Math.max(1,w-14),Math.max(1,h-90-(wrap?22:0)-(hintRow?14:0)));dirty=true;
            if(old==null)view.centre=here();
            else{
                view.shiftX=old.shiftX;view.shiftY=old.shiftY;
                view.centre=old.centre;view.scale=old.scale;view.yaw=old.yaw;
                view.pitch=old.pitch;view.cut=old.cut;view.surface=old.surface;
            }
            front=new Viewport(view.w,view.h);back=new Viewport(view.w,view.h);
            render=null;sliding=false;pendingPick=null;version=-1;
        }
        @Override public void tick(){
            if(minecraft.level==null || minecraft.player==null)return;
            if(!os && !VisorClient.running(compactSurvey?"geological_survey":"cartography")){
                minecraft.setScreen(null);return;
            }
            if(compactSurvey){
                if(!dimension.equals(current())){onClose();return;}
                if(!listReady && ++listWait%40==0)NativeMap.send(new MapPacket("ore_list","",here()));
                return;
            }
            if(wrap!=wrapToolbar(w) || hintRow!=separateHint(w))bounds(x,y,w,h);
            Point now=dimension.equals(current())?here():null;
            if(!Objects.equals(now,player)){player=now;dirty=true;}

            fetch(view.centre,15);
            if(routing!=null && routing.isDone()){
                navIndex=0;navTick=-1;
                plan=routing.isCompletedExceptionally()?Plan.EMPTY:routing.join();
                path=plan.points();routing=null;
                info=path.isEmpty()?label("unknown"):label("steps",path.size()-1);
                dirty=true;
            }
            if(version!=revision)dirty=true;
        }
        private List<Page> visiblePages=List.of();
        private void reframe(){
            int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
            var focus=view.centre.region();
            // Fetch radius controls transfers only. The viewport clips cached
            // terrain in screen space, including regions far from the pivot.
            var ordered=new ArrayList<>(pages.entrySet());
            ordered.removeIf(e->e.getKey().y()<focus.y()-4 || e.getKey().y()>focus.y()+3);
            ordered.sort(Comparator.comparingInt(e->e.getKey().distance(focus)));
            var current=ordered.stream().map(Map.Entry::getValue).toList();
            if(current.equals(visiblePages) && !sliding && scene.size()<SCENE_LIMIT)return;
            visiblePages=current;
            int size=0;
            for(var page:current)size+=page.cells.size();
            var cells=new Spot[Math.min(size,SCENE_LIMIT)];
            int offset=0;
            for(var page:current){
                if(offset==cells.length)break;
                var slice=slices.computeIfAbsent(page,Slice::new);
                int count=Math.min(slice.cells.length,cells.length-offset);
                System.arraycopy(slice.cells,0,cells,offset,count);
                offset+=count;
                if(count==slice.cells.length){
                    low=Math.min(low,slice.low);
                    high=Math.max(high,slice.high);
                }else for(int i=0;i<count;i++){
                    var spot=slice.cells[i];
                    if(spot.terrain()){
                        low=Math.min(low,spot.p().y());
                        high=Math.max(high,spot.p().y());
                    }
                }
            }
            scene=Arrays.asList(cells);
            // Keep the range fixed while new survey pages arrive during a drag.
            if(!sliding){
                minY=low==Integer.MAX_VALUE?view.centre.y():low;
                maxY=Math.max(minY,high);
            }
        }
        private int mouseX,mouseY;
        private int button(Canvas b,Text t,int u,int v,String name,Runnable click){
            return button(b,t,u,v,font.width(name)+14,name,click);
        }
        private int button(Canvas b,Text t,int u,int v,int size,String name,Runnable click){
            return button(b,t,u,v,size,"",name,0xff91d6c4,click);
        }
        private int button(Canvas b,Text t,int u,int v,int size,String icon,String name,int tint,Runnable click){
            if(u+size>x+w-4)return u;
            keys.add(new Key(u,v,size,click));
            boolean hover=mouseX>=u && mouseX<u+size && mouseY>=v && mouseY<v+16;
            DesktopChrome.surface(b,hover && minecraft.mouseHandler.isLeftPressed()?"inset":"raised",u,v,size,16,hover?0xff476769:0xff394e51);
            if(!icon.isEmpty()){
                VisorArt.icon(b,icon,u+(name.isBlank()?(size-11)/2:4),v+2,tint);
                if(name.isBlank())return u+size+3;
                u+=14;size-=14;
            }
            String display=font.width(name)<=size-6?name:font.plainSubstrByWidth(name,size-14)+"...";
            t.draw(u+(size-font.width(display))/2,v+4,display,hover?0xffa5e2d5:0xffe0e8e2);
            return u+size+3;
        }
        private boolean choosing,scrolling;
        private int listX,listY,listWidth,listRows,offset,grab;
        private void oreRow(Canvas b,Text t,int left,int top,int size,Mineral ore,int color){
            var resource=DesktopResource.lookup("block",ore.block());
            if(resource!=null && !resource.stack().isEmpty())b.item(resource.stack(),left+2,top);
            else VisorArt.icon(b,"ore",left+4,top+2,0xffffc570);
            t.draw(left+21,top+4,font.plainSubstrByWidth(blockName(ore.block()),Math.max(0,size-24)),color);
        }
        private List<Mineral> displayedOres;
        private int selector(Canvas b,Text t,int u,int v,int width){
            if(displayedOres!=minerals){
                displayedOres=minerals;
                material=0;
                for(int i=0;i<minerals.size();i++)if(minerals.get(i).key().equals(preferredOre)){material=i;break;}
            }
            keys.add(new Key(u,v,width,()->{
                choosing=true;
                offset=Math.max(0,material-3);
            }));
            boolean hover=mouseX>=u && mouseX<u+width && mouseY>=v && mouseY<v+16;
            DesktopChrome.surface(b,choosing?"inset":"raised",u,v,width,16,hover?0xff476769:0xff394e51);
            oreRow(b,t,u,v,width-12,minerals.get(material),0xffe0e8e2);
            for(int i=0;i<3;i++)b.fill(u+width-10+i,v+6+i,7-2*i,1,0xff91d6c4);
            listWidth=Math.min(w-14,Math.max(width,162));
            listX=Math.min(u,x+w-7-listWidth);
            if(compactSurvey){
                listRows=Math.min(minerals.size(),Math.clamp((height-v-23)/18,1,9));
                listY=v+19;
                return u+width+3;
            }
            listRows=Math.min(minerals.size(),Math.clamp((v-y-25)/18,1,9));
            listY=v-listRows*18-3;
            return u+width+3;
        }
        private int thumb(){return Math.max(10,listRows*18*listRows/minerals.size());}
        private int thumbY(){return listY+(listRows*18-thumb())*offset/(minerals.size()-listRows);}
        private void scrollOre(double my){
            int max=minerals.size()-listRows;
            offset=Math.clamp((int)Math.round((my-listY-grab)*max/(listRows*18-thumb())),0,max);
        }
        private int scanButton(Canvas b,Text t,int u,int v,int size){
            int wait=readyAt-minecraft.player.tickCount;
            if(wait>0 || scanProgress()>=0){
                DesktopChrome.surface(b,"inset",u,v,size,16,0xff253538);
                String text=wait>0?(wait+19)/20+" s":label("scan");
                t.draw(u+(size-font.width(text))/2,v+4,text,0xffa0b0af);
                return u+size+3;
            }
            return button(b,t,u,v,size,label("scan"),()->{
                if(material>=minerals.size())return;
                if(!compactSurvey){layer=4;dirty=true;}
                preferredOre=minerals.get(material).key();
                NativeMap.send(new MapPacket("scan",preferredOre,here()));
            });
        }
        private void paintSurvey(Canvas b,Text t,int mx,int my){
            DesktopChrome.window(b,x,y,w,h,0xff2c3c40,0xff3d6668,0xff91d6c4);
            b.sprite("software_geological_survey",x+6,y+4,11,11);
            t.draw(x+22,y+5,title.getString(),0xffe8efde);
            DesktopChrome.iconButton(b,"close",x+w-18,y+4,14,12,mx>=x+w-18 && mx<x+w-4 && my>=y+4 && my<y+16,false,0xff394e51,0xff476769);
            keys.add(new Key(x+w-18,y+4,14,this::onClose));
            int left=x+9;
            if(!listReady || minerals.isEmpty()){
                t.draw(left,y+51,label(listReady?"no_ores":"loading"),0xffa9c2bf);
                return;
            }
            String range=label("radius",surveyRange);
            t.draw(left,y+27,font.plainSubstrByWidth(VisorArt.dimension(dimension),w-28-font.width(range)),0xff91d6c4);
            t.draw(x+w-9-font.width(range),y+27,range,0xffafc3c1);
            int u=selector(b,t,left,y+42,w-75);
            scanButton(b,t,u,y+42,54);
            double progress=scanProgress();
            b.fill(left,y+67,w-18,1,0xff435c5e);
            if(progress>=0)DesktopChrome.progress(b,left,y+65,w-18,4,progress,0xffd4aaff);
            String status=progress>=0?label("scanning"):label("ready");
            if(progress<0 && timeout>minecraft.player.tickCount && (!surveyNotice || depositDimension.equals(current())))
                status=notice;
            t.draw(left,y+76,font.plainSubstrByWidth(status,w-18),progress>=0?0xffd4aaff:0xffc2d6d4);
            if(choosing)oreList(b,t);
        }
        private void oreList(Canvas b,Text t){
            offset=Math.clamp(offset,0,minerals.size()-listRows);
            b.fill(listX-1,listY-1,listWidth+2,listRows*18+2,0xff91d6c4);
            b.fill(listX,listY,listWidth,listRows*18,0xff17262a);
            for(int i=0;i<listRows;i++){
                int top=listY+i*18;
                boolean over=mouseX>=listX && mouseX<listX+listWidth-6 && mouseY>=top && mouseY<top+18;
                if(over || offset+i==material)b.fill(listX,top,listWidth-6,18,over?0xff476769:0xff304949);
                oreRow(b,t,listX,top+1,listWidth-6,minerals.get(offset+i),offset+i==material?0xff91e6d4:0xffe0e8e2);
            }
            if(minerals.size()>listRows)b.fill(listX+listWidth-5,thumbY(),4,thumb(),0xff91d6c4);
        }
        private String mapName(Spot hit){
            if(hit.type()==MARK && front.styles.containsKey(hit.p()))return front.styles.get(hit.p()).name();
            return hit.type()==ORE?readable(hit.label()):spotName(hit);
        }
        private List<String> peers(){
            if(minecraft.getConnection()==null)return List.of();
            return minecraft.getConnection().getOnlinePlayers().stream().map(i->NativeMap.username(i)).filter(n->!n.equals(minecraft.player.getName().getString())).toList();
        }
        private void switchDimension(){
            List<String> ids=new ArrayList<>(dimensions);
            if(!ids.contains(current()))ids.add(current());
            reset(os,ids.get((ids.indexOf(dimension)+1)%ids.size()));
            routing=null;selected=null;anchor=null;other=null;info="";view.cut=4096;dirty=true;
        }
        private boolean cartography(){return (flags&1)!=0;}
        private static final int SURVEY=6;
        private int previousLayer;
        private boolean canSurvey(){return !os && VisorClient.running("geological_survey") && (flags&4)!=0 && dimension.equals(current()) && !minerals.isEmpty();}
        private int nextTool(){
            if(!cartography())return tool==1 && canSurvey()?SURVEY:1;
            return switch(tool){
                case 2->1;
                case 1->canSurvey()?SURVEY:3;
                case SURVEY->3;
                case 5->2;
                default->tool+1;
            };
        }
        private void setTool(int next){
            if(tool==SURVEY && layer==4)layer=previousLayer;
            if(next==SURVEY){previousLayer=layer;layer=4;}
            routing=null;tool=next;choosing=scrolling=false;
            info="";anchor=null;other=null;selected=null;dirty=true;
        }
        private void changeTool(){setTool(nextTool());}
        private void changeLayer(){
            do{layer=(layer+1)%5;}while(layer>=2 && !cartography() && !(layer==4 && canSurvey()));
            dirty=true;
        }
        void paint(Canvas b,Text t,int mx,int my){
            keys.clear();mouseX=mx;mouseY=my;
            if(compactSurvey){paintSurvey(b,t,mx,my);return;}
            if(!initial && !offline){
                if(tool==SURVEY && !canSurvey())setTool(cartography()?2:1);
                else if(!cartography() && tool!=1 && tool!=SURVEY)setTool(canSurvey()?SURVEY:1);
            }
            if(!os){
                DesktopChrome.window(b,x,y,w,h,0xff2c3c40,0xff3d6668,0xff91d6c4);
                b.sprite("software_cartography",x+4,y+4,12,12);
                t.draw(x+20,y+5,font.plainSubstrByWidth(title.getString(),w-62),0xffe8efde);
                DesktopChrome.iconButton(b,"help_button",x+w-35,y+4,14,12,mx>=x+w-35 && mx<x+w-21 && my>=y+4 && my<y+16,false,0xff394e51,0xff476769);
                DesktopChrome.iconButton(b,"close",x+w-18,y+4,14,12,mx>=x+w-18 && mx<x+w-4 && my>=y+4 && my<y+16,false,0xff394e51,0xff476769);
                keys.add(new Key(x+w-35,y+4,14,()->help=!help));
                keys.add(new Key(x+w-18,y+4,14,this::onClose));
            }
            int v=y+23;
            String home=w<360?"":label("home");
            int u=button(b,t,x+7,v,home.isEmpty()?18:font.width(home)+24,"heading",home,0xff84ffe3,
                    ()->{if(!dimension.equals(current()))reset(os,current());view.centre=here();view.shiftX=view.shiftY=0;view.cut=4096;dirty=true;});
            int modeWidth=Math.max(font.width(label("surface")),font.width(label("caves")))+14;
            int layerWidth=0;
            for(int i=0;i<5;i++)layerWidth=Math.max(layerWidth,font.width(label("layer"+i))+14);
            int cutX=x+w-7-18-42-18;
            int available=cutX-u-12;
            modeWidth=Math.min(modeWidth,available/3);
            layerWidth=Math.min(layerWidth,available/3);
            u=button(b,t,u,v,Math.min(112,available-modeWidth-layerWidth),VisorArt.dimension(dimension),this::switchDimension);
            u=button(b,t,u,v,modeWidth,view.surface?label("surface"):label("caves"),()->{view.surface=!view.surface;cutChanged();});
            button(b,t,u,v,layerWidth,label("layer"+layer),this::changeLayer);
            button(b,t,cutX,v,18,"down","",0xff91d6c4,()->adjust(-2));
            String cut="Y "+(view.cut==4096?sliderMax():view.cut);
            t.draw(cutX+39-font.width(cut)/2,v+4,cut,0xff91d6c4);
            button(b,t,cutX+60,v,18,"up","",0xff91d6c4,()->adjust(2));
            int top=y+42;
            DesktopChrome.surface(b,"inset",x+5,top-2,w-10,view.h+4,0xff172428);
            boolean changed=false;
            if(render!=null && render.isDone()){
                var finished=render.join();render=null;
                if(renderedDimension.equals(dimension)){
                    back=front;front=finished;changed=true;
                }
            }
            if(dirty && render==null){
                if(version!=revision || pagesAt==null || view.centre.region().y()!=pagesAt.y()
                        || scene.size()>=SCENE_LIMIT && !view.centre.region().equals(pagesAt)){
                    version=revision;pagesAt=view.centre.region();reframe();
                    var personal=new HashMap<Point,Viewport.Style>();
                    if(!os)net.sprocketgames.mainframe.wear.VisorTrail.styles(dimension,(pos,icon,colour,name,visible)->
                            personal.putIfAbsent(new Point(pos.getX(),pos.getY(),pos.getZ()),new Viewport.Style(icon,colour,name,visible)));
                    styles=Map.copyOf(personal);
                }
                // One frame in flight. Only this screen touches the scene, and only between frames.
                var buffer=back;
                buffer.takeGeometry(front);
                buffer.shiftX=view.shiftX;buffer.shiftY=view.shiftY;
                buffer.centre=view.centre;buffer.scale=view.scale;
                buffer.styles=styles;
                buffer.heading=Math.toRadians(minecraft.player.getYRot());
                buffer.yaw=view.yaw;buffer.pitch=view.pitch;buffer.cut=view.cut;buffer.surface=view.surface;
                var point=player;var trail=!dimension.equals(routeDimension)?List.<Point>of():
                        flight && player!=null && !path.isEmpty()?List.of(player,path.getLast()):path;
                int overlay=layer;
                renderedDimension=dimension;
                var visible=scene;
                buffer.plan=plan;
                buffer.routeTint=VisorClient.routeTint();
                buffer.trailTint=VisorClient.trailTint();
                render=java.util.concurrent.CompletableFuture.supplyAsync(()->{
                    buffer.render(visible,point,trail,overlay);
                    return buffer;
                });
                dirty=false;
            }
            if(changed){
                if(layer==3 && player!=null && VisorClient.hud("machine_diagnostics")){
                    net.sprocketgames.mainframe.hardware.wiring.WirePicture.visor(0,(start,end,colour)->{
                        int n=Math.clamp((int)(start.distanceTo(end)*4),1,64);
                        for(int i=0;i<=n;i++){
                            var p=BlockPos.containing(start.lerp(end,(double)i/n));
                            var q=new Point(p.getX(),p.getY(),p.getZ());
                            if(q.y()<=front.cut && pages.containsKey(q.region()))front.pin(q,colour,1,null);
                        }
                    });
                }
                if(anchor!=null && !anchor.equals(selected) && anchor.y()<=front.cut)front.select(anchor,0x89dec7);
                if(selected!=null && selected.y()<=front.cut)front.select(selected,0xffcb69);
            }
            upload(x+7,top,view.w,view.h,front,changed);
            if(!help && !offline && !scene.isEmpty()){
                compass(b,t,x+30,top+23);
                scaleBar(b,t,x+16,top+view.h-10);
                elevation(b,mx,my);
            }
            if(!help && !offline && scene.isEmpty()){
                String message=label(initial?"loading":os?"empty_archive":"empty");
                t.draw(x+(w-font.width(message))/2,top+view.h/2+14,message,0xffb5ded4);
            }else if(help || offline){
                int line=top+11;
                String hint=label(help?"help":os?"offline_archive":"offline");
                var lines=font.split(Component.literal(hint),w-32);
                b.fill(x+10,top+6,w-20,Math.min(lines.size()*11+8,view.h-6),0xee1d3033);
                for(var piece:lines){
                    StringBuilder value=new StringBuilder();
                    piece.accept((idx,style,code)->{value.appendCodePoint(code);return true;});
                    if(line<top+view.h-9)t.draw(x+16,line,value.toString(),0xffb5ded4);
                    line+=11;
                }
            }
            var hover=overInstrument(mx,my)?null:front.pick(mx-x-7,my-top);
            if(hover!=null && hover.p().y()>ceiling())hover=null;
            String status=hover!=null?coordinates(hover.p())+"   "+mapName(hover)+(layer==2 && hover.terrain() && !hover.previous().isEmpty()?"   "+label("was")+" "+blockName(hover.previous()):""):coordinates(selected==null?view.centre:selected);
            String hint=tool==SURVEY?label("use6",surveyRange):info.isBlank()?label("use"+tool):info;
            if(timeout>minecraft.player.tickCount)hint=notice;
            if(scanProgress()>=0)hint=label("scanning");
            int footer=top+view.h;
            VisorArt.icon(b,hover!=null && hover.type()==ORE?"ore":"target",x+7,footer+4,0xff91d6c4);
            String controls=label("controls");
            String toolName=label("tool"+tool);
            if(w>=490)toolName=label("active_tool",toolName);
            int toolWidth=font.width(toolName)+24;
            boolean overTool=mx>=x+7 && mx<x+7+toolWidth && my>=footer+23 && my<footer+39;
            if(overTool && (cartography() || canSurvey()))hint=label("next_tool",label("tool"+nextTool()));
            else if(overSlider(mx,my))hint=label("cut_hint");
            else if(tool==1 && selected!=null && mx>=x+10+toolWidth && mx<x+24+toolWidth+font.width(label("mark"))
                    && my>=footer+23 && my<footer+39)hint=label("mark_hint",coordinates(selected));
            int space=w-30,controlWidth=font.width(controls);
            if(font.width(status)+controlWidth+12<=space){
                t.draw(x+w-8-controlWidth,footer+6,controls,0xff91d6c4);
                space-=controlWidth+12;
            }
            t.draw(x+22,footer+6,font.plainSubstrByWidth(status,Math.max(0,space)),0xffbce1dc);
            b.fill(x+7,footer+18,w-14,1,0xff47595b);
            v=footer+23;
            String glyph=switch(tool){case 1->"flag";case 2->"heading";case 3->"dimension";case 4,5->"crate";case SURVEY->"ore";default->"target";};
            if(cartography() || canSurvey())u=button(b,t,x+7,v,toolWidth,glyph,toolName,tool==2?0xff79c6ff:0xff91d6c4,this::changeTool);
            else{
                VisorArt.icon(b,"flag",x+11,v+2,0xff91d6c4);
                t.draw(x+25,v+4,toolName,0xffe0e8e2);
                u=x+10+toolWidth;
            }
            if(tool==2 && !path.isEmpty())u=button(b,t,u,v,Component.translatable("gui.cancel").getString(),()->{cancelRoute();dirty=true;info="";});
            if(tool==1 && selected!=null)u=button(b,t,u,v,label("mark"),()->{
                NativeMap.send(new MapPacket(os?"osmark":"mark",dimension,selected));info=label("marked");
            });
            if(tool==SURVEY && canSurvey()){
                int start=u;
                int width=Math.min(115,x+w-u-font.width(label("scan"))-25);
                u=selector(b,t,u,v,width);
                u=scanButton(b,t,u,v,font.width(label("scan"))+14);
                double progress=scanProgress();
                if(progress>=0)DesktopChrome.progress(b,start,v+17,u-start-3,3,progress,0xffffc570);
            }
            else choosing=scrolling=false;
            if(wrap){v+=22;u=x+7;}
            if(incoming()){
                String accept=label("accept",offer);
                u=button(b,t,u,v,Math.min(font.width(accept)+14,w/2-10),accept,()->{
                    NativeMap.send(new MapPacket("accept",offer,here()));offer="";
                });
            }
            if(os && (flags&8)!=0){
                u=button(b,t,u,v,label("upload"),()->NativeMap.send(new MapPacket("osupload","",here())));
            }
            if(cartography() && (flags&16)!=0){
                var people=peers();
                if(!people.isEmpty()){
                    String recipient=people.get(person%people.size());
                    int room=x+w-u-font.width(label("share"))-25;
                    u=button(b,t,u,v,Math.min(font.width(recipient)+14,Math.max(30,room)),recipient,()->person++);
                    u=button(b,t,u,v,label("share"),()->NativeMap.send(new MapPacket(os?"osshare":"share",recipient,here())));
                }
            }
            int availableHint=hintRow?w-16:x+w-u-12;
            String line=font.plainSubstrByWidth(hint,Math.max(0,availableHint));
            t.draw(x+w-8-font.width(line),v+(hintRow?22:4),line,0xff91d6c4);
            if(choosing)oreList(b,t);
        }
        private void compass(Box b,Text t,int cx,int cy){
            // North is -Z. Follow the displayed raster, even while the next frame is in flight.
            b.fill(cx-20,cy-20,41,41,0xb6101c21);
            b.fill(cx-20,cy-20,41,1,0xff4e8a84);
            b.fill(cx-20,cy+20,41,1,0xff4e8a84);
            for(int i=0;i<32;i++){
                double a=front.yaw+i*Math.PI/16;
                int dx=(int)Math.round(15*Math.sin(a)),dy=(int)Math.round(-15*Math.cos(a));
                if(i==0){
                    t.draw(cx+dx-font.width("N")/2,cy+dy-4,"N",0xffffc570);
                }else if(i>2 && i<30){
                    int size=i%8==0?3:1;
                    b.fill(cx+dx-size/2,cy+dy-size/2,size,size,size==3?0xff91d6c4:0xff60827f);
                }
            }
            double east=Math.sin(front.yaw),north=-Math.cos(front.yaw);
            for(int i=-9;i<=10;i++){
                int radius=(10-Math.abs(i))/3;
                int dx=(int)Math.round(east*i),dy=(int)Math.round(north*i);
                b.fill(cx+dx-radius,cy+dy-radius,2*radius+1,2*radius+1,i>0?0xffffc570:0xff80bbae);
            }
            b.fill(cx-1,cy-1,3,3,0xff233739);
        }
        private void scaleBar(Box b,Text t,int left,int base){
            int blocks=front.scale<=3?20:front.scale<=6?10:front.scale<=12?5:front.scale<=30?2:1;
            int width=(int)Math.round(blocks*front.scale);
            String caption=label(blocks==1?"one_block":"blocks",blocks);
            int colour=0xffa7c5c0;
            b.fill(left-4,base-19,Math.max(font.width(caption),width)+9,24,0xbd142226);
            t.draw(left,base-16,caption,colour);
            b.fill(left,base,width,1,colour);
            b.fill(left,base-4,1,5,colour);
            b.fill(left+width,base-4,1,5,colour);
            b.fill(left+width/2,base-2,1,3,colour);
        }
        private int sliderTop(){return y+54;}
        private int sliderLength(){return view.h-25;}
        private int sliderMax(){return view.surface?maxY:Math.max(minY,Math.min(maxY,view.centre.y()+2));}
        private boolean overSlider(double mx,double my){
            return mx>=x+w-23 && mx<x+w-7 && my>=sliderTop()-8 && my<=sliderTop()+sliderLength()+8;
        }
        private boolean overInstrument(double mx,double my){
            return overSlider(mx,my) || mx>=x+8 && mx<x+52 && my>=y+43 && my<y+87
                    || mx>=x+12 && mx<x+82 && my>=y+13+view.h && my<y+37+view.h;
        }
        private void elevation(Box b,int mx,int my){
            int left=x+w-16,top=sliderTop(),length=sliderLength();
            int high=sliderMax()+1;
            int level=Math.clamp(view.cut,minY,high);
            int handle=top+(int)Math.round((double)(high-level)*length/(high-minY));
            b.fill(left-6,top-7,13,length+15,0xc0152428);
            b.fill(left,top,1,length+1,0xff537574);
            b.fill(left,handle,1,top+length-handle+1,0xff8bcbbb);
            for(int i=0;i<=8;i++)b.fill(left-2,top+length*i/8,5,1,0xff789c96);
            b.fill(left-5,handle-4,11,9,0xff142226);
            b.fill(left-4,handle-3,9,7,sliding || overSlider(mx,my)?0xffb0eee1:0xff8bcbbb);
            b.fill(left-2,handle,5,1,0xff315052);
        }
        private void slide(double my){
            int high=sliderMax()+1;
            double fraction=Math.clamp((my-sliderTop())/sliderLength(),0,1);
            int level=high-(int)Math.round(fraction*(high-minY));
            int cut=level==high?4096:level;
            if(view.cut!=cut){view.cut=cut;cutChanged();}
        }
        private void cutChanged(){
            if(selected!=null && selected.y()>ceiling()){
                selected=null;
                info="";
            }
            dirty=true;
        }
        private int ceiling(){
            return view.surface?view.cut:Math.min(view.cut,view.centre.y()+2);
        }
        public boolean release(int button){
            if(scrolling){scrolling=false;return true;}
            if(button!=0)return false;
            if(sliding){
                sliding=false;visiblePages=List.of();version=-1;dirty=true;return true;
            }
            var hit=pendingPick;
            pendingPick=null;
            if(hit==null || hit.p().y()>ceiling() || offline)return false;
            return select(hit);
        }
        private void adjust(int delta){
            view.cut=(view.cut==4096?view.centre.y():view.cut)+delta;
            view.centre=new Point(view.centre.x(),view.cut-1,view.centre.z());cutChanged();
        }
        @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
            if(choosing){
                offset=Math.clamp(offset-(int)Math.signum(dy),0,Math.max(0,minerals.size()-listRows));
                return true;
            }
            if(!inMap(mx,my))return false;
            view.zoom(mx-x-7,my-y-42,dy);
            dirty=true;return true;
        }
        private double turnSign;
        public boolean drag(int button,double mx,double my,double dx,double dy){
            if(choosing){
                if(scrolling && minerals.size()>listRows)scrollOre(my);
                return true;
            }
            if(compactSurvey)return false;
            if(sliding && button==0){slide(my);return true;}
            if(button==0 && pendingPick!=null){
                if(Math.abs(mx-pressX)<2 && Math.abs(my-pressY)<2)return true;
                pendingPick=null;
                dx=mx-pressX;dy=my-pressY;
            }
            if(my<y+42 || my>=y+42+view.h)return false;
            if(button==0){
                view.yaw+=turnSign*dx*.014;
                view.pitch=Math.clamp(view.pitch+dy*.013,-1.45,1.55);
            }else if(button==1)view.pan(dx,dy);
            else return false;
            dirty=true;return true;
        }
        public boolean click(double mx,double my,int button){
            if(choosing){
                if(button==0 && mx>=listX && mx<listX+listWidth && my>=listY && my<listY+listRows*18){
                    if(mx>=listX+listWidth-7 && minerals.size()>listRows){
                        grab=my>=thumbY() && my<thumbY()+thumb()?(int)my-thumbY():thumb()/2;
                        scrolling=true;scrollOre(my);return true;
                    }
                    material=offset+(int)(my-listY)/18;
                    preferredOre=minerals.get(material).key();
                    NativeMap.send(new MapPacket("select_ore",preferredOre,here()));
                }
                choosing=scrolling=false;
                return true;
            }
            if(button!=0)return button==1 && inMap(mx,my);
            pendingPick=null;
            for(var k:keys)if(mx>=k.x && mx<k.x+k.w && my>=k.y && my<k.y+16){k.click.run();return true;}
            if(compactSurvey || help || offline || scene.isEmpty())return false;
            if(overSlider(mx,my)){sliding=true;slide(my);return true;}
            if(overInstrument(mx,my))return false;
            var hit=front.pick((int)mx-x-7,(int)my-y-42);
            if(!inMap(mx,my))return false;
            pressX=mx;pressY=my;
            // Keep the grabbed side for the whole gesture, including inverted views.
            turnSign=(my<y+42+view.h*.5?1:-1)*(view.pitch<0?-1:1);
            if(hit!=null && hit.p().y()<=ceiling())pendingPick=hit;
            return true;
        }
        private boolean select(Spot hit){
            if(tool==2 && routing!=null)return true;
            selected=hit.p();dirty=true;info=tool==1?label("mark_hint",coordinates(selected)):"";
            if(tool==2){
                cancelRoute();
                if(player==null){routing=null;info=label("away");return true;}
                var start=player;
                routeDimension=dimension;
                routeName=hit.type()==MARK && !mapName(hit).isBlank()?mapName(hit):label("route")+"  X"+selected.x()+" Y"+selected.y()+" Z"+selected.z();
                if(minecraft.player!=null && (minecraft.player.getAbilities().flying || minecraft.player.isFallFlying())){
                    flight=true;
                    path=List.of(start,hit.terrain()?selected.plus(0,1,0):selected);
                    info=label("flight");
                    return true;
                }
                var snapshot=List.copyOf(pages.values());
                routing=java.util.concurrent.CompletableFuture.supplyAsync(()->Atlas.route(snapshot,start,hit,NativeMap::routeFloor));
                info=label("routing");
            }
            if(tool>=3 && tool!=SURVEY){
                if(anchor==null || other!=null){anchor=selected;other=null;info=label(tool==3?"second":"next");}
                else{other=selected;measure();}
            }
            return true;
        }
        private void measure(){
            long dx=Math.abs(anchor.x()-other.x()),dy=Math.abs(anchor.y()-other.y()),dz=Math.abs(anchor.z()-other.z());
            info=switch(tool){
                case 4 -> label("area",dx+1,dz+1,(dx+1)*(dz+1));
                case 5 -> label("volume",dx+1,dz+1,dy+1,(dx+1)*(dz+1)*(dy+1));
                default -> label("measurement",String.format(Locale.ROOT,"%.1f",Math.sqrt(dx*dx+dy*dy+dz*dz)));
            };
        }
    }
}
