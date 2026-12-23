package net.sprocketgames.mainframe.hardware.wiring;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.client.ControlText;
import net.sprocketgames.mainframe.wear.VisorClient;

public final class WirePicture {
    public interface TraceDisplay { void line(Vec3 start,Vec3 end,int color); }
    public interface EquipmentDisplay {void show(Vec3 point,String label,int colour);}
    public static void equipment(EquipmentDisplay display){
        var world=Minecraft.getInstance().level;
        if(cached==null || lastWorld.get()!=world || world==null)return;
        int budget=12;
        var seen=new java.util.HashSet<BlockPos>();
        for(var wire:cached.leads()){
            if(!wire.highlighted())continue;
            if(!VisorClient.enabled(switch(wire.kind()){
                case POWER,POWER_PATCH->"power_cables";
                case DISPLAY,DISPLAY_PATCH,LEGACY_FIBRE_DISPLAY->"display_cables";
                default->"data_cables";
            }))continue;
            for(int i=0;i<2;i++){
                var dir=i==0?wire.start():wire.end();
                if(dir==null)continue;
                var tip=i==0?wire.points().getFirst():wire.points().getLast();
                var pos=BlockPos.containing(tip.add(-.2*dir.getStepX(),-.2*dir.getStepY(),-.2*dir.getStepZ()));
                if(!seen.add(pos) || !world.hasChunkAt(pos))continue;
                var state=world.getBlockState(pos);
                if(state.isAir())continue;
                String name=state.getBlock().getName().getString();
                display.show(pos.getCenter(),name,wire.signal()==2?0xffff6868:0xffb7eee0);
                if(--budget==0)return;
            }
        }
    }
    public static void visor(TraceDisplay display){visor(0,display);}
    public static void visor(int category,TraceDisplay display){
        if(cached==null || lastWorld.get()!=Minecraft.getInstance().level)return;
        int budget=384;
        for(var wire:cached.leads()){
            if(!wire.highlighted())continue;
            int type=switch(wire.kind()){
                case POWER,POWER_PATCH->2;
                case DISPLAY,DISPLAY_PATCH,LEGACY_FIBRE_DISPLAY->3;
                default->1;
            };
            if(category>0 && category!=type)continue;
            if(category<0 && !VisorClient.enabled(switch(type){case 1->"data_cables";case 2->"power_cables";default->"display_cables";}))continue;
            int color=switch(wire.kind()){
                case POWER,POWER_PATCH->0xffe4655c;
                case DISPLAY,DISPLAY_PATCH,LEGACY_FIBRE_DISPLAY->0xff65dcc3;
                case FIBRE->0xffbf99f8;
                default->0xffeca261;
            };
            var path=wire.points();
            boolean active=category<0 && wire.signal()==1 && VisorClient.enabled("activity");
            if(wire.signal()==2)color=0xffff5454;
            long tick=active?Minecraft.getInstance().level.getGameTime():0;
            for(int i=1;i<path.size() && budget>0;i++,budget--)
                display.line(path.get(i-1),path.get(i),active && (i-tick/2)%6==0?0xfff9ffef:color);
            if(budget==0)return;
        }
    }

