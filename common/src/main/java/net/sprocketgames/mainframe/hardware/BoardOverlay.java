package net.sprocketgames.mainframe.hardware;

import java.util.*;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.sprocketgames.mainframe.client.ControlText;

@EventBusSubscriber(modid="mainframe", value=Dist.CLIENT)
public final class BoardOverlay {
    public record Line(Vec3 start,Vec3 end,int color) {}
    private static WeakReference<ClientLevel> level=new WeakReference<>(null);
    private static BoardPacket view;
    private static List<Line> lines=List.of();
    private static long next;
    private static boolean holdingTiles;

    @SubscribeEvent static void onClientTick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if(player==null || player.isSpectator() || !player.getAbilities().mayBuild
                || !player.getMainHandItem().is(Motherboard.tile.asItem())){
            holdingTiles=false;
            return;
        }
        if(holdingTiles || mc.screen!=null)return;
        holdingTiles=true;
        if(view!=null && level.get()==mc.level && view.action()==BoardPacket.Action.FOOTPRINT)return;
        mc.gui.setOverlayMessage(Component.translatable("mainframe.board.hold_tiles",
                ControlText.sneak(mc.options.keyShift,true),ControlText.action(mc.options.keyUse,false)),false);
    }

    static void receive(BoardPacket packet){
        var world=Minecraft.getInstance().level;
        boolean hide=packet.action()==BoardPacket.Action.HIDE;
        view=hide?null:packet;level=new WeakReference<>(world);next=0;lines=List.of();
    }
    public static String instruction(){
        var mc=Minecraft.getInstance();
        if(view==null || mc.level==null || mc.level!=level.get() || view.action()!=BoardPacket.Action.GUIDE
                || !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit))return "";
        var target=hit.getBlockPos();
        var adjacent=target.relative(hit.getDirection());
        var layout=BoardLayout.values()[view.layout()];
        BoardLayout.Cell aimed=null, beside=null;
        for(var cell:layout.cells){
            if(!cell.inStage(view.stage()))continue;
            var expected=layout.worldPosition(view.anchor(),cell.pos(),view.orientation());
            if(expected.equals(target))aimed=cell;
            else if(expected.equals(adjacent))beside=cell;
        }
        // Prefer a fault under the crosshair to an empty cell on the near side of it.
        if(aimed!=null && mc.level.hasChunkAt(target)){
            var state=mc.level.getBlockState(target);
            var placement=aimed.overlayPlacement(state,view.orientation());
            if(placement!=BoardLayout.Placement.MATCH || beside==null || !mc.level.hasChunkAt(adjacent)
                    || !mc.level.getBlockState(adjacent).isAir())
                return feedback(aimed,target,state,placement);
        }
        if(beside==null || !mc.level.hasChunkAt(adjacent))return "";
        var state=mc.level.getBlockState(adjacent);
        return feedback(beside,adjacent,state,beside.overlayPlacement(state,view.orientation()));
    }

    private static String feedback(BoardLayout.Cell cell,BlockPos pos,BlockState state,BoardLayout.Placement placement){
        var name=Component.translatable("block.mainframe."+cell.id());
        var at=pos.toShortString();
        return (switch(placement){
            case MATCH -> BoardGuide.tr("correct",name);
            case MISSING -> BoardGuide.tr("missing",name,at);
            case WRONG_BLOCK -> BoardGuide.tr("wrong",name,at);
            case ALIGN_X -> BoardGuide.tr("align_x",name);
            case ALIGN_Z -> BoardGuide.tr("align_z",name);
            case FACE -> {
                var face=BoardLayout.worldFacing(cell.face(),view.orientation());
                yield switch(face){
                    case UP -> BoardGuide.tr("face_up",name);
                    case DOWN -> BoardGuide.tr("face_down",name);
                    default -> BoardGuide.tr("face",name,BoardGuide.tr("edge_"+face.getName()));
                };
            }
            case TRACE_EDGES -> {
                int wanted=cell.isolatedFaces(state.getBlock(),view.orientation());
                int edge=Integer.numberOfTrailingZeros(wanted ^ HardwareBlocks.SurfaceTrace.isolatedFaces(state));
                var direction=BoardGuide.tr("edge_"+Direction.values()[edge].getName());
                yield BoardGuide.tr((wanted & (1<<edge))!=0?"isolate_edge":"join_edge",direction,at);
            }
        }).getString();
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
                var placement=cell.overlayPlacement(game.level.getBlockState(p),view.orientation());
                if(placement==BoardLayout.Placement.MATCH)continue;
                var a=Vec3.atLowerCornerOf(p).add(.025,.025,.025);
                double height=cell.id().equals("circuit_trace") && cell.face()==Direction.UP?.1:.95;
                box(list,a,a.add(.95,height,.95),placement==BoardLayout.Placement.MISSING?0xff65cabc:0xffff715b);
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
