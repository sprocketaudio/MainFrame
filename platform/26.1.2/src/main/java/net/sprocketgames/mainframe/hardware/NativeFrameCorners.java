package net.sprocketgames.mainframe.hardware;

import java.util.ArrayList;
import java.util.IdentityHashMap;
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
public final class NativeFrameCorners extends DelegateBlockStateModel {
    private static final List<StandaloneModelKey<BlockStateModelPart>> KEYS = new ArrayList<>(8);
    static {
        for (int i = 0; i < 8; i++) {
            String name = "mainframe:block/panel_corner_" + i;
            KEYS.add(new StandaloneModelKey<>(() -> name));
        }
    }
    private final List<BlockStateModelPart> corners;

    private NativeFrameCorners(BlockStateModel base, List<BlockStateModelPart> corners) {
        super(base);
        this.corners = corners;
    }

    @SubscribeEvent static void register(ModelEvent.RegisterStandalone event) {
        for (int i = 0; i < 8; i++) event.register(KEYS.get(i), SimpleUnbakedStandaloneModel.simpleModelWrapper(
                Identifier.fromNamespaceAndPath("mainframe", "block/panel_corner_" + i)));
    }

    @SubscribeEvent static void bake(ModelEvent.ModifyBakingResult event) {
        var result = event.getBakingResult();
        var corners = KEYS.stream().map(result.standaloneModels()::get).toList();
        var wrappers = new IdentityHashMap<BlockStateModel, NativeFrameCorners>();
        result.blockStateModels().replaceAll((state, base) -> FrameCorners.possible(state)
                ? wrappers.computeIfAbsent(base, model -> new NativeFrameCorners(model, corners)) : base);
    }

    @Override public int materialFlags() { return super.materialFlags() | corners.getFirst().materialFlags(); }

    @Override public int materialFlags(BlockAndTintGetter world, BlockPos pos, BlockState state) {
        return super.materialFlags(world, pos, state) | corners.getFirst().materialFlags();
    }

    @Override public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state,
            RandomSource random, List<BlockStateModelPart> parts) {
        super.collectParts(world, pos, state, random, parts);
        int mask = FrameCorners.visible(world, pos, state);
        for (int i = 0; i < 8; i++) if ((mask & (1 << i)) != 0) parts.add(corners.get(i));
    }
}
