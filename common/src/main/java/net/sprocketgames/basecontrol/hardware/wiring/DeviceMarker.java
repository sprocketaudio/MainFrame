package net.sprocketgames.basecontrol.hardware.wiring;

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
    public static void receive(boolean visible,String dimension,long packed,int width,int height){
        var world=Minecraft.getInstance().level;
        level=new WeakReference<>(world);
        position=visible && world!=null && WireRenderer.dimension(world).equals(dimension)?BlockPos.of(packed):null;
        var box=position!=null && width>0 && world.hasChunkAt(position)
                ? net.sprocketgames.basecontrol.hardware.display.DisplaySystem.locateBounds(world,position,width,height):null;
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
