package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

@EventBusSubscriber(modid="mainframe",bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class CrystalRenderer implements BlockEntityRenderer<QuantumAntenna.Crystal> {
    private static final ModelResourceLocation MODEL=ModelResourceLocation.standalone(
            ResourceLocation.fromNamespaceAndPath("mainframe","block/quantum_crystal_active"));
    @SubscribeEvent static void model(ModelEvent.RegisterAdditional event){event.register(MODEL);}
    @SubscribeEvent static void renderer(EntityRenderersEvent.RegisterRenderers event){
        event.registerBlockEntityRenderer(CpuPlatform.CRYSTALS.get(),context->new CrystalRenderer());
    }
    @Override public void render(QuantumAntenna.Crystal crystal,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        float phase=CrystalMotion.phase(crystal,partial);
        if(phase<0)return;
        var game=Minecraft.getInstance();
        pose.pushPose();
        CrystalMotion.apply(pose,phase);
        game.getBlockRenderer().getModelRenderer().renderModel(pose.last(),buffers.getBuffer(Sheets.cutoutBlockSheet()),
                crystal.getBlockState(),game.getModelManager().getModel(MODEL),1,1,1,
                net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,overlay);
        pose.popPose();
        var setting=game.options.particles().get();
        float strength=game.options.screenEffectScale().get().floatValue();
        if(setting==net.minecraft.client.ParticleStatus.MINIMAL || strength<=0)return;
        var matrix=pose.last();
        var buffer=buffers.getBuffer(RenderType.lines());
        for(var spark:CrystalMotion.sparks(phase,setting==net.minecraft.client.ParticleStatus.DECREASED,strength)){
            var normal=spark.to().subtract(spark.from()).normalize();
            for(var point:java.util.List.of(spark.from(),spark.to()))
                buffer.addVertex(matrix,(float)point.x,(float)point.y,(float)point.z).setColor(spark.tint())
                        .setNormal(matrix,(float)normal.x,(float)normal.y,(float)normal.z);
        }
    }
}
