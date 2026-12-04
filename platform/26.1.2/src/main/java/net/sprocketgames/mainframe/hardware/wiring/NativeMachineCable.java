package net.sprocketgames.mainframe.hardware.wiring;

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
public final class NativeMachineCable extends DelegateBlockStateModel {
    private static final List<StandaloneModelKey<BlockStateModelPart>> KEYS = new ArrayList<>(4);
    static {
        for (int i = 0; i < 4; i++) {
            String name = "mainframe:block/machine_lead_" + MachineCableModel.SIDES[i].getSerializedName();
            KEYS.add(new StandaloneModelKey<>(() -> name));
        }
    }
    private final List<BlockStateModelPart> arms;
    private final java.util.Map<BlockState,BlockStateModel> ordinary;

    private NativeMachineCable(BlockStateModel base, List<BlockStateModelPart> arms, java.util.Map<BlockState,BlockStateModel> ordinary) {
        super(base);
        this.arms = arms;
        this.ordinary = ordinary;
    }

    @SubscribeEvent static void register(ModelEvent.RegisterStandalone event) {
        for (int i = 0; i < 4; i++) event.register(KEYS.get(i), SimpleUnbakedStandaloneModel.simpleModelWrapper(
                Identifier.fromNamespaceAndPath("mainframe", "block/machine_lead_" + MachineCableModel.SIDES[i].getSerializedName())));
    }

    @SubscribeEvent static void bake(ModelEvent.ModifyBakingResult event) {
        var result = event.getBakingResult();
        var arms = KEYS.stream().map(result.standaloneModels()::get).toList();
        var ordinary = new IdentityHashMap<BlockState,BlockStateModel>();
        result.blockStateModels().forEach((state,model) -> { if (MachineCableModel.applies(state)) ordinary.put(state,model); });
        var wrappers = new IdentityHashMap<BlockStateModel, NativeMachineCable>();
        result.blockStateModels().replaceAll((state, base) -> MachineCableModel.applies(state)
                ? wrappers.computeIfAbsent(base, model -> new NativeMachineCable(model, arms, ordinary)) : base);
    }

    @Override public int materialFlags() { return super.materialFlags() | arms.getFirst().materialFlags(); }

    @Override public int materialFlags(BlockAndTintGetter world, BlockPos pos, BlockState state) {
        return super.materialFlags(world, pos, state) | arms.getFirst().materialFlags();
    }

    @Override public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state,
            RandomSource random, List<BlockStateModelPart> parts) {
        int mask = MachineCableModel.sockets(world, pos, state);
        if (mask == 0) {
            super.collectParts(world, pos, state, random, parts);
            return;
        }
        var reduced = MachineCableModel.ordinaryArms(state, mask);
        ordinary.get(reduced).collectParts(world, pos, reduced, random, parts);
        for (int i = 0; i < 4; i++) if ((mask & (1 << i)) != 0) parts.add(arms.get(i));
    }
}
