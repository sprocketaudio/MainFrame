package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.joml.Matrix3x2f;
import org.lwjgl.system.MemoryStack;

/** Isolated block-model viewport adapted from Universal Multiblock Viewer. All Rights Reserved. */
@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
public final class GuideScene extends PictureInPictureRenderer<GuideScene.Scene> {
    private static final BlockDisplayContext CONTEXT=BlockDisplayContext.create();
    private final ProjectionMatrixBuffer perspective=new ProjectionMatrixBuffer("Mainframe guide");
    private final GpuBuffer lighting;
    record Cell(BlockPos pos,BlockModelRenderState model) {}
    record Selection(BlockPos pos,VoxelShape outline) {}
    record Scene(List<Cell> cells,List<BlockPos> fluids,GuideFluidView fluidView,Selection selection,
                 int x0,int y0,int x1,int y1,Matrix3x2f pose,ScreenRectangle scissorArea,
                 ScreenRectangle bounds,BoardGuide.Camera camera) implements PictureInPictureRenderState {
        public float scale(){return 1;}
    }
    GuideScene(MultiBufferSource.BufferSource buffers){
        super(buffers);
        try(var stack=MemoryStack.stackPush()){
            var lightDirections=Std140Builder.onStack(stack,Lighting.UBO_SIZE)
                    .putVec3(BoardGuide.KEY_LIGHT).putVec3(BoardGuide.FILL_LIGHT).get();
            lighting=RenderSystem.getDevice().createBuffer(()->"Mainframe guide lighting",GpuBuffer.USAGE_UNIFORM,lightDirections);
        }
    }
    @SubscribeEvent static void payload(net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent event) {
        event.register(BoardPacket.TYPE,(packet,context)->BoardGuide.receive(packet));
    }
    @SubscribeEvent static void setup(net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent event){
        event.register(Scene.class,GuideScene::new);
    }
    private static BlockModelRenderState model(net.minecraft.world.level.block.state.BlockState state){
        var result=new BlockModelRenderState();
        Minecraft.getInstance().getBlockModelResolver().update(result,state,CONTEXT);
        return result;
    }
    static void render(BoardGuide guide,GuiGraphicsExtractor graphics){
        var cells=new ArrayList<Cell>();
        var fluids=new ArrayList<BlockPos>();
        var models=new IdentityHashMap<net.minecraft.world.level.block.state.BlockState,BlockModelRenderState>();
        for(var cell:guide.layout.cells)if(guide.visible(cell)){
            if(cell.fluidSource()){
                fluids.add(cell.pos());
                continue;
            }
            cells.add(new Cell(cell.pos(),models.computeIfAbsent(guide.states.get(cell.pos()),GuideScene::model)));
            var flow=guide.flows.get(cell.pos());
            if(flow!=null)cells.add(new Cell(cell.pos(),models.computeIfAbsent(flow,GuideScene::model)));
        }
        var pose=new Matrix3x2f(graphics.pose());
        var clip=graphics.peekScissorStack();
        var area=new ScreenRectangle(guide.left,guide.top,guide.right-guide.left,guide.bottom-guide.top).transformMaxBounds(pose);
        var bounds=clip==null?area:area.intersection(clip);
        var selection=guide.selected==null?null:new Selection(guide.selected.pos(),guide.outline(guide.selected.pos()));
        fluids.sort(Comparator.comparing(pos->guide.states.get(pos).is(net.minecraft.world.level.block.Blocks.WATER)));
        if(bounds!=null)graphics.submitPictureInPictureRenderState(new Scene(cells,List.copyOf(fluids),fluids.isEmpty()?null:guide.fluidView(),
                selection,guide.left,guide.top,guide.right,guide.bottom,
                pose,clip,bounds,guide.camera()));
    }
    public Class<Scene> getRenderStateClass(){return Scene.class;}
    protected String getTextureLabel(){return "Mainframe construction guide";}
    @Override public void close(){
        try {super.close();}
        finally {perspective.close();lighting.close();}
    }

    @Override protected void renderToTexture(Scene scene,PoseStack ignored){
        var game=Minecraft.getInstance().gameRenderer;
        var features=game.getFeatureRenderDispatcher();
        // The texture supplies the viewport; the GUI's default pixel-space pose is unnecessary.
        var pose=new PoseStack();
        pose.mulPose(scene.camera().view());
        var previousLighting=RenderSystem.getShaderLights();
        RenderSystem.backupProjectionMatrix();
        try {
            RenderSystem.setProjectionMatrix(perspective.getBuffer(scene.camera().projection()),ProjectionType.PERSPECTIVE);
            RenderSystem.setShaderLights(lighting.slice());
            for(var cell:scene.cells()){
                pose.pushPose();var p=cell.pos();pose.translate(p.getX(),p.getY(),p.getZ());
                cell.model().submitMultiLayer(pose,features.getSubmitNodeStorage(),15728880,OverlayTexture.NO_OVERLAY,0);
                pose.popPose();
            }
            features.renderAllFeatures();
            bufferSource.endBatch();
            if(!scene.fluids().isEmpty()){
                var renderer=new FluidRenderer(Minecraft.getInstance().getModelManager().getFluidStateModelSet());
                for(var pos:scene.fluids()){
                    var state=scene.fluidView().getBlockState(pos);
                    var type=state.is(net.minecraft.world.level.block.Blocks.LAVA)?RenderTypes.entitySolid(TextureAtlas.LOCATION_BLOCKS):
                            RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS);
                    renderer.tesselate(scene.fluidView(),pos,
                            layer->new GuideFluidVertices(bufferSource.getBuffer(type),pose.last(),pos),state,state.getFluidState());
                }
                bufferSource.endBatch();
            }
            if(scene.selection()!=null){
                var p=scene.selection().pos();
                ShapeRenderer.renderShape(pose,bufferSource.getBuffer(RenderTypes.lines()),scene.selection().outline(),
                        p.getX(),p.getY(),p.getZ(),BoardGuide.SELECTION_COLOR,3);
                bufferSource.endBatch(RenderTypes.lines());
            }
        } finally {
            RenderSystem.restoreProjectionMatrix();
            if(previousLighting!=null)RenderSystem.setShaderLights(previousLighting);
            else game.getLighting().setupFor(Lighting.Entry.ITEMS_3D);
        }
    }
}
