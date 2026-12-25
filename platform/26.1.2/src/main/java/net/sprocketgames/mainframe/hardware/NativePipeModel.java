package net.sprocketgames.mainframe.hardware;

import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.DelegateBlockStateModel;

@EventBusSubscriber(modid="mainframe", value=Dist.CLIENT)
public final class NativePipeModel extends DelegateBlockStateModel {
    private final java.util.Map<BlockState,BlockStateModel> housings;
    private final int shellFlags;

    private NativePipeModel(BlockStateModel water,java.util.Map<BlockState,BlockStateModel> housings,int flags) {
        super(water);
        this.housings=housings;
        shellFlags=flags;
    }

    @SubscribeEvent static void bake(ModelEvent.ModifyBakingResult event) {
        var models=event.getBakingResult().blockStateModels();
        var housings=new IdentityHashMap<BlockState,BlockStateModel>();
        models.forEach((state,model)->{
            if(state.getBlock() instanceof CpuParts.Pipe && state.getValue(CpuParts.Pipe.WATER)==0)housings.put(state,model);
        });
        int flags=housings.values().stream().mapToInt(BlockStateModel::materialFlags).reduce(0,(a,b)->a|b);
        var wrappers=new IdentityHashMap<BlockStateModel,NativePipeModel>();
        models.replaceAll((state,model)->CpuParts.Pipe.directional(state)
                ? wrappers.computeIfAbsent(model,m->new NativePipeModel(m,housings,flags)):model);
    }

    @Override public int materialFlags(){return super.materialFlags() | shellFlags;}
    @Override public int materialFlags(BlockAndTintGetter world,BlockPos pos,BlockState state){
        return super.materialFlags(world,pos,state) | shellFlags;
    }

    @Override public void collectParts(BlockAndTintGetter world,BlockPos pos,BlockState state,
            RandomSource random,List<BlockStateModelPart> parts){
        // A breaking overlay can outlive the pipe and receive the replacement block state.
        if(!(state.getBlock() instanceof CpuParts.Pipe))return;
        var shell=CpuParts.Pipe.housing(world,pos,state);
        housings.get(shell).collectParts(world,pos,shell,random,parts);
        super.collectParts(world,pos,state,random,parts);
    }
}
