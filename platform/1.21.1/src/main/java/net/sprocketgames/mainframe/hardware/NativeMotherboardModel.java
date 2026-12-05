package net.sprocketgames.mainframe.hardware;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

@EventBusSubscriber(modid="mainframe", bus=EventBusSubscriber.Bus.MOD, value=Dist.CLIENT)
public final class NativeMotherboardModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Integer> TILE = new ModelProperty<>();
    private static final List<ModelData> TILE_DATA = java.util.stream.IntStream.range(0, 64)
            .mapToObj(index -> ModelData.builder().with(TILE, index).build()).toList();
    private final List<List<BakedQuad>> tiles;

    private NativeMotherboardModel(BakedModel base, List<List<BakedQuad>> tiles) {
        super(base);
        this.tiles = tiles;
    }

    private static ModelResourceLocation id(int index) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("mainframe", "block/pcb/tile_" + index));
    }

    @SubscribeEvent static void register(ModelEvent.RegisterAdditional event) {
        for (int i = 0; i < 64; i++) event.register(id(i));
    }

    @SubscribeEvent static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getModels();
        var tiles = new ArrayList<List<BakedQuad>>(64);
        for (int i = 0; i < 64; i++) tiles.add(models.get(id(i)).getQuads(null, Direction.UP, RandomSource.create(0)));
        models.computeIfPresent(BlockModelShaper.stateToModelLocation(Motherboard.tile.defaultBlockState()),
                (key, base) -> new NativeMotherboardModel(base, List.copyOf(tiles)));
    }

    @Override public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData data) {
        var base = super.getModelData(world, pos, state, data);
        int index = Motherboard.patternIndex(pos);
        return base == ModelData.EMPTY ? TILE_DATA.get(index) : base.derive().with(TILE, index).build();
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType type) {
        Integer index = data.get(TILE);
        if (side == Direction.UP && index != null && (type == null || type == RenderType.solid())) return tiles.get(index);
        return super.getQuads(state, side, random, data, type);
    }
}