    record Segment(Vec3 start,Vec3 end,int color) {}
    record PlugFace(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {}
    record Mesh(List<PlugFace> faces, AABB bounds) {
        static Mesh of(List<PlugFace> faces,List<Vec3> points){
            // Bound every bend. Both endpoints can be off screen while the middle is visible.
            var first=points.getFirst();
            double minX=first.x,minY=first.y,minZ=first.z,maxX=first.x,maxY=first.y,maxZ=first.z;
            for(var point:points){
                minX=Math.min(minX,point.x);minY=Math.min(minY,point.y);minZ=Math.min(minZ,point.z);
                maxX=Math.max(maxX,point.x);maxY=Math.max(maxY,point.y);maxZ=Math.max(maxZ,point.z);
            }
            // Four pixels of clearance include the jacket, plugs and router light.
            return new Mesh(List.copyOf(faces),new AABB(minX,minY,minZ,maxX,maxY,maxZ).inflate(4*PIXEL));
        }
    }
    private static final double PIXEL = 1 / 16d;
    private static final double PLUG_DEPTH = CableGeometry.PLUG / PIXEL;
    private static WeakReference<ClientLevel> lastWorld=new WeakReference<>(null);
    private static long tracesExpireAt;
    private static List<Segment> traces=List.of();
    private static Map<WireView.Span,Mesh> meshes=Map.of();
    private static CablePreview.View lastPreview;
    private static Vec3 previewCamera;
    private static List<PlugFace> previewMesh=List.of();
    private static List<Segment> obstruction=List.of();

    private static WeakReference<ClientLevel> aimWorld=new WeakReference<>(null);
    private static WireView.Aim aim;
    private static long aimExpires;
    private static long nextReverseHint;
    private static BlockPos outlined;
    private static int outlineColor;
    private static int outlineSelection=-1;
    private static List<WireView.RearSockets> outlineBanks=List.of();
    private static List<Segment> outline=List.of();
    private static WireView.Snapshot cached;
    private static int emphasis=-1;

    static void levelChanged(ClientLevel next){
        // A snapshot for the new level may arrive before the first client tick.
        if(next==null || lastWorld.get()!=next){
            lastWorld.clear();
            cached=null;
            traces=List.of();
            meshes=Map.of();
        }
        if(next==null || aimWorld.get()!=next){
            aimWorld.clear();
            aim=null;
        }
        outlined=null;
        outlineBanks=List.of();
        outline=List.of();
        lastPreview=null;
        previewCamera=null;
        previewMesh=List.of();
        obstruction=List.of();
    }

    static void receive(WireView.Snapshot picture) {
        var current=Minecraft.getInstance().level;
        if(current==null || !WireRenderer.dimension(current).equals(picture.dimension()))return;
        var player=Minecraft.getInstance().player;
        if(player==null)return;
        int selected=picture.toolState()&15;
        int family=picture.toolState()>>>4;
        tracesExpireAt=current.getGameTime()+75;
        if(lastWorld.get()==current && picture.equals(cached) && emphasis==picture.toolState())return;
        cached=picture;emphasis=picture.toolState();
        var hidden=new ArrayList<Segment>();
        for(var c:picture.cells()) {
            int column=c.color()&3,row=c.color()>>2;
            var p=c.pos().getCenter().add((column-1.5)*.07,(c.domain()==CableRoutes.Domain.DISPLAY?.18:c.domain()==CableRoutes.Domain.POWER?0:-.18)+(((row+column)&3)-1.5)*.05,(row-1.5)*.07);
            int color=0xff000000 | DyeColor.byId(c.color()).getTextureDiffuseColor();
            if(c.color()!=selected || c.domain().ordinal()!=family){
                color=0xff000000 | (((color>>16&255)*2/3+32)<<16) | (((color>>8&255)*2/3+32)<<8) | ((color&255)*2/3+32);
            }else{
                int r=(color>>16)&255,g=(color>>8)&255,b=color&255;
                color=0xff000000 | (Math.min(255,r+40)<<16) | (Math.min(255,g+40)<<8) | Math.min(255,b+40);
            }
            if(c.domain()==CableRoutes.Domain.POWER){
                hidden.add(new Segment(p.add(-.06,0,0),p.add(.06,0,0),color));
            }else if(c.domain()==CableRoutes.Domain.DISPLAY){
                hidden.add(new Segment(p.add(-.06,0,0),p.add(0,.07,0),color));
                hidden.add(new Segment(p.add(0,.07,0),p.add(.06,0,0),color));
            }else hidden.add(new Segment(p.add(0,-.06,0),p.add(0,.06,0),color));
            for(var f:Direction.values()){
                int bit=1<<f.ordinal();
                if((c.sides()&bit)!=0)hidden.add(new Segment(p,p.add(f.getStepX()*.5,f.getStepY()*.5,f.getStepZ()*.5),color));
            }
            for(var tap:c.taps()){
                var socket=tap.total()>0?RearSocketLayout.centre(c.pos(),tap.face(),tap.total(),tap.slot())
                        :c.pos().getCenter().add(PortGeometry.normal(tap.face()).scale(.5));
                hidden.add(new Segment(p,socket,color));
            }
        }
        var previous=lastWorld.get()==current?meshes:Map.<WireView.Span,Mesh>of();
        var next=new HashMap<WireView.Span,Mesh>();
        for(var span:picture.leads()) {
            var known=previous.get(span);
            if(known==null){
                var faces=new ArrayList<PlugFace>();
                var points=span.points();
                var kind=span.kind();
                if(span.start()!=null)plug(faces,points.getFirst(),span.start(),kind);
                if(span.end()!=null)plug(faces,points.getLast(),span.end(),kind);
                CableMesh.body(faces,points,span.before(),span.after(),span.kind(),null,null);
                known=Mesh.of(faces,points);
            }
            next.put(span,known);
        }
        lastWorld=new WeakReference<>(current);
        traces=List.copyOf(hidden);meshes=next;
    }

    private static void plug(List<PlugFace> faces, Vec3 tip, Direction face, CableKind kind) {
        var normal = PortGeometry.normal(face);
        var right = JackFixtureBlock.right(face).scale(PIXEL);
        var up = JackFixtureBlock.up(face).scale(PIXEL);
        if(kind.domain==CableRoutes.Domain.POWER && face.getAxis().isVertical()){
            right=new Vec3(-right.z,0,right.x);
            up=new Vec3(-up.z,0,up.x);
        }
        var depth = normal.scale(PIXEL);
        var base = tip.subtract(normal.scale(PIXEL*PLUG_DEPTH));
        var body = base.add(depth.scale(.12));
        var collar = base.add(depth.scale(.49));
        plugPart(faces, base, right.scale(.65), up.scale(.44), depth.scale(.12), 0xff464842);
        plugPart(faces, body, right.scale(.52), up.scale(.35), depth.scale(.37), kind.domain==CableRoutes.Domain.POWER?0xffa44442:kind.display()?0xff537582:0xff777166);
        plugPart(faces, body.subtract(up.scale(.39)), right.scale(.28), up.scale(.07), depth.scale(.42), kind.domain==CableRoutes.Domain.POWER?0xffcc7267:kind.display()?0xff87b6bb:0xff908570);
        plugPart(faces, collar, right.scale(.28), up.scale(.23), depth.scale(PLUG_DEPTH - .49), 0xff424b4b);
    }

    private static void plugPart(List<PlugFace> faces, Vec3 back, Vec3 halfWidth, Vec3 halfHeight,
                                 Vec3 extrusion, int color) {
        var bottomLeft = back.subtract(halfWidth).subtract(halfHeight);
        var bottomRight = back.add(halfWidth).subtract(halfHeight);
        var topRight = back.add(halfWidth).add(halfHeight);
        var topLeft = back.subtract(halfWidth).add(halfHeight);
        var a = bottomLeft.add(extrusion);
        var b = bottomRight.add(extrusion);
        var c = topRight.add(extrusion);
        var d = topLeft.add(extrusion);
        faces.add(new PlugFace(a, d, c, b, color));
        faces.add(new PlugFace(topLeft, topRight, c, d, shade(color, 1.15)));
        faces.add(new PlugFace(bottomLeft, a, b, bottomRight, shade(color, .70)));
        faces.add(new PlugFace(bottomLeft, topLeft, d, a, shade(color, .92)));
        faces.add(new PlugFace(bottomRight, b, c, topRight, shade(color, .82)));
    }

    static int shade(int color, double light) {
        return 0xff000000 | Math.min(255,(int)((color >> 16 & 255)*light)) << 16
                | Math.min(255,(int)((color >> 8 & 255)*light)) << 8 | Math.min(255,(int)((color & 255)*light));
    }

    static String socketFault(WireMap.Port port,int context) {
        var world=Minecraft.getInstance().level;
        return aim!=null && world!=null && world==aimWorld.get() && aim.context()==context &&
                world.getGameTime()<aimExpires && aim.pos().equals(port.pos()) && aim.port()==port.index()
                ? aim.fault() : null;
    }
    static void receiveAim(WireView.Aim result){
        var client=Minecraft.getInstance();
        var world=client.level;
        if(world==null || !WireRenderer.dimension(world).equals(result.dimension()))return;
        long now=world.getGameTime();
        if("reverse_hint".equals(result.fault()) && (aimWorld.get()!=world || !result.equals(aim) || now>=nextReverseHint)
                && client.screen==null && client.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(result.pos())){
            client.gui.setOverlayMessage(Component.translatable("mainframe.wire.reverse_hint",
                    ControlText.sneak(client.options.keyShift,true),ControlText.action(client.options.keyUse,false)),false);
            nextReverseHint=now+40;
        }
        aimWorld=new WeakReference<>(world);aim=result;aimExpires=now+16;
    }

    record Target(BlockPos pos,CableRoutes.Domain domain,HardwareBlocks.TraceJoin trace) {}

    static String pipeHint(){
        var mc=Minecraft.getInstance();
        if(mc.level==null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || !mc.level.hasChunkAt(hit.getBlockPos())
                || !HardwareBlocks.coolantPipeClass().isInstance(mc.level.getBlockState(hit.getBlockPos()).getBlock()))return null;
        var join=HardwareBlocks.pipeJoin(mc.level,hit);
        if(join==null)return net.minecraft.network.chat.Component.translatable("mainframe.wire.pipe_edge").getString();
        if(join.closed() && join.mixed())return net.minecraft.network.chat.Component.translatable("mainframe.wire.pipe_mixed").getString();
        return net.minecraft.network.chat.Component.translatable(join.closed()?"mainframe.wire.pipe_join":"mainframe.wire.pipe_cut",
                net.minecraft.network.chat.Component.translatable("mainframe.wire.pipe_"+join.side().getSerializedName())).getString();
    }

    static Target target(){
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.screen!=null || mc.player.isSpectator()
                || !mc.player.getMainHandItem().is(WireRegistration.TOOL.get())
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || !mc.level.hasChunkAt(hit.getBlockPos()))return null;
        var pos=hit.getBlockPos();
        var state=mc.level.getBlockState(pos);
        if(HardwareBlocks.coolantPipeClass().isInstance(state.getBlock()))return null;
        if(HardwareBlocks.isTrace(state)){
            var join=HardwareBlocks.traceJoin(mc.level,state,hit);
            return join==null?null:new Target(pos,null,join);
        }
        var selected=Wiring.family(mc.player.getMainHandItem(),mc.player.getOffhandItem());
        var domain=Wiring.targetDomain(mc.level,pos,state,selected);
        if(domain==null || Wiring.mountedDistributor(state) && mc.player.getOffhandItem().isEmpty())return null;
        return new Target(Wiring.overlayWall(pos,state),domain,null);
    }

