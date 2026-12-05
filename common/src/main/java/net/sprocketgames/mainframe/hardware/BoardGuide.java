package net.sprocketgames.mainframe.hardware;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.sprocketgames.mainframe.client.ScreenFrame;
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
    int stage,layer=-1,materialPage;
    BoardLayout.Cell selected;
    float yaw,pitch=DEFAULT_PITCH,zoom=1,panX,panY;
    boolean materials;
    int left=8,top=66,right,bottom;
    private final List<Button> controls=new ArrayList<>(), choices=new ArrayList<>();
    private Button fill, model, materialTab;
    private int footerTop;
    private String menu="";
    private int menuX,menuY,menuWidth;
    private record RuleLine(FormattedCharSequence text,int color) {}
    private List<RuleLine> customRules=List.of();
    private int ruleScroll;
    private List<FormattedCharSequence> footerTitle=List.of(),footerBody=List.of();
    final Map<String,Block> blocks=new HashMap<>();
    final Map<BlockPos,BlockState> states=new HashMap<>();
    BoardGuide(BoardLayout layout, BlockPos anchor, Screen parent) {
        super(tr("guide"));
        this.layout=layout;
        yaw=openingYaw(layout);
        this.anchor=anchor;
        this.parent=parent;
        for(var block:BuiltInRegistries.BLOCK){
            var id=BuiltInRegistries.BLOCK.getKey(block);
            if(id.getNamespace().equals("mainframe"))blocks.put(id.getPath(),block);
        }
        prepare();
    }
    void prepare() {
        states.clear();
        for(var cell:layout.cells){
            var block=switch(cell.id()){
                case "minecraft:water" -> net.minecraft.world.level.block.Blocks.WATER;
                case "minecraft:lava" -> net.minecraft.world.level.block.Blocks.LAVA;
                default -> blocks.get(cell.id());
            };
            states.put(cell.pos(),cell.state(block));
        }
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
    void action(BoardPacket.Action action){transmit(new BoardPacket(action,anchor,anchor,layout.ordinal(),stage));}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        controls.clear();choices.clear();
        left=Math.clamp(width/3,96,224);
        right=width-8;updateFooter();
        {
            var rules=new ArrayList<RuleLine>();
            addRuleHeading(rules,tr("rules_title"));
            addRules(rules,tr("rules_"+layout.topic),ScreenFrame.TEXT);
            addRuleHeading(rules,tr("example_title"));
            addRules(rules,tr("example_"+layout.key()),ScreenFrame.TEXT);
            if(layout.wholeComputer()){
                addRuleHeading(rules,tr("setup_title"));
                addRules(rules,tr("setup"),ScreenFrame.TEXT);
            }
            customRules=List.copyOf(rules);
            ruleScroll=Math.min(ruleScroll,Math.max(0,customRules.size()-ruleLines()));
        }
        int content=width-24;
        int layoutW=Math.min(content*2/5,font.width(tr("layout",tr(layout.key())))+19);
        var stageName=stage==0?tr("all"):tr(BoardLayout.Stage.values()[stage-1].name().toLowerCase(Locale.ROOT));
        int stageW=Math.min(content*2/5,font.width(tr("stage",stageName))+19);
        var layerName=layer<0?tr("all"):Component.literal(Integer.toString(layer));
        int layerW=Math.min(content-layoutW-stageW,font.width(tr("layer",layerName))+19);
        button(width-23,3,17,tr("close"),this::onClose);
        var layouts=button(8,26,layoutW,tr("layout",tr(layout.key())).append(" ▾"),()->openMenu("layout"));
        var stages=button(12+layoutW,26,stageW,tr("stage",stageName).append(" ▾"),()->openMenu("stage"));
        var layers=button(16+layoutW+stageW,26,layerW,tr("layer",layerName).append(" ▾"),()->openMenu("layer"));
        layouts.active=layout.examples().size()>1;
        stages.active=layout.wholeComputer();
        layers.active=layout.height>1;
        model=button(8,46,font.width(tr("model"))+16,tr("model"),()->{materials=false;rebuildWidgets();});
        materialTab=button(12+model.getWidth(),46,font.width(tr("materials"))+16,tr("materials"),()->{materials=true;rebuildWidgets();});
        int resetW=font.width(tr("reset"))+16;
        button(width-8-resetW,46,resetW,tr("reset"),()->{reset();updateFooter();rebuildWidgets();}).active=!materials;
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
        if(menu.equals("layout")){
            buildMenu(layouts,layout.examples(),value->tr(value.key()),value->{
                layout=value;stage=0;selected=null;materialPage=0;ruleScroll=0;reset();prepare();
            });
        }else if(menu.equals("stage")){
            var available=new ArrayList<Integer>();
            available.add(0);
            for(int i=1;i<=BoardLayout.Stage.values().length;i++){
                int stage=i;
                if(layout.cells.stream().anyMatch(c->c.inStage(stage)))available.add(i);
            }
            buildMenu(stages,available,value->value==0?tr("all"):tr(BoardLayout.Stage.values()[value-1].name().toLowerCase(Locale.ROOT)),value->{
                stage=value;selected=null;
            });
        }else if(menu.equals("layer")){
            var available=java.util.stream.IntStream.range(-1,layout.height).boxed().toList();
            buildMenu(layers,available,value->value<0?tr("all"):Component.literal(value.toString()),value->{
                layer=value;
                if(selected!=null && !visible(selected))selected=null;
            });
        }
    }
    private void openMenu(String name){menu=menu.equals(name)?"":name;rebuildWidgets();}
    private <T> void buildMenu(Button anchor,List<T> options,java.util.function.Function<T,Component> title,java.util.function.Consumer<T> choose){
        menuWidth=Math.min(width-16,Math.max(anchor.getWidth(),options.stream().mapToInt(option->font.width(title.apply(option))+16).max().orElse(0)));
        menuX=Math.min(anchor.getX(),width-menuWidth-8);menuY=44;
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
                control==model?!materials:control==materialTab && materials,false);
        if(!choices.isEmpty()){
            surface.rect(menuX,menuY,menuWidth,choices.size()*16+4,ScreenFrame.ACCENT);
            for(var choice:choices)ScreenFrame.button(surface,font,choice,mx,my,null,false,true);
        }
    }
    void reset(){yaw=openingYaw(layout);pitch=DEFAULT_PITCH;panX=0;panY=0;zoom=1;layer=-1;}
    boolean visible(BoardLayout.Cell c){return states.containsKey(c.pos()) && (layer<0 || c.pos().getY()<=layer) && (c.inStage(stage)
            || c.id().equals("hardware_connector") && c.stages().contains(BoardLayout.Stage.CPU) && stage>2);}
    record Camera(Matrix4f view,Matrix4f projection) {
        Matrix4f viewProjection(){return new Matrix4f(projection).mul(view);}
    }
    private record Frame(float width,float height,float centerX,float centerY) {}
    private BoardLayout framedLayout;
    private Frame frame;

    static float openingYaw(BoardLayout layout){
        return layout.previewFront().toYRot();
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
        var view=view(layout,openingYaw(layout),DEFAULT_PITCH);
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
        var key=selected!=null?selected.id():stage>0?BoardLayout.Stage.values()[stage-1].name().toLowerCase(Locale.ROOT):"";
        var title=selected==null?tr(layout==BoardLayout.CUSTOM?"custom_example":layout.key())
                :selected.fluidSource()?states.get(selected.pos()).getBlock().getName()
                :Component.translatable("block.mainframe."+selected.id());
        var body=selected==null && stage==0?tr("inspect_example"):
                selected!=null && selected.fluidSource()?Component.empty():Component.translatable("mainframe.hint."+key);
        int available=Math.max(1,width-20);
        footerTitle=font.split(selected==null?title:title.append("  +"+selected.pos().toShortString()),available);
        footerBody=font.split(body,available);
        int footerHeight=13+10*(footerTitle.size()+footerBody.size());
        footerTop=height-36;
        bottom=Math.max(top+32,footerTop-footerHeight);
    }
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
                paint.draw(font.plainSubstrByWidth(name,Math.max(10,countEdge-left-font.width(quantity)-20)),left+8,y,ScreenFrame.TEXT);
                paint.draw(count,countEdge-font.width(count),y,ScreenFrame.MUTED);
                y+=13;
            }
        }
        int y=bottom+3;
        for(var line:footerTitle){paint.draw(line,10,y,0xff7fe3cf);y+=10;}
        y+=2;
        for(var line:footerBody){
            if(y+9>=footerTop-4)break;
            paint.draw(line,10,y,0xffe2e9e4);y+=10;
        }
        var hint=tr(materials?"scroll_materials":"mouse");
        paint.draw(font.plainSubstrByWidth(hint.getString(),width-16),8,footerTop,0xffa5bbb8);
    }
}
