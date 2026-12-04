package net.sprocketgames.mainframe.hardware;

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
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
public final class CrystalRenderer implements BlockEntityRenderer<QuantumAntenna.Crystal,CrystalRenderer.State> {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("mainframe","block/quantum_crystal_active");
    private static final StandaloneModelKey<BlockStateModelPart> MODEL=new StandaloneModelKey<>(ID::toString);
    @SubscribeEvent static void model(ModelEvent.RegisterStandalone event){
        event.register(MODEL,SimpleUnbakedStandaloneModel.simpleModelWrapper(ID));
    }
    @SubscribeEvent static void renderer(EntityRenderersEvent.RegisterRenderers event){
        event.registerBlockEntityRenderer(CpuPlatform.CRYSTALS.get(),context->new CrystalRenderer());
    }
    static final class State extends BlockEntityRenderState { float phase; }
    @Override public State createRenderState(){return new State();}
    @Override public void extractRenderState(QuantumAntenna.Crystal crystal,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(crystal,state,partial,camera,overlay);
        state.phase=CrystalMotion.phase(crystal,partial);
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera){
        if(state.phase<0)return;
        pose.pushPose();
        CrystalMotion.apply(pose,state.phase);
        var game=Minecraft.getInstance();
        var model=game.getModelManager().getStandaloneModel(MODEL);
        collector.submitBlockModel(pose,Sheets.cutoutBlockSheet(),List.of(model),BlockModelRenderState.EMPTY_TINTS,
                net.minecraft.util.LightCoordsUtil.lightCoordsWithEmission(state.lightCoords,15),OverlayTexture.NO_OVERLAY,0);
        pose.popPose();
        var setting=game.options.particles().get();
        float strength=game.options.screenEffectScale().get().floatValue();
        if(setting==net.minecraft.server.level.ParticleStatus.MINIMAL || strength<=0)return;
        var sparks=CrystalMotion.sparks(state.phase,setting==net.minecraft.server.level.ParticleStatus.DECREASED,strength);
        collector.submitCustomGeometry(pose,RenderTypes.lines(),(matrix,buffer)->{
            for(var spark:sparks){
                var normal=spark.to().subtract(spark.from()).normalize();
                for(var point:List.of(spark.from(),spark.to()))
                    buffer.addVertex(matrix,(float)point.x,(float)point.y,(float)point.z).setColor(spark.tint())
                            .setNormal(matrix,(float)normal.x,(float)normal.y,(float)normal.z).setLineWidth(1);
            }
        });
    }
}
