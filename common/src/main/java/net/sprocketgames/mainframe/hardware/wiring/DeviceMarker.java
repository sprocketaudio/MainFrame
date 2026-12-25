package net.sprocketgames.mainframe.hardware.wiring;

import java.lang.ref.WeakReference;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** A private marker for an individually authorised endpoint in the current client level. */
public final class DeviceMarker {
    private static WeakReference<ClientLevel> level=new WeakReference<>(null);
    private static List<WirePicture.Segment> outline=List.of();
    private static BlockPos position;
    private static long deadline;
    public static void showFault(BlockPos target){
        var world=Minecraft.getInstance().level;
        if(world!=null)receive(true,WireRenderer.dimension(world),target.asLong(),0,0);
    }
    public static void showAssembly(String dimension,List<net.sprocketgames.mainframe.hardware.AssemblyLocation.Box> boxes){
        var world=Minecraft.getInstance().level;
        level=new WeakReference<>(world);
        outline=List.of();
        position=null;
        if(!inDimension(dimension) || boxes.isEmpty())return;
        var lines=new java.util.ArrayList<WirePicture.Segment>();
        for(var box:boxes){
            var first=BlockPos.of(box.min());
            var last=BlockPos.of(box.max());
            var bounds=new net.minecraft.world.phys.AABB(first.getX(),first.getY(),first.getZ(),
                    last.getX()+1,last.getY()+1,last.getZ()+1);
            lines.addAll(outline(bounds,0xff50ffdb));
        }
        position=BlockPos.of(boxes.getFirst().min());
        outline=List.copyOf(lines);
        deadline=System.nanoTime()/1_000_000L+30_000;
    }
    public static boolean inDimension(String dimension){
        var world=Minecraft.getInstance().level;
        return world!=null && WireRenderer.dimension(world).equals(dimension);
    }
    public static void receive(boolean visible,String dimension,long packed,int width,int height){
        var world=Minecraft.getInstance().level;
        level=new WeakReference<>(world);
        position=visible && world!=null && WireRenderer.dimension(world).equals(dimension)?BlockPos.of(packed):null;
        var box=position!=null && width>0 && world.hasChunkAt(position)
                ? net.sprocketgames.mainframe.hardware.display.DisplaySystem.locateBounds(world,position,width,height):null;
        outline=position==null?List.of():box!=null?outline(box,0xff50ffdb):at(world,position,0xff50ffdb);
        deadline=(System.nanoTime()/1_000_000L)+30_000;
    }
    private static List<WirePicture.Segment> outline(AABB bounds,int colour){
        return WirePicture.outlineBox(bounds.inflate(.025),colour);
    }
    private static List<WirePicture.Segment> at(ClientLevel world,BlockPos pos,int colour){
        if(!world.hasChunkAt(pos))return List.of();
        return outline(new AABB(pos),colour);
    }
    static List<WirePicture.Segment> markers(){
        var lines=new java.util.ArrayList<>(lines());
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.screen!=null || mc.options.hideGui)return lines;
        var targets=net.sprocketgames.mainframe.wear.VisorClient.orderTargets();
        for(var target:targets){
            if(target.pos().equals(position) && level.get()==mc.level && System.nanoTime()/1_000_000L<deadline)continue;
            if(mc.level.hasChunkAt(target.pos()) && mc.level.getBlockState(target.pos()).getBlock() instanceof net.sprocketgames.mainframe.manufacturing.MachineBlock)
                lines.addAll(at(mc.level,target.pos(),target.located()?0xffffc570:0xff50ffdb));
        }
        return lines;
    }
    private static List<WirePicture.Segment> lines(){
        var world=Minecraft.getInstance().level;
        if(position==null || world==null || level.get()!=world || (System.nanoTime()/1_000_000L)>=deadline)return List.of();
        return world.hasChunkAt(position)?outline:List.of();
    }
    private DeviceMarker(){}
}
