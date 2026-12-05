package net.sprocketgames.mainframe.hardware.wiring;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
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
public final class NativeMachineCable extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Integer> MASK = new ModelProperty<>();
    private static final ChunkRenderTypeSet SOLID = ChunkRenderTypeSet.of(RenderType.solid());
    private final List<List<BakedQuad>> arms;
    private final java.util.Map<BlockState,BakedModel> ordinary;

    private NativeMachineCable(BakedModel base, List<List<BakedQuad>> arms, java.util.Map<BlockState,BakedModel> ordinary) {
        super(base);
        this.arms = arms;
        this.ordinary = ordinary;
    }

    private static ModelResourceLocation id(int index) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("mainframe", "block/machine_lead_" + MachineCableModel.SIDES[index].getSerializedName()));
    }

    @SubscribeEvent static void register(ModelEvent.RegisterAdditional event) {
        for (int i = 0; i < 4; i++) event.register(id(i));
    }

    @SubscribeEvent static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getModels();
        var arms = new ArrayList<List<BakedQuad>>(4);
        for (int i = 0; i < 4; i++) arms.add(models.get(id(i)).getQuads(null, null, RandomSource.create(0)));
        var ordinary = new IdentityHashMap<BlockState,BakedModel>();
        var wrappers = new IdentityHashMap<BakedModel, NativeMachineCable>();
        for (var block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("mainframe")) continue;
            for (var state : block.getStateDefinition().getPossibleStates()) {
                if (!MachineCableModel.applies(state)) continue;
                ordinary.put(state, models.get(BlockModelShaper.stateToModelLocation(state)));
                models.computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                        (key, base) -> wrappers.computeIfAbsent(base, model -> new NativeMachineCable(model, arms, ordinary)));
            }
        }
    }

    @Override public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData data) {
        var base = super.getModelData(world, pos, state, data);
        int mask = MachineCableModel.sockets(world, pos, state);
        return mask == 0 ? base : base.derive().with(MASK, mask).build();
    }

    @Override public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        var layers = super.getRenderTypes(state, random, data);
        return data.has(MASK) && !layers.contains(RenderType.solid()) ? ChunkRenderTypeSet.union(layers, SOLID) : layers;
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType type) {
        Integer mask = data.get(MASK);
        if (mask == null || state == null) return super.getQuads(state, side, random, data, type);
        var reduced = MachineCableModel.ordinaryArms(state, mask);
        var base = ordinary.get(reduced).getQuads(reduced, side, random, data, type);
        if (side != null || type != null && type != RenderType.solid()) return base;
        var result = new ArrayList<>(base);
        for (int i = 0; i < 4; i++) if ((mask & (1 << i)) != 0) result.addAll(arms.get(i));
        return result;
    }
}
