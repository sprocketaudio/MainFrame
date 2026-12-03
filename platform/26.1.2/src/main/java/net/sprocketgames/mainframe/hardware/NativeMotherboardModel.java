package net.sprocketgames.mainframe.hardware;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.DelegateBlockStateModel;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;

@EventBusSubscriber(modid="mainframe", value=Dist.CLIENT)
public final class NativeMotherboardModel extends DelegateBlockStateModel {
    private static final List<StandaloneModelKey<BlockStateModelPart>> KEYS = new ArrayList<>(64);
    static {
        for (int i = 0; i < 64; i++) {
            String name = "mainframe:block/pcb/tile_" + i;
            KEYS.add(new StandaloneModelKey<>(() -> name));
        }
    }
    private final List<BlockStateModelPart> tiles;

    private NativeMotherboardModel(BlockStateModel base, List<BlockStateModelPart> tiles) {
        super(base);
        this.tiles = tiles;
    }

    @SubscribeEvent static void register(ModelEvent.RegisterStandalone event) {
        for (int i = 0; i < 64; i++) event.register(KEYS.get(i), SimpleUnbakedStandaloneModel.simpleModelWrapper(
                Identifier.fromNamespaceAndPath("mainframe", "block/pcb/tile_" + i)));
    }

    @SubscribeEvent static void bake(ModelEvent.ModifyBakingResult event) {
        var result = event.getBakingResult();
        var tiles = KEYS.stream().map(result.standaloneModels()::get).toList();
        result.blockStateModels().computeIfPresent(Motherboard.tile.defaultBlockState(),
                (key, base) -> new NativeMotherboardModel(base, tiles));
    }

    @Override public Object createGeometryKey(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random) {
        return tiles.get(Motherboard.patternIndex(pos));
    }

    @Override public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state,
            RandomSource random, List<BlockStateModelPart> parts) {
        parts.add(tiles.get(Motherboard.patternIndex(pos)));
    }
}