    static String confirmed(BlockPos target){
        var mc=Minecraft.getInstance();
        if(target==null || mc.player==null || mc.level==null || mc.level!=aimWorld.get() || aim==null
                || mc.level.getGameTime()>=aimExpires || !target.equals(aim.pos()) || "none".equals(aim.fault())
                || aim.context()!=WireView.context(mc.player))return null;
        return aim.fault();
    }

    static int occupiedRearSocket(){
        var target=target();
        if(target==null || target.trace()!=null || confirmed(target.pos())==null)return -1;
        var player=Minecraft.getInstance().player;
        var eye=player.getEyePosition();
        var view=player.getViewVector(1);
        double nearest=Double.POSITIVE_INFINITY;
        int selected=-1;
        for(var bank:aim.rear()){
            var face=bank.mount();
            int slot=RearSocketLayout.hit(target.pos(),face,bank.total(),eye,view,Math.min(8,player.blockInteractionRange()));
            if(slot<0)continue;
            double distance=RearSocketLayout.centre(target.pos(),face,bank.total(),slot).distanceToSqr(eye);
            if(distance>=nearest)continue;
            nearest=distance;
            selected=(bank.occupied()&(1<<slot))==0 ? -1
                    : DisconnectCable.REAR+face.ordinal()*RearSocketLayout.MAX_SLOTS+slot;
        }
        return selected;
    }

