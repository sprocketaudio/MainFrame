package net.sprocketgames.mainframe.hardware.wiring;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Counts only. A passive tray gives no access to the devices on its cables. */
public final class TrayReadout {
    private TrayReadout(){}
    public static Class<? extends Block> blockClass(){return CableFittings.Tray.class;}

    public static int[] inspect(ServerLevel world,BlockPos pos,Player player){
        if(!AccessPolicy.allowed(world,pos,player.getUUID()))return new int[0];
        var wires=NativeWireData.at(world);
        int count=TrayRouting.count(wires,pos);
        var hand=CableDraft.hand(player);
        var draft=hand==null?null:CableDraft.active(player,player.getItemInHand(hand));
        if(draft==null || draft.kind().patch())return new int[]{count};
        var counts=new int[7];
        counts[0]=count;
        for(var face:Direction.values()){
            var next=pos.relative(face);
            counts[1+face.ordinal()]=!CableTerrain.loaded(world,next) || world.getBlockState(next).getBlock() instanceof CableFittings.Tray
                    ?-1:Integer.bitCount(TrayRouting.occupied(wires,pos,face));
        }
        return counts;
    }

    public static void describe(int[] values,Direction face,Consumer<Component> tip){
        if(values.length==0)return;
        tip.accept(Component.translatable("mainframe.jade.tray",values[0],TrayRouting.CAPACITY));
        if(values.length==7 && values[1+face.ordinal()]>=0)
            tip.accept(Component.translatable("mainframe.jade.tray_opening",values[1+face.ordinal()],TrayRouting.SLOTS));
    }
}
