package net.sprocketgames.mainframe.hardware;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

@EventBusSubscriber(modid="mainframe", bus=EventBusSubscriber.Bus.MOD, value=Dist.CLIENT)
public final class NativePipeModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<BlockState> HOUSING = new ModelProperty<>();
    private final java.util.Map<BlockState,BakedModel> housings;

    private NativePipeModel(BakedModel water, java.util.Map<BlockState,BakedModel> housings) {
        super(water);
        this.housings = housings;
    }

    @SubscribeEvent static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getModels();
        var housings = new IdentityHashMap<BlockState,BakedModel>();
        var wrappers = new IdentityHashMap<BakedModel,NativePipeModel>();
        for (var block : BuiltInRegistries.BLOCK) if (block instanceof CpuParts.Pipe) {
            for (var state : block.getStateDefinition().getPossibleStates()) {
                var key = BlockModelShaper.stateToModelLocation(state);
                if (state.getValue(CpuParts.Pipe.WATER)==0) housings.put(state,models.get(key));
                if (CpuParts.Pipe.directional(state)) models.computeIfPresent(key,(k,base) ->
                        wrappers.computeIfAbsent(base,b -> new NativePipeModel(b,housings)));
            }
        }
    }

    @Override public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData data) {
        return super.getModelData(world,pos,state,data).derive().with(HOUSING,CpuParts.Pipe.housing(world,pos,state)).build();
    }

    @Override public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        var layers=super.getRenderTypes(state,random,data);
        var shell=data.get(HOUSING);
        return shell==null ? layers : ChunkRenderTypeSet.union(layers,housings.get(shell).getRenderTypes(shell,random,ModelData.EMPTY));
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType type) {
        var water=super.getQuads(state,side,random,data,type);
        var shell=data.get(HOUSING);
        if(shell==null)return water;
        var casing=housings.get(shell).getQuads(shell,side,random,ModelData.EMPTY,type);
        if(casing.isEmpty())return water;
        if(water.isEmpty())return casing;
        var parts=new ArrayList<>(casing);
        parts.addAll(water);
        return parts;
    }
}