    static List<Segment> targetOutline(){
        var target=target();
        if(target==null || target.trace()!=null)return List.of();
        var pos=target.pos();
        var fault=confirmed(pos);
        var banks=fault==null?List.<WireView.RearSockets>of():aim.rear();
        boolean inspect=fault==null || !banks.isEmpty() && ("lane_installed".equals(fault) || "rear_stub_place".equals(fault));
        int tint=inspect?0xffc5cbd2:fault.isEmpty()?0xff77ffa7:0xffff745f;
        int selection=banks.isEmpty()?-1:aim.port();
        if(pos.equals(outlined) && selection==outlineSelection && tint==outlineColor && banks.equals(outlineBanks))return outline;
        outlined=pos.immutable();outlineSelection=selection;outlineColor=tint;outlineBanks=banks;
        var lines=new ArrayList<>(outlineBox(pos,tint));
        for(var bank:banks)rearSockets(lines,pos,bank,selection);
        outline=List.copyOf(lines);
        return outline;
    }
    private static void rearSockets(List<Segment> lines,BlockPos wall,WireView.RearSockets bank,int selection){
        var face=bank.mount();
        var right=JackFixtureBlock.right(face);
        var up=JackFixtureBlock.up(face);
        var halfWidth=right.scale(RearSocketLayout.HALF_WIDTH);
        var halfHeight=up.scale(RearSocketLayout.HALF_HEIGHT);
        for(int i=0;i<bank.total();i++){
            var p=RearSocketLayout.centre(wall,face,bank.total(),i);
            var a=p.subtract(halfWidth).subtract(halfHeight);var b=p.add(halfWidth).subtract(halfHeight);
            var c=p.add(halfWidth).add(halfHeight);var d=p.subtract(halfWidth).add(halfHeight);
            boolean used=(bank.occupied()&(1<<i))!=0;
            boolean hovered=selection==face.ordinal()*RearSocketLayout.MAX_SLOTS+i;
            int tint=hovered?0xffeffff9:used?0xffffb961:0xff78ead2;
            lines.add(new Segment(a,b,tint));lines.add(new Segment(b,c,tint));
            lines.add(new Segment(c,d,tint));lines.add(new Segment(d,a,tint));
            int pending=bank.pendingColour(i);
            if(pending>=0){
                int cable=0xff000000 | DyeColor.byId(pending).getTextureDiffuseColor();
                var tip=RearSocketLayout.stubTip(wall,face,bank.total(),i);
                lines.add(new Segment(p,tip,cable));
                lines.add(new Segment(tip.subtract(right.scale(.025)),tip.add(right.scale(.025)),cable));
            }else if(used)lines.add(new Segment(p.subtract(halfWidth),p.add(halfWidth),0xffffb961));
        }
    }
    static String hudFault(BlockPos pos){
        String fault=confirmed(pos);
        return "lane_installed".equals(fault) && !aim.rear().isEmpty()?null:fault;
    }
    static Component concealedControls(){
        var options=Minecraft.getInstance().options;
        return Component.translatable("mainframe.wire.concealed_controls",ControlText.sneak(options.keyShift,true),
                ControlText.action(options.keyUse,true),ControlText.action(options.keyUse,false));
    }
    static List<Segment> outlineBox(BlockPos pos,int tint){
        return outlineBox(new net.minecraft.world.phys.AABB(pos).deflate(.04),tint);
    }
    static List<Segment> outlineBox(net.minecraft.world.phys.AABB box,int tint){
        var a=new Vec3(box.minX,box.minY,box.minZ);
        double dx=box.getXsize(),dy=box.getYsize(),dz=box.getZsize();
        var lines=new ArrayList<Segment>(12);
        for(int i=0;i<8;i++)for(int bit=1;bit<=4;bit*=2)if((i&bit)==0){
            var from=a.add((i&1)*dx,((i>>1)&1)*dy,((i>>2)&1)*dz);
            lines.add(new Segment(from,from.add(bit==1?dx:0,bit==2?dy:0,bit==4?dz:0),tint));
        }
        return List.copyOf(lines);
    }

