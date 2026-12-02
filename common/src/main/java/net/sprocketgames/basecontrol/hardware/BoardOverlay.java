package net.sprocketgames.basecontrol.hardware;

import java.util.*;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class BoardOverlay {
    public record Line(Vec3 start,Vec3 end,int color) {}
    private static WeakReference<ClientLevel> level=new WeakReference<>(null);
    private static BoardPacket view;
    private static List<Line> lines=List.of();
    private static long next;
    static void receive(BoardPacket packet){
        var world=Minecraft.getInstance().level;
        boolean hide=packet.action()==BoardPacket.Action.HIDE;
        view=hide?null:packet;level=new WeakReference<>(world);next=0;lines=List.of();
    }
    public static String instruction(){
        var mc=Minecraft.getInstance();
        if(view==null || mc.level==null || mc.level!=level.get() || view.action()!=BoardPacket.Action.GUIDE
                || !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit))return "";
        var p=hit.getBlockPos();
        var layout=BoardLayout.values()[view.layout()];
        for(var cell:layout.cells){
            if(!cell.inStage(view.stage()))continue;
            var expected=layout.worldPosition(view.anchor(),cell.pos(),view.orientation());
            if(!expected.equals(p)&&!expected.equals(p.relative(hit.getDirection())))continue;
            if(!mc.level.hasChunkAt(expected))continue;
            var state=mc.level.getBlockState(expected);
            var name=net.minecraft.network.chat.Component.translatable("block.basecontrol."+cell.id()).getString();
            if(HardwareBlocks.isTrace(state) && cell.sameBlock(state,view.orientation())){
                int wanted=cell.isolatedFaces(state.getBlock(),view.orientation());
                int difference=wanted ^ HardwareBlocks.SurfaceTrace.isolatedFaces(state);
                if(difference!=0){
                    int edge=Integer.numberOfTrailingZeros(difference);
                    var direction=BoardGuide.tr("edge_"+Direction.values()[edge].getName());
                    return BoardGuide.tr((wanted & (1<<edge))!=0?"isolate_edge":"join_edge",direction,expected.toShortString()).getString();
                }
            }
            return BoardGuide.tr(cell.matches(state,view.orientation())?"correct":state.isAir()?"missing":"wrong",name,expected.toShortString()).getString();
        }
        return "";
    }
    public static List<Line> lines(){
        var game=Minecraft.getInstance();
        if(view==null || game.level==null || game.level!=level.get() || game.player==null)return List.of();
        if(game.player.distanceToSqr(view.anchor().getCenter())>64*64)return List.of();
        if(game.level.getGameTime()<next)return lines;
        next=game.level.getGameTime()+8;
        var list=new ArrayList<Line>();
        if(view.action()==BoardPacket.Action.FOOTPRINT){
            var a=view.anchor();var b=view.end();
            box(list,new Vec3(Math.min(a.getX(),b.getX()),a.getY()+.01,Math.min(a.getZ(),b.getZ())),
                    new Vec3(Math.max(a.getX(),b.getX())+1,a.getY()+1.01,Math.max(a.getZ(),b.getZ())+1),0xff6fe5cf);
        }else if(view.action()==BoardPacket.Action.GUIDE){
            var layout=BoardLayout.values()[view.layout()];
            for(var cell:layout.cells){
                if(!cell.inStage(view.stage()))continue;
                var p=layout.worldPosition(view.anchor(),cell.pos(),view.orientation());if(!game.level.hasChunkAt(p))continue;
                var state=game.level.getBlockState(p);if(cell.matches(state,view.orientation()))continue;
                var a=Vec3.atLowerCornerOf(p).add(.025,.025,.025);
                double height=cell.id().equals("circuit_trace") && cell.face()==Direction.UP?.1:.95;
                box(list,a,a.add(.95,height,.95),state.isAir()?0xff65cabc:0xffff715b);
            }
        }
        return lines=List.copyOf(list);
    }
    private static void box(List<Line> out,Vec3 a,Vec3 b,int color){
        for(int i=0;i<8;i++)for(int bit=1;bit<=4;bit*=2)if((i&bit)==0)
            out.add(new Line(corner(a,b,i),corner(a,b,i|bit),color));
    }
    private static Vec3 corner(Vec3 a,Vec3 b,int i){return new Vec3((i&1)==0?a.x:b.x,(i&2)==0?a.y:b.y,(i&4)==0?a.z:b.z);}
}
