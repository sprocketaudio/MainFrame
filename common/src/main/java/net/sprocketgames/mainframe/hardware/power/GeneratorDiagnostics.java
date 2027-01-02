package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.core.Thermoelectric;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import java.util.UUID;

/** Shared, permission-checked access to generator diagnostic snapshots. */
public final class GeneratorDiagnostics {
    private GeneratorDiagnostics() {}
    public static Class<? extends Block> blockClass(){return ThermoelectricGeneratorBlock.class;}
    public static Class<? extends BlockEntity> entityClass(){return GeneratorNode.class;}
    public static Component status(int index){
        var states=Thermoelectric.Status.values();
        var state=states[Math.clamp(index,0,states.length-1)];
        var colour=switch(state){
            case GENERATING -> ChatFormatting.GREEN;
            case NO_HEAT, INSUFFICIENT_DIFFERENCE -> ChatFormatting.YELLOW;
            case FULL, INACTIVE -> ChatFormatting.GRAY;
        };
        return Component.translatable("mainframe.generator."+state.name().toLowerCase(java.util.Locale.ROOT)).withStyle(colour);
    }

    public static void describe(long[] data,java.util.function.Consumer<Component> line){
        if(data.length!=3)return;
        if(data[0]!=Thermoelectric.Status.GENERATING.ordinal())line.accept(status((int)data[0]));
        else line.accept(Component.translatable("mainframe.jade.generating",data[1]).withStyle(ChatFormatting.GREEN));
        line.accept(Component.translatable("mainframe.jade.output",data[2]));
    }

    public static long[] inspect(ServerLevel level,BlockPos pos,UUID actor){
        if(!level.hasChunkAt(pos) || !AccessPolicy.allowed(level,pos,actor)
                || !(level.getBlockEntity(pos) instanceof GeneratorNode node) || node.isRemoved())return new long[0];
        var d=node.diagnostics(level);
        return new long[]{d.status().ordinal(),d.generation(),d.output()};
    }
}