    static List<Segment> clipOutline(){
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.screen!=null || mc.player.isSpectator()
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK)return List.of();
        var pos=hit.getBlockPos();
        var state=mc.level.getBlockState(pos);
        if(state.getBlock() instanceof CableFittings.Clip){
            var face=state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
            int site=ClipGrid.selected(mc.level,state,pos,hit.getLocation());
            boolean fitting=mc.player.getMainHandItem().is(WireRegistration.CLIP.get().asItem());
            boolean routing=CableKind.of(mc.player.getMainHandItem())!=null || CableKind.of(mc.player.getOffhandItem())!=null;
            boolean busy=routing && mc.level.getBlockEntity(pos) instanceof NativeClips clips && (clips.occupied&1<<site)!=0;
            return outlineBox(ClipGrid.bounds(pos,face,site).inflate(.003),fitting || busy?0xffff8172:0xff98eddb);
        }
        var stack=mc.player.getMainHandItem();
        if(!stack.is(WireRegistration.CLIP.get().asItem())){
            stack=mc.player.getOffhandItem();
            if(!stack.is(WireRegistration.CLIP.get().asItem()))return List.of();
        }
        var face=hit.getDirection();
        var mount=pos.relative(face);
        if(!mc.level.hasChunkAt(mount) || !ClipGrid.supported(mc.level,pos))return List.of();
        var other=mc.level.getBlockState(mount);
        boolean adding=other.getBlock() instanceof CableFittings.Clip;
        if(adding?other.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)!=face:!other.isAir())return List.of();
        int mask=adding?ClipGrid.mask(mc.level,mount,other):0;
        int selected=ClipGrid.nearest(mount,hit.getLocation(),face,ClipGrid.MASK);
        int tint=Integer.bitCount(mask)>=ClipGrid.MAX || (mask & 1<<selected)!=0?0xffff8172:0xff98eddb;
        var lines=new ArrayList<Segment>();
        var axis=ClipGrid.along(face,false);
        var cross=ClipGrid.along(face,true);
        var normal=PortGeometry.normal(face);
        for(int i=0;i<ClipGrid.SITES;i++){
            var point=ClipGrid.centre(mount,face,i).subtract(normal.scale(1.4/16));
            lines.add(new Segment(point.subtract(axis.scale(.047)),point.add(axis.scale(.047)),0xff799b9c));
        }
        var centre=ClipGrid.centre(mount,face,selected);
        var frame=ClipMesh.frame(cross,axis,CablePreview.outlineTurn(mount,face,selected));
        var corners=new Vec3[8];
        for(var part:frame.parts()){
            for(int i=0;i<8;i++){
                corners[i]=centre.add(frame.x().scale(((i&1)==0?part.x():part.xx())/16))
                        .add(frame.y().scale(((i&2)==0?part.y():part.yy())/16))
                        .subtract(normal.scale(((i&4)==0?part.z():part.zz())/16));
                for(int bit=1;bit<=4;bit<<=1)
                    if((i&bit)!=0)lines.add(new Segment(corners[i^bit],corners[i],tint));
            }
        }
        return lines;
    }

    static List<Segment> jackOutline(){
        var mc=Minecraft.getInstance();
        var world=mc.level;
        if(world==null || mc.player==null || mc.screen!=null || mc.player.isSpectator()
                || world!=aimWorld.get() || aim==null || aim.context()<WireView.PATCH_CONTEXT
                || aim.context()!=WireView.cableContext(mc.player) || world.getGameTime()>=aimExpires
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || !aim.pos().equals(hit.getBlockPos()) || !world.hasChunkAt(hit.getBlockPos()))return List.of();
        var state=world.getBlockState(hit.getBlockPos());
        if(!(state.getBlock() instanceof JackFixtureBlock) && !LegacySockets.precision(state)
                && !CableRoutes.machine(state) && !CableRoutes.displaySocket(state) && !PowerSockets.endpoint(state))return List.of();
        var domain=WireView.aimDomain(aim.context());
        var port=Wiring.targetPort(state,hit,domain);
        if(port==null || port.index()!=aim.port() || !aim.fault().isEmpty())return List.of();
        int anchor=CableGeometry.socketAnchor(state,port);
        if(anchor<0)return List.of();
        var face=PortGeometry.face(port,anchor);
        var centre=PortGeometry.tip(port,anchor).add(PortGeometry.normal(face).scale(.005));
        var right=JackFixtureBlock.right(face).scale(JackFixtureBlock.JACK_RADIUS);
        var up=JackFixtureBlock.up(face).scale(JackFixtureBlock.JACK_RADIUS);
        var a=centre.subtract(right).subtract(up);
        var b=centre.add(right).subtract(up);
        var c=centre.add(right).add(up);
        var d=centre.subtract(right).add(up);
        int tint=domain==CableRoutes.Domain.POWER?0xffff8580:domain==CableRoutes.Domain.DISPLAY?0xff83e0ef:0xff88ffcd;
        return List.of(new Segment(a,b,tint),new Segment(b,c,tint),new Segment(c,d,tint),new Segment(d,a,tint));
    }

    private static boolean current() {
        var client=Minecraft.getInstance();var world=lastWorld.get();
        // Physical cables persist until a replacement snapshot (including an empty one) or a level change.
        return client.player!=null && world!=null && client.level==world;
    }

    static List<List<PlugFace>> surfaces(Vec3 camera,Frustum frustum) {
        var layers=new ArrayList<List<PlugFace>>();
        if(current()){
            for(var entry:meshes.entrySet()){
                var span=entry.getKey();
                if(span.points().getFirst().distanceToSqr(camera)>48*48)continue;
                var mesh=entry.getValue();
                if(frustum!=null && !frustum.isVisible(mesh.bounds()))continue;
                layers.add(mesh.faces());
                if(span.kind().domain==CableRoutes.Domain.NETWORK){
                    routerLight(layers,span.points().getFirst(),span.start());
                    routerLight(layers,span.points().getLast(),span.end());
                }
            }
        }
        var view=CablePreview.current();
        if(view!=lastPreview || view!=null && (previewCamera==null || previewCamera.distanceToSqr(camera)>4)){
            lastPreview=view;previewCamera=camera;
            var faces=new ArrayList<PlugFace>();
            obstruction=List.of();
            if(view!=null){
                var markers=new ArrayList<Segment>();
                var points=view.plan().points();
                var world=Minecraft.getInstance().level;
                var kind=view.kind();
                if(!points.isEmpty() && world!=null){
                    var start=view.start();
                    if(start!=null && points.getFirst().distanceToSqr(camera)<48*48 && world.hasChunkAt(start.pos())){
                        var anchor=CableGeometry.socketAnchor(world.getBlockState(start.pos()),start);
                        if(anchor>=0)plug(faces,points.getFirst(),PortGeometry.face(start,anchor),kind);
                    }
                    var end=view.destination();
                    if(end!=null && points.getLast().distanceToSqr(camera)<48*48 && world.hasChunkAt(end.pos())){
                        var anchor=CableGeometry.socketAnchor(world.getBlockState(end.pos()),end);
                        if(anchor>=0)plug(faces,points.getLast(),PortGeometry.face(end,anchor),kind);
                    }
                    CableMesh.draft(faces,markers,view,world,camera);
                }
                if(view.plan().blocked()!=null)markers.addAll(outlineBox(view.plan().blocked(),0xffed4b39));
                obstruction=List.copyOf(markers);
            }
            previewMesh=List.copyOf(faces);
        }
        if(!previewMesh.isEmpty())layers.add(previewMesh);
        return layers;
    }

    private static void routerLight(List<List<PlugFace>> layers,Vec3 tip,Direction face) {
        if(face==null || !face.getAxis().isHorizontal())return;
        var normal=PortGeometry.normal(face);
        var pos=BlockPos.containing(tip.subtract(normal.scale(.12)));
        var seat=Vec3.atLowerCornerOf(pos).add(LegacySockets.routerSocketCentre(face));
        if(tip.distanceToSqr(seat.add(normal.scale(CableGeometry.PLUG+.003)))>1e-6)return;
        var world=Minecraft.getInstance().level;
        if(world==null || !world.hasChunkAt(pos) || !CableRoutes.id(world.getBlockState(pos)).equals("mainframe:network_router"))return;
        var right=JackFixtureBlock.right(face);
        var centre=seat.add(normal.scale(.003)).add(right.scale(2.45*PIXEL)).add(0,1.48*PIXEL,0);
        var halfWidth=right.scale(.48*PIXEL);
        var halfHeight=new Vec3(0,.26*PIXEL,0);
        layers.add(List.of(new PlugFace(centre.subtract(halfWidth).subtract(halfHeight),
                centre.subtract(halfWidth).add(halfHeight),centre.add(halfWidth).add(halfHeight),
                centre.add(halfWidth).subtract(halfHeight),0xff84b6a5)));
    }

    static List<Segment> obstruction() { return obstruction; }

    static List<Segment> visible(boolean concealed) {
        if(!concealed || !current() || Minecraft.getInstance().level.getGameTime()>=tracesExpireAt)return List.of();
        return Minecraft.getInstance().player.getMainHandItem().is(WireRegistration.TOOL.get())
                ? traces : List.of();
    }
}
