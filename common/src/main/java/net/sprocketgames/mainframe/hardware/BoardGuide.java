package net.sprocketgames.mainframe.hardware;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.core.Thermoelectric;
import net.sprocketgames.mainframe.client.ActionTone;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Model-view transform and cell picking adapted from Universal Multiblock Viewer. All Rights Reserved. */
abstract class BoardGuide extends Screen {
    static final Vector3f KEY_LIGHT=new Vector3f(-.45f,.85f,1).normalize();
    static final Vector3f FILL_LIGHT=new Vector3f(.85f,.25f,.65f).normalize();
    static final int SELECTION_COLOR=0xff80ffe3;
    private static final float DEFAULT_PITCH=32;
    final BlockPos anchor;
    private final Screen parent;
    BoardLayout layout;
    int layer=-1,materialPage;
    BoardLayout.Cell selected;
    float yaw,pitch=DEFAULT_PITCH,zoom=1,panX,panY;
    boolean materials;
    int left=8,top=66,right,bottom;
    private final List<Button> controls=new ArrayList<>(), choices=new ArrayList<>();
    private Button fill, model, materialTab;
    private final Set<Button> selectedGuides=new HashSet<>();
    private final Map<Button,List<String>> wrappedTitles=new IdentityHashMap<>();
    private int footerTop,footerScroll;
    private String menu="";
    private int menuX,menuY,menuWidth;
    private record RuleLine(FormattedCharSequence text,int color) {}
    private List<RuleLine> customRules=List.of();
    private int ruleScroll;
    private List<FormattedCharSequence> footerTitle=List.of(),footerBody=List.of();
    final Map<String,Block> blocks=new HashMap<>();
    final Map<BlockPos,BlockState> states=new HashMap<>(), flows=new HashMap<>();
    BoardGuide(BoardLayout layout, BlockPos anchor, Screen parent) {
        super(tr("guide"));
        this.layout=layout;
        reset();
        this.anchor=anchor;
        this.parent=parent;
        for(var block:BuiltInRegistries.BLOCK){
            var id=BuiltInRegistries.BLOCK.getKey(block);
            if(id.getNamespace().equals("mainframe"))blocks.put(id.getPath(),block);
        }
        prepare();
    }
    private BlockPos feedPreview;
    void prepare() {
        feedPreview=layout.feedPreview(BoardLayout.Stage.CHAMBER_SHELL.ordinal()+1);
        states.clear();flows.clear();
        for(var cell:layout.cells){
            if(layer>=0 && cell.pos().getY()>layer)continue;
            var block=switch(cell.id()){
                case "minecraft:water" -> net.minecraft.world.level.block.Blocks.WATER;
                case "minecraft:lava" -> net.minecraft.world.level.block.Blocks.LAVA;
                default -> blocks.get(cell.id());
            };
            var state=cell.state(block);
            // The inventory renderer has no world neighbours. Keep the connected housing for picking
            // and draw the normal animated fluid model over it.
            if(cell.id().equals("coolant_pipe") && CpuParts.Pipe.directional(state)){
                flows.put(cell.pos(),state);
                state=block.defaultBlockState();
            }
            states.put(cell.pos(),state);
        }
        if(layout.thermal())net.sprocketgames.mainframe.hardware.power.ThermalPreview.connect(states,layer);
        var empty=net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        var world=net.minecraft.world.level.EmptyBlockGetter.INSTANCE;
        states.replaceAll((pos,state)->{
            if (!(state.getBlock() instanceof ConnectedPart part)) return state;
            for (var face:net.minecraft.core.Direction.values()) {
                var adjacent=pos.relative(face);
                state=part.connect(state,face,states.getOrDefault(adjacent,empty),world,adjacent);
            }
            return state;
        });
    }
    static MutableComponent tr(String key,Object... args){return Component.translatable("mainframe.board."+key,args);}
    static void receive(BoardPacket packet) {
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        if(packet.action()==BoardPacket.Action.OPEN)mc.setScreen(new NativeGuide(BoardLayout.values()[packet.layout()],packet.anchor(),null));
        else BoardOverlay.receive(packet);
    }
    abstract void transmit(BoardPacket packet);
    void action(BoardPacket.Action action){transmit(new BoardPacket(action,anchor,anchor,layout.ordinal(),0));}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        controls.clear();choices.clear();
        selectedGuides.clear();
        wrappedTitles.clear();
        int tabsY=guideSelectors();
        top=tabsY+20;
        left=Math.clamp(width/3,96,224);
        right=width-8;updateFooter();
        {
            var rules=new ArrayList<RuleLine>();
            addRuleHeading(rules,tr("example_title"));
            addRules(rules,tr("example_"+layout.key()),ScreenFrame.TEXT);
            addRuleHeading(rules,tr("rules_title"));
            var ruleKey="rules_"+layout.topic;
            addRules(rules,layout.topic.equals("thermoelectric_generator")?tr(ruleKey,Thermoelectric.MAX_OUTPUT):tr(ruleKey),ScreenFrame.TEXT);
            if(layout.liquidCooled())addRules(rules,tr("find_cooling"),ScreenFrame.MUTED);
            if(layout.wholeComputer()){
                addRuleHeading(rules,tr("setup_title"));
                addRules(rules,tr("setup"),ScreenFrame.TEXT);
            }
            customRules=List.copyOf(rules);
            ruleScroll=Math.min(ruleScroll,Math.max(0,customRules.size()-ruleLines()));
        }
        button(width-23,3,17,tr("close"),this::onClose);
        model=button(8,tabsY,font.width(tr("model"))+16,tr("model"),()->{materials=false;rebuildWidgets();});
        materialTab=button(12+model.getWidth(),tabsY,font.width(tr("materials"))+16,tr("materials"),()->{materials=true;rebuildWidgets();});
        int resetW=font.width(tr("reset"))+12;
        int resetX=width-8-resetW;
        button(resetX,tabsY,resetW,tr("reset"),()->{reset();prepare();updateFooter();rebuildWidgets();}).active=!materials;
        int layerX=materialTab.getX()+materialTab.getWidth()+4;
        var layerName=layer<0?tr("all"):Component.literal(Integer.toString(layer));
        var label=tr("layer",layerName).append(" \u25be");
        var layers=button(layerX,tabsY,Math.min(resetX-layerX-4,font.width(label)+12),label,()->openMenu("layer"));
        layers.active=!materials && layout.height>1;
        int y=height-21;
        int x=width-8;
        if(anchor!=null && layout.wholeComputer() && layout!=BoardLayout.CUSTOM){
            int fw=font.width(tr("fill"))+16;
            fill=button(x-fw,y,fw,tr("fill"),()->{action(BoardPacket.Action.CONFIRM);onClose();});
            x-=fw+4;
            int pw=font.width(tr("preview_button"))+16;
            button(x-pw,y,pw,tr("preview_button"),()->{action(BoardPacket.Action.PREVIEW);onClose();});
        }else fill=null;
        var use=tr(layout==BoardLayout.CUSTOM?"use_custom":"use");
        if(anchor!=null && layout.wholeComputer())button(8,y,font.width(use)+16,use,()->{action(BoardPacket.Action.APPLY);onClose();});
        if(menu.equals("layer")){
            var available=java.util.stream.IntStream.range(-1,layout.height)
                    .filter(index->index<0 || layout.cells.stream().anyMatch(c->c.pos().getY()==index))
                    .boxed().toList();
            buildMenu(layers,available,value->value<0?tr("all"):Component.literal(value.toString()),value->{
                layer=value;prepare();
                if(selected!=null && !visible(selected))selected=null;
            });
        }
    }
    private void chooseGuide(BoardLayout value){
        layout=value;selected=null;materialPage=0;ruleScroll=0;reset();prepare();
    }
    private int guideSelectors(){
        int next=selectorRows(layout.sections(),26,true);
        return layout.variants().isEmpty()?next:selectorRows(layout.variants(),next,false);
    }
    private MutableComponent selectorName(BoardLayout value,boolean primary){
        return tr(layout.selectorKey(value,primary));
    }

    private int selectorRows(List<BoardLayout> layouts,int y,boolean primary){
        int room=width-16-3*(layouts.size()-1);
        var labels=new LinkedHashMap<BoardLayout,List<String>>();
        boolean wrap=layouts.stream().mapToInt(v->font.width(selectorName(v,primary))+8).sum()>room;
        for(var value:layouts){
            String name=selectorName(value,primary).getString();
            var lines=wrap?List.of(name.split(" ",2)):List.of(name);
            labels.put(value,lines);
            room-=lines.stream().mapToInt(font::width).max().orElseThrow()+8;
        }
        if(room<0 && layouts.size()>1){
            int mid=layouts.size()/2;
            int next=selectorRows(layouts.subList(0,mid),y,primary);
            return selectorRows(layouts.subList(mid,layouts.size()),next,primary);
        }
        int height=wrap?25:16;
        int x=8,remaining=labels.size();
        for(var entry:labels.entrySet()){
            var value=entry.getKey();
            var lines=entry.getValue();
            var name=selectorName(value,primary);
            int pad=room/remaining--;
            int w=lines.stream().mapToInt(font::width).max().orElseThrow()+8+pad;
            var tab=addWidget(Button.builder(wrap?Component.empty():name,b->{
                if(value!=layout){chooseGuide(value);rebuildWidgets();}
            }).bounds(x,y,w,height).createNarration(defaultTitle->name).build());
            controls.add(tab);
            if(wrap)wrappedTitles.put(tab,lines);
            if(value==(primary?layout.section():layout))selectedGuides.add(tab);
            room-=pad;
            x+=w+3;
        }
        return y+height+4;
    }
    private void openMenu(String name){menu=menu.equals(name)?"":name;rebuildWidgets();}
    private <T> void buildMenu(Button anchor,List<T> options,java.util.function.Function<T,Component> title,java.util.function.Consumer<T> choose){
        menuWidth=Math.min(width-16,Math.max(anchor.getWidth(),options.stream().mapToInt(option->font.width(title.apply(option))+16).max().orElse(0)));
        menuX=Math.min(anchor.getX(),width-menuWidth-8);menuY=Math.min(anchor.getY()+18,height-options.size()*16-6);
        for(var control:controls)removeWidget(control);
        int y=menuY+2;
        for(var option:options){
            var choice=Button.builder(title.apply(option),b->{menu="";choose.accept(option);rebuildWidgets();}).bounds(menuX+2,y,menuWidth-4,16).build();
            choices.add(addWidget(choice));y+=16;
        }
        if(!choices.isEmpty())setFocused(choices.getFirst());
    }
    @Override public void onClose(){
        if(!menu.isEmpty()){menu="";rebuildWidgets();}else minecraft.setScreen(parent);
    }
    private void addRules(List<RuleLine> rules,Component text,int color){
        for(var line:font.split(text,left-34))rules.add(new RuleLine(line,color));
    }
    private void addRuleHeading(List<RuleLine> rules,Component title){
        if(!rules.isEmpty())rules.add(new RuleLine(FormattedCharSequence.EMPTY,ScreenFrame.TEXT));
        addRules(rules,title.copy().withStyle(ChatFormatting.BOLD),ScreenFrame.ACCENT);
    }
    private int ruleLines(){return Math.max(1,(bottom-top-16)/10);}
    private Button button(int x,int y,int w,Component name,Runnable run) {
        var control=addWidget(Button.builder(name,b->run.run()).bounds(x,y,w,16).build());
        controls.add(control);return control;
    }
    void background(ScreenFrame.Surface surface){
        ScreenFrame.base(surface,width,height,getTitle().getString());
        surface.rect(left,top,right-left,bottom-top,ScreenFrame.FIELD);
        surface.rect(left,top-1,right-left,1,ScreenFrame.LINE);
        {
            surface.rect(8,top,left-14,bottom-top,ScreenFrame.FIELD);
            surface.rect(left-10,top,1,bottom-top,ScreenFrame.LINE);
        }
        surface.rect(8,footerTop-4,width-16,1,ScreenFrame.LINE);
        if(materials){
            surface.rect(left+1,top+1,right-left-2,17,0xff34474a);
            drawTrack(surface,right-7,top+20,bottom-top-22,materialPage,maxMaterialPage(),materialRows());
        }
        drawTrack(surface,width-14,bottom+2,footerTop-bottom-8,footerScroll,footerMax(),footerRows());
        drawTrack(surface,left-18,top+1,bottom-top-15,ruleScroll,Math.max(0,customRules.size()-ruleLines()),ruleLines());
    }
    private static void drawTrack(ScreenFrame.Surface surface,int x,int y,int length,int offset,int max,int rows){
        if(max==0 || length<8)return;
        int thumb=Math.max(7,length*rows/(rows+max));
        surface.rect(x,y,5,length,0xff223136);
        surface.rect(x,y+(length-thumb)*offset/max,5,thumb,ScreenFrame.ACCENT);
    }
    void chrome(ScreenFrame.Surface surface,int mx,int my){
        for(var control:controls)ScreenFrame.button(surface,font,control,mx,my,control==fill?ActionTone.REMOVE:null,
                control==model?!materials:control==materialTab && materials || selectedGuides.contains(control),false,
                selectedGuides.contains(control)?ScreenFrame.ACCENT:0);
        wrappedTitles.forEach((tab,lines)->{
            int y=tab.getY()+(tab.getHeight()-lines.size()*10)/2+1;
            for(var line:lines){
                surface.text(line,tab.getX()+(tab.getWidth()-font.width(line))/2,y,
                        selectedGuides.contains(tab)?ScreenFrame.ACCENT:ScreenFrame.TEXT);
                y+=10;
            }
        });
        if(!choices.isEmpty()){
            surface.rect(menuX,menuY,menuWidth,choices.size()*16+4,ScreenFrame.ACCENT);
            for(var choice:choices)ScreenFrame.button(surface,font,choice,mx,my,null,false,true);
        }
    }
    private float openingPitch(){
        return layout.wholeComputer() || layout==BoardLayout.COOLING_LOOP || layout==BoardLayout.THERMAL_STATION || layout==BoardLayout.STEAM_POWER ? 52 : DEFAULT_PITCH;
    }
    void reset(){yaw=openingYaw(layout);pitch=openingPitch();panX=0;panY=0;zoom=1;layer=-1;}
    boolean visible(BoardLayout.Cell c){return states.containsKey(c.pos()) && (layer<0 || c.pos().getY()<=layer);}
    record Camera(Matrix4f view,Matrix4f projection) {
        Matrix4f viewProjection(){return new Matrix4f(projection).mul(view);}
    }
    private record Frame(float width,float height,float centerX,float centerY) {}
    private BoardLayout framedLayout;
    private Frame frame;

    static float openingYaw(BoardLayout layout){
        return switch(layout){
            case TANK_CIRCULATION, COMBUSTION_CHAMBER, THERMAL_ARRAY -> -30;
            default -> layout.previewFront().toYRot();
        };
    }

    static Matrix4f view(BoardLayout layout,float yaw,float pitch){
        // Keep the camera at least four bounding radii away, even for narrow, tall layouts.
        var extent=new Vector3f(layout.width,layout.height,layout.depth);
        float distance=2*extent.length();
        return new Matrix4f().translation(0,0,-distance)
                .rotateX((float)Math.toRadians(pitch)).rotateY((float)Math.toRadians(yaw))
                .translate(-layout.width*.5f,-layout.height*.5f,-layout.depth*.5f);
    }
    private Frame defaultFrame(){
        if(framedLayout==layout)return frame;
        if(layout.cells.isEmpty())return new Frame(1,1,0,0);

        // Frame the opening angle once per layout. Dragging changes only the view matrix.
        var view=view(layout,openingYaw(layout),openingPitch());
        var corner=new Vector3f();
        float minX=Float.POSITIVE_INFINITY,maxX=Float.NEGATIVE_INFINITY;
        float minY=Float.POSITIVE_INFINITY,maxY=Float.NEGATIVE_INFINITY;
        for(var cell:layout.cells){
            var pos=cell.pos();
            for(int i=0;i<8;i++){
                corner.set(pos.getX()+(i&1),pos.getY()+((i>>1)&1),pos.getZ()+((i>>2)&1));
                view.transformPosition(corner);
                float x=corner.x/-corner.z,y=corner.y/-corner.z;
                minX=Math.min(minX,x);
                maxX=Math.max(maxX,x);
                minY=Math.min(minY,y);
                maxY=Math.max(maxY,y);
            }
        }
        frame=new Frame(maxX-minX,maxY-minY,(minX+maxX)*.5f,(minY+maxY)*.5f);
        framedLayout=layout;
        return frame;
    }
    Camera camera(){
        var frame=defaultFrame();
        float w=Math.max(1,right-left),h=Math.max(1,bottom-top);
        float focal=zoom*.9f*Math.min(w/frame.width(),h/frame.height());
        float shiftX=2*(panX-focal*frame.centerX())/w,shiftY=-2*(panY+focal*frame.centerY())/h;
        var projection=new Matrix4f().translation(shiftX,shiftY,0)
                .perspective((float)(2*Math.atan(h/(2*focal))),w/h,.5f,128);
        return new Camera(view(layout,yaw,pitch),projection);
    }

    boolean inside(double x,double y){return x>=left && x<right && y>=top && y<bottom;}
    GuideFluidView fluidView(){
        var visibleStates=new HashMap<BlockPos,BlockState>();
        for(var cell:layout.cells)if(visible(cell))visibleStates.put(cell.pos(),states.get(cell.pos()));
        return new GuideFluidView(Map.copyOf(visibleStates),layout.height);
    }
    VoxelShape outline(BlockPos pos){
        var state=states.get(pos);
        if(state.is(net.minecraft.world.level.block.Blocks.WATER) || state.is(net.minecraft.world.level.block.Blocks.LAVA))
            return state.getFluidState().getShape(fluidView(),pos);
        return state.getShape(EmptyBlockGetter.INSTANCE,pos);
    }
    boolean pick(double x,double y,int button) {
        if(!menu.isEmpty()){menu="";rebuildWidgets();return true;}
        if(button!=0 || materials)return false;
        selected=null;
        if(!inside(x,y)){updateFooter();return false;}
        var inverse=camera().viewProjection().invert();
        float ndcX=(float)(2*(x-left)/(right-left)-1),ndcY=(float)(1-2*(y-top)/(bottom-top));
        var near=inverse.transformProject(new Vector3f(ndcX,ndcY,-1));
        var far=inverse.transformProject(new Vector3f(ndcX,ndcY,1));
        var start=new Vec3(near.x,near.y,near.z);
        var end=new Vec3(far.x,far.y,far.z);
        double closest=Double.POSITIVE_INFINITY;
        for(var cell:layout.cells){
            if(!visible(cell))continue;
            var hit=outline(cell.pos()).clip(start,end,cell.pos());
            if(hit==null)continue;
            double distance=hit.getLocation().distanceToSqr(start);
            if(distance<closest){closest=distance;selected=cell;}
        }
        updateFooter();
        return true;
    }
    boolean drag(double x,double y,int button,double dx,double dy){
        if(!inside(x,y)||materials)return false;
        if(button==0){yaw+=dx*.4f;pitch=Math.clamp((float)(pitch+dy*.4f),-80,85);}
        else if(button==1){panX+=dx;panY+=dy;} else return false;
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(y>=bottom && y<footerTop && footerMax()>0){
            footerScroll=Math.clamp(footerScroll-(int)Math.signum(dy),0,footerMax());
            return true;
        }
        if(x>=8 && x<left && y>=top && y<bottom && customRules.size()>ruleLines()){
            ruleScroll=Math.clamp(ruleScroll-(int)Math.signum(dy),0,customRules.size()-ruleLines());
            return true;
        }
        if(!inside(x,y))return false;
        if(materials)materialPage=Math.clamp(materialPage-(int)Math.signum(dy),0,maxMaterialPage());
        else zoom=Math.clamp((float)(zoom*Math.pow(1.15,dy)),.4f,5f);
        return true;
    }
    private int materialRows(){return Math.max(1,(bottom-top-22)/13);}
    private int maxMaterialPage(){return Math.max(0,layout.materials.size()-materialRows());}
    interface Text {
        void draw(FormattedCharSequence text,int x,int y,int color);
        default void draw(String text,int x,int y,int color){
            draw(Component.literal(text).getVisualOrderText(),x,y,color);
        }
    }
    private void updateFooter(){
        var key=selected!=null?selected.id():"";
        var title=selected==null?tr(layout==BoardLayout.CUSTOM?"custom_example":layout.key())
                :selected.fluidSource()?states.get(selected.pos()).getBlock().getName()
                :Component.translatable("block.mainframe."+key);
        var body=selected==null?tr("inspect_example"):
                selected!=null && selected.fluidSource()?Component.empty():Component.translatable("mainframe.hint."+key);
        if(selected!=null && selected.pos().equals(feedPreview))body=tr("optional_feed");
        int available=Math.max(1,width-30);
        footerTitle=font.split(selected==null?title:title.append("  +"+selected.pos().toShortString()),available);
        footerBody=font.split(body,available);
        footerTop=height-(anchor!=null && layout.wholeComputer()?36:15);
        bottom=footerTop-Math.clamp((footerTop-top)/3,32,62);
        footerScroll=0;
    }
    private int footerRows(){return Math.max(1,(footerTop-bottom-8)/10);}
    private int footerMax(){return Math.max(0,footerTitle.size()+footerBody.size()-footerRows());}
    void labels(Text paint){
        {
            int y=top+3;
            for(var line:customRules.stream().skip(ruleScroll).limit(ruleLines()).toList()){
                paint.draw(line.text(),12,y,line.color());
                y+=10;
            }
            if(customRules.size()>ruleLines())paint.draw(tr("custom_scroll").getVisualOrderText(),12,bottom-12,0xffa5bbb8);
        }
        if(materials){
            materialPage=Math.min(materialPage,maxMaterialPage());
            String quantity=tr("quantity").getString();
            int countEdge=right-13;
            paint.draw(tr("part").getString(),left+8,top+6,ScreenFrame.TEXT);
            paint.draw(quantity,countEdge-font.width(quantity),top+6,ScreenFrame.TEXT);
            int y=top+22,skip=materialPage;
            for(var item:layout.materials.entrySet()){
                if(skip-->0)continue;
                if(y+10>bottom)break;
                String key=item.getKey().startsWith("minecraft:")?"item.minecraft."+item.getKey().substring(10):"block.mainframe."+item.getKey();
                String name=Component.translatable(key).getString(),count=Integer.toString(item.getValue());
                paint.draw(font.plainSubstrByWidth(name,Math.max(10,countEdge-left-font.width(layout.thermal()?count:quantity)-20)),left+8,y,ScreenFrame.TEXT);
                paint.draw(count,countEdge-font.width(count),y,ScreenFrame.MUTED);
                y+=13;
            }
        }
        for(int i=0;i<footerRows();i++){
            int index=footerScroll+i;
            if(index>=footerTitle.size()+footerBody.size())break;
            boolean title=index<footerTitle.size();
            paint.draw(title?footerTitle.get(index):footerBody.get(index-footerTitle.size()),10,bottom+3+i*10,
                    title?0xff7fe3cf:0xffe2e9e4);
        }
        var hint=tr(materials?"scroll_materials":"mouse");
        paint.draw(font.plainSubstrByWidth(hint.getString(),width-16),8,footerTop,0xffa5bbb8);
    }
}
