package net.sprocketgames.mainframe.manufacturing;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
import net.sprocketgames.mainframe.platform.Mainframe;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
public final class PressRenderer implements BlockEntityRenderer<NativeMachine,PressRenderer.State> {
    private static final Identifier HEAD_ID = model("head"), SHAFT_ID = model("shaft");
    private static final StandaloneModelKey<BlockStateModelPart> HEAD = new StandaloneModelKey<>(HEAD_ID::toString);
    private static final StandaloneModelKey<BlockStateModelPart> SHAFT = new StandaloneModelKey<>(SHAFT_ID::toString);
    private static final Identifier EMITTER = Identifier.fromNamespaceAndPath("mainframe","block/synthesis_on");
    private static final Identifier LASER_INDICATOR = Identifier.fromNamespaceAndPath("mainframe","block/fabrication_indicator_lit");

    private static Identifier model(String part) {
        return Identifier.fromNamespaceAndPath("mainframe","block/industrial_press_"+part);
    }

    @SubscribeEvent static void models(ModelEvent.RegisterStandalone event) {
        event.register(HEAD,SimpleUnbakedStandaloneModel.simpleModelWrapper(HEAD_ID));
        event.register(SHAFT,SimpleUnbakedStandaloneModel.simpleModelWrapper(SHAFT_ID));
    }

    @SubscribeEvent static void renderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Mainframe.MACHINES.get(), context->new PressRenderer());
    }

    static final class State extends BlockEntityRenderState {
        Direction facing;
        float depth;
        TextureAtlasSprite indicator;
        float scanZ;
        TextureAtlasSprite emitter;
        float phase, fill, opacity;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(NativeMachine machine,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(machine,state,partial,camera,overlay);
        state.facing = null;
        state.indicator = null;
        state.emitter = null;
        if (machine.kind == MachineKind.SYNTHESISER) {
            var motion = SynthesisField.sample(machine,partial);
            if (motion == null) return;
            var atlas = (TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
            state.facing = machine.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
            state.emitter = atlas.getSprite(EMITTER);
            state.phase = SynthesisField.phase(atlas,partial);
            state.fill = motion.fill();
            state.opacity = motion.opacity();
            return;
        }
        if (machine.kind == MachineKind.LASER && machine.getBlockState().getValue(BlockStateProperties.LIT)) {
            var atlas = (TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
            state.facing = machine.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
            state.indicator = atlas.getSprite(LASER_INDICATOR);
            state.scanZ = LaserSheet.scanZ(atlas);
            return;
        }
        if (machine.kind != MachineKind.PRESS) return;
        state.facing = machine.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        state.depth = PressMotion.of(machine).displacement(machine,partial);
    }

    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera) {
        if (state.facing == null) return;
        pose.pushPose();
        PressMotion.orient(pose,state.facing);
        if (state.emitter != null) {
            var emitter = state.emitter;
            float phase = state.phase, fill = state.fill, opacity = state.opacity;
            collector.submitCustomGeometry(pose,RenderTypes.entityTranslucentEmissive(TextureAtlas.LOCATION_BLOCKS,false),
                    (matrix, buffer) -> SynthesisField.draw(matrix,buffer,emitter,phase,fill,opacity));
            pose.popPose();
            return;
        }
        if (state.indicator != null) {
            var indicator = state.indicator;
            float scanZ = state.scanZ;
            collector.submitCustomGeometry(pose,RenderTypes.entityTranslucentEmissive(TextureAtlas.LOCATION_BLOCKS,false),
                    (matrix, buffer) -> LaserSheet.draw(matrix,buffer,indicator,scanZ));
            pose.popPose();
            return;
        }
        pose.pushPose();
        pose.translate(0,-state.depth,0);
        draw(HEAD,state,pose,collector);
        pose.popPose();
        PressMotion.extendShaft(pose,state.depth);
        draw(SHAFT,state,pose,collector);
        pose.popPose();
    }

    private static void draw(StandaloneModelKey<BlockStateModelPart> key,State state,PoseStack pose,SubmitNodeCollector collector) {
        var model = Minecraft.getInstance().getModelManager().getStandaloneModel(key);
        collector.submitBlockModel(pose,Sheets.cutoutBlockSheet(),List.of(model),BlockModelRenderState.EMPTY_TINTS,
                state.lightCoords,OverlayTexture.NO_OVERLAY,0);
    }
}
