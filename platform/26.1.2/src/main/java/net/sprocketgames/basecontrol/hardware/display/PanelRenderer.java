package net.sprocketgames.basecontrol.hardware.display;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

@EventBusSubscriber(modid="basecontrol", value=Dist.CLIENT)
public final class PanelRenderer implements BlockEntityRenderer<NativePanel,PanelRenderer.State> {
    private PanelRenderer(BlockEntityRendererProvider.Context context) {}
    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DisplayRegistration.PANELS.get(), PanelRenderer::new);
    }
    static void watch(DisplayPacket.Watch packet) { ClientPacketDistributor.sendToServer(packet); }
    static void touch(DisplayPacket.Touch p){ClientPacketDistributor.sendToServer(p);}
    @Override public int getViewDistance() { return 48; }
    @Override public AABB getRenderBoundingBox(NativePanel panel) { return PanelClient.bounds(panel); }
    static final class State extends BlockEntityRenderState {
        DisplayPacket.Reading data;
        net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Picture picture;
        final java.util.Map<String,net.minecraft.client.renderer.item.ItemStackRenderState> icons=new java.util.HashMap<>();
        Direction facing;
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(NativePanel panel, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(panel,state,partial,camera,overlay);
        state.data = PanelClient.view(panel,false);
        state.picture=panel.dashboardPicture;
        state.icons.clear();
        if(state.picture!=null && state.data!=null)for(var widget:state.picture.board().widgets())if(widget.kind()==net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Kind.ICON && !widget.icon().isEmpty())
            state.icons.computeIfAbsent(widget.icon(),id->{
                var icon=new net.minecraft.client.renderer.item.ItemStackRenderState();var item=net.sprocketgames.basecontrol.terminal.DesktopResource.lookup("item",id);
                if(item!=null && !item.stack().isEmpty())net.minecraft.client.Minecraft.getInstance().getItemModelResolver().updateForTopItem(icon,item.stack(),net.minecraft.world.item.ItemDisplayContext.GUI,panel.getLevel(),null,0);
                return icon;
            });
        state.facing = panel.getBlockState().getValue(BlockStateProperties.FACING);
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.data == null) return;
        pose.pushPose();
        PanelClient.transform(pose,state.facing,state.data,state.picture);
        if(state.picture!=null){
            net.sprocketgames.basecontrol.client.DashboardPainter.draw(state.picture.board(),state.picture.values(),state.picture.charts(),net.sprocketgames.basecontrol.client.DashboardPainter.viewport(new net.sprocketgames.basecontrol.client.DashboardPainter.Surface(){
                private float layer;
                public void item(String id,int x,int y,int size){
                    var icon=state.icons.get(id);if(icon==null)return;
                    pose.pushPose();pose.translate(x+size/2f,y+size/2f,layer+=0.02f);pose.scale(size,-size,0.01f);
                    icon.submit(pose,collector,15728880,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,0);pose.popPose();
                }
                private void label(String s,int x,int y,int color,int bg){collector.order(2).submitText(pose,x,y,net.minecraft.network.chat.Component.literal(s).getVisualOrderText(),false,Font.DisplayMode.NORMAL,15728880,color,bg,0);}
                public void text(String s,int x,int y,int color){pose.pushPose();pose.translate(0,0,layer+=0.02f);label(s,x,y,color,0);pose.popPose();}
                public void text(String s,int x,int y,int color,int scale){pose.pushPose();pose.translate(x,y,layer+=0.02f);pose.scale(scale,scale,1);label(s,0,0,color,0);pose.popPose();}
                public void rect(int x,int y,int w,int h,int color){
                    if(w<=0 || h<=0)return;
                    float z=layer+=0.02f;
                    collector.order(layer<=0.021f?0:1).submitCustomGeometry(pose,net.minecraft.client.renderer.rendertype.RenderTypes.textBackground(),(matrix,vertices)->{
                        vertices.addVertex(matrix,x,y,z).setColor(color).setLight(15728880);
                        vertices.addVertex(matrix,x,y+h,z).setColor(color).setLight(15728880);
                        vertices.addVertex(matrix,x+w,y+h,z).setColor(color).setLight(15728880);
                        vertices.addVertex(matrix,x+w,y,z).setColor(color).setLight(15728880);
                    });
                }
            },PanelClient.map(state.data,state.picture),state.picture.profile().brightness()));
        }else PanelClient.draw(state.data,(text,x,y,color) -> collector.submitText(pose,x,y,text.getVisualOrderText(),false,
                Font.DisplayMode.NORMAL,15728880,color,0,0));
        pose.popPose();
    }
}
