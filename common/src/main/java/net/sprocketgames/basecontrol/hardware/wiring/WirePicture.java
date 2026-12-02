package net.sprocketgames.basecontrol.hardware.wiring;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.basecontrol.hardware.HardwareBlocks;

final class WirePicture {
    record Segment(Vec3 start,Vec3 end,int color) {}
    record PlugFace(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {}
    private static final double PIXEL = 1 / 16d;
    private static final double PLUG_DEPTH = .75;
    private static WeakReference<ClientLevel> lastWorld=new WeakReference<>(null);
    private static long expires;
    private static List<Segment> traces=List.of(),leads=List.of();
    private static List<PlugFace> plugs=List.of();

    private static WeakReference<ClientLevel> aimWorld=new WeakReference<>(null);
    private static WireView.Aim aim;
    private static long aimExpires;
    private static BlockPos outlined;
    private static int outlineColor;
    private static List<Segment> outline=List.of();
    private static WireView.Snapshot cached;
    private static int emphasis=-1;
    static void receive(WireView.Snapshot picture) {
        var current=Minecraft.getInstance().level;
        if(current==null || !WireRenderer.dimension(current).equals(picture.dimension()))return;
        var player=Minecraft.getInstance().player;
        if(player==null)return;
        int selected=picture.toolState()&15;
        boolean display=(picture.toolState()&16)!=0;
        expires=current.getGameTime()+75;
        if(lastWorld.get()==current && picture.equals(cached) && emphasis==selected+(display?16:0))return;
        cached=picture;emphasis=selected+(display?16:0);
        var hidden=new ArrayList<Segment>();var exposed=new ArrayList<Segment>();
        var plugFaces=new ArrayList<PlugFace>();
        for(var c:picture.cells()) {
            int column=c.color()&3,row=c.color()>>2;
            var p=c.pos().getCenter().add((column-1.5)*.07,(c.display()?.13:-.13)+(((row+column)&3)-1.5)*.05,(row-1.5)*.07);
            int color=0xff000000 | DyeColor.byId(c.color()).getTextureDiffuseColor();
            if(c.color()!=selected || c.display()!=display){
                color=0xff000000 | (((color>>16&255)*2/3+32)<<16) | (((color>>8&255)*2/3+32)<<8) | ((color&255)*2/3+32);
            }else{
                int r=(color>>16)&255,g=(color>>8)&255,b=color&255;
                color=0xff000000 | (Math.min(255,r+40)<<16) | (Math.min(255,g+40)<<8) | Math.min(255,b+40);
            }
            if(c.display()){
                hidden.add(new Segment(p.add(-.06,0,0),p.add(0,.07,0),color));
                hidden.add(new Segment(p.add(0,.07,0),p.add(.06,0,0),color));
            }else hidden.add(new Segment(p.add(0,-.06,0),p.add(0,.06,0),color));
            for(var f:Direction.values()){
                int bit=1<<f.ordinal();
                if((c.sides()&bit)!=0)hidden.add(new Segment(p,p.add(f.getStepX()*.5,f.getStepY()*.5,f.getStepZ()*.5),color));
                if((c.taps()&bit)!=0){
                    var wallFace=c.pos().getCenter().add(f.getStepX()*.5,f.getStepY()*.5,f.getStepZ()*.5);
                    hidden.add(new Segment(p,wallFace,color));
                }
            }
        }
        for(var span:picture.leads()) {
            var shape=new WireMap.Lead(new WireMap.Port(span.a(),span.aFace()),new WireMap.Port(span.b(),span.bFace()),
                    span.display()?CableRoutes.Domain.DISPLAY:CableRoutes.Domain.NETWORK,null,false,span.startAnchor(),span.endAnchor());
            int color=span.display()?0xff48cdbc:0xffd99254;
            var from=plug(plugFaces,shape.from(),shape.startFace(),span.startAnchor(),span.display());
            var end=plug(plugFaces,shape.to(),shape.endFace(),span.endAnchor(),span.display());
            for(int i=1;i<=PatchShape.SEGMENTS;i++) {
                var to=i==PatchShape.SEGMENTS?end:PatchShape.point(shape,i);
                exposed.add(new Segment(from,to,color));from=to;
            }
        }
        lastWorld=new WeakReference<>(current);expires=current.getGameTime()+75;
        traces=List.copyOf(hidden);leads=List.copyOf(exposed);plugs=List.copyOf(plugFaces);
    }

    private static Vec3 plug(List<PlugFace> faces, Vec3 anchor, Direction face, int packedAnchor, boolean display) {
        if (!PortGeometry.isJackAnchor(packedAnchor)) return anchor;
        var normal = PortGeometry.normal(face);
        var right = JackFixtureBlock.right(face).scale(PIXEL);
        var up = JackFixtureBlock.up(face).scale(PIXEL);
        var depth = normal.scale(PIXEL);
        var base = anchor.subtract(normal.scale(.003));
        var body = base.add(depth.scale(.12));
        var collar = base.add(depth.scale(.49));
        plugPart(faces, base, right.scale(.65), up.scale(.44), depth.scale(.12), 0xff464842);
        plugPart(faces, body, right.scale(.52), up.scale(.35), depth.scale(.37), display?0xff537582:0xff777166);
        plugPart(faces, body.subtract(up.scale(.39)), right.scale(.28), up.scale(.07), depth.scale(.42), display?0xff87b6bb:0xff908570);
        plugPart(faces, collar, right.scale(.28), up.scale(.23), depth.scale(PLUG_DEPTH - .49), 0xff424b4b);
        return anchor.add(depth.scale(PLUG_DEPTH));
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

    private static int shade(int color, double light) {
        return 0xff000000 | (int)((color >> 16 & 255) * light) << 16
                | (int)((color >> 8 & 255) * light) << 8 | (int)((color & 255) * light);
    }
    static void receiveAim(WireView.Aim result){
        var world=Minecraft.getInstance().level;
        if(world==null || !WireRenderer.dimension(world).equals(result.dimension()))return;
        aimWorld=new WeakReference<>(world);aim=result;aimExpires=world.getGameTime()+16;
    }

    record Target(BlockPos pos,CableRoutes.Domain domain,HardwareBlocks.TraceJoin trace) {}

    static Target target(){
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.screen!=null || mc.player.isSpectator()
                || !mc.player.getMainHandItem().is(WireRegistration.TOOL.get())
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || !mc.level.hasChunkAt(hit.getBlockPos()))return null;
        var pos=hit.getBlockPos();
        var state=mc.level.getBlockState(pos);
        if(HardwareBlocks.isTrace(state)){
            var join=HardwareBlocks.traceJoin(mc.level,state,hit);
            return join==null?null:new Target(pos,null,join);
        }
        var selected=Wiring.family(mc.player.getMainHandItem(),mc.player.getOffhandItem());
        var domain=Wiring.targetDomain(mc.level,pos,state,selected);
        return domain==null?null:new Target(pos,domain,null);
    }

    static String confirmed(BlockPos target){
        var mc=Minecraft.getInstance();
        if(target==null || mc.player==null || mc.level==null || mc.level!=aimWorld.get() || aim==null
                || mc.level.getGameTime()>=aimExpires || !target.equals(aim.pos()) || "none".equals(aim.fault())
                || aim.context()!=WireView.context(mc.player))return null;
        return aim.fault();
    }

    static List<Segment> targetOutline(){
        var target=target();
        if(target==null || target.trace()!=null)return List.of();
        var pos=target.pos();
        var fault=confirmed(pos);
        int tint=fault==null?0xffc5cbd2:fault.isEmpty()?0xff77ffa7:0xffff745f;
        if(pos.equals(outlined) && tint==outlineColor)return outline;
        outlined=pos.immutable();outlineColor=tint;outline=outlineBox(pos,tint);
        return outline;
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

    static List<Segment> jackOutline(){
        var mc=Minecraft.getInstance();
        var world=mc.level;
        if(world==null || mc.player==null || mc.screen!=null || mc.player.isSpectator()
                || world!=aimWorld.get() || aim==null || aim.context()<WireView.PATCH_CONTEXT
                || aim.context()!=WireView.cableContext(mc.player.getMainHandItem()) || world.getGameTime()>=aimExpires
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || !aim.pos().equals(hit.getBlockPos()) || !world.hasChunkAt(hit.getBlockPos()))return List.of();
        var state=world.getBlockState(hit.getBlockPos());
        if(!(state.getBlock() instanceof JackFixtureBlock fixture))return List.of();
        int jack=fixture.target(state,hit);
        if(jack<0 || (aim.freeJacks()&(1<<jack))==0 || jack==0 && state.getValue(JackFixtureBlock.RIGID))return List.of();
        var a=fixture.corner(state,hit.getBlockPos(),jack,-1,-1);
        var b=fixture.corner(state,hit.getBlockPos(),jack, 1,-1);
        var c=fixture.corner(state,hit.getBlockPos(),jack, 1, 1);
        var d=fixture.corner(state,hit.getBlockPos(),jack,-1, 1);
        int tint=fixture.domain==CableRoutes.Domain.DISPLAY?0xff83e0ef:0xff88ffcd;
        return List.of(new Segment(a,b,tint),new Segment(b,c,tint),new Segment(c,d,tint),new Segment(d,a,tint));
    }

    private static boolean current() {
        var client=Minecraft.getInstance();var world=lastWorld.get();
        return client.player!=null && world!=null && client.level==world && world.getGameTime()<expires;
    }

    static List<PlugFace> visiblePlugs() {
        return current()?plugs:List.of();
    }

    static List<Segment> visible(boolean concealed) {
        if(!current())return List.of();
        if(!concealed)return leads;
        return Minecraft.getInstance().player.getMainHandItem().is(WireRegistration.TOOL.get())
                ? traces : List.of();
    }
}
