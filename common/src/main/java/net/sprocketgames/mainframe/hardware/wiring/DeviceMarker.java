package net.sprocketgames.mainframe.hardware.wiring;

import java.lang.ref.WeakReference;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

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
            lines.addAll(WirePicture.outlineBox(bounds.deflate(.035),0xff50ffdb));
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
        outline=position==null?List.of():box!=null?WirePicture.outlineBox(box,0xff50ffdb):WirePicture.outlineBox(position,0xff50ffdb);
        deadline=(System.nanoTime()/1_000_000L)+30_000;
    }
    static List<WirePicture.Segment> lines(){
        var world=Minecraft.getInstance().level;
        if(position==null || world==null || level.get()!=world || (System.nanoTime()/1_000_000L)>=deadline)return List.of();
        return world.hasChunkAt(position)?outline:List.of();
    }
    private DeviceMarker(){}
}
