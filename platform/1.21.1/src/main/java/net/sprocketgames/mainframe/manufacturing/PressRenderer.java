package net.sprocketgames.mainframe.manufacturing;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.sprocketgames.mainframe.Mainframe;

@EventBusSubscriber(modid="mainframe",bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class PressRenderer implements BlockEntityRenderer<NativeMachine> {
    private static final ModelResourceLocation HEAD = model("head"), SHAFT = model("shaft");
    private static final ResourceLocation EMITTER = ResourceLocation.fromNamespaceAndPath("mainframe","block/synthesis_on");
    private static final ResourceLocation LASER_INDICATOR = ResourceLocation.fromNamespaceAndPath("mainframe","block/fabrication_indicator_lit");

    private static ModelResourceLocation model(String part) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("mainframe","block/industrial_press_"+part));
    }

    @SubscribeEvent static void models(ModelEvent.RegisterAdditional event) {
        event.register(HEAD);
        event.register(SHAFT);
    }

    @SubscribeEvent static void renderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Mainframe.MACHINES.get(), context->new PressRenderer());
    }

    @Override public void render(NativeMachine machine,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        if (machine.kind == MachineKind.SYNTHESISER) {
            var motion = SynthesisField.sample(machine,partial);
            if (motion == null) return;
            var atlas = (TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
            pose.pushPose();
            PressMotion.orient(pose,machine.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING));
            SynthesisField.draw(pose.last(),buffers.getBuffer(RenderType.entityTranslucentEmissive(TextureAtlas.LOCATION_BLOCKS,false)),
                    atlas.getSprite(EMITTER),SynthesisField.phase(atlas,partial),motion.fill(),motion.opacity());
            pose.popPose();
            return;
        }
        if (machine.kind == MachineKind.LASER && machine.getBlockState().getValue(BlockStateProperties.LIT)) {
            var atlas = (TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
            pose.pushPose();
            PressMotion.orient(pose,machine.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING));
            LaserSheet.draw(pose.last(),buffers.getBuffer(RenderType.entityTranslucentEmissive(TextureAtlas.LOCATION_BLOCKS,false)),
                    atlas.getSprite(LASER_INDICATOR),LaserSheet.scanZ(atlas));
            pose.popPose();
            return;
        }
        if (machine.kind != MachineKind.PRESS) return;
        float depth = PressMotion.of(machine).displacement(machine,partial);
        pose.pushPose();
        PressMotion.orient(pose,machine.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING));
        pose.pushPose();
        pose.translate(0,-depth,0);
        draw(machine,HEAD,pose,buffers,light,overlay);
        pose.popPose();
        PressMotion.extendShaft(pose,depth);
        draw(machine,SHAFT,pose,buffers,light,overlay);
        pose.popPose();
    }

    private static void draw(NativeMachine machine,ModelResourceLocation id,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        var game = Minecraft.getInstance();
        game.getBlockRenderer().getModelRenderer().renderModel(pose.last(),buffers.getBuffer(Sheets.cutoutBlockSheet()),
                machine.getBlockState(),game.getModelManager().getModel(id),1,1,1,light,overlay);
    }
}
