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
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid="basecontrol", bus=EventBusSubscriber.Bus.MOD, value=Dist.CLIENT)
public final class PanelRenderer implements BlockEntityRenderer<NativePanel> {
    private PanelRenderer(BlockEntityRendererProvider.Context context) {}
    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DisplayRegistration.PANELS.get(), PanelRenderer::new);
    }
    static void watch(DisplayPacket.Watch packet) { PacketDistributor.sendToServer(packet); }
    static void touch(DisplayPacket.Touch p){PacketDistributor.sendToServer(p);}
    @Override public int getViewDistance() { return 48; }
    @Override public AABB getRenderBoundingBox(NativePanel panel) { return PanelClient.bounds(panel); }
    @Override public void render(NativePanel panel, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var data = PanelClient.view(panel,false);
        if (data == null) return;
        pose.pushPose();
        PanelClient.transform(pose,panel.getBlockState().getValue(BlockStateProperties.FACING),data,panel.dashboardPicture);
        var font = net.minecraft.client.Minecraft.getInstance().font;
        if(panel.dashboardPicture!=null){
            net.sprocketgames.basecontrol.client.DashboardPainter.draw(panel.dashboardPicture.board(),panel.dashboardPicture.values(),panel.dashboardPicture.charts(),net.sprocketgames.basecontrol.client.DashboardPainter.viewport(new net.sprocketgames.basecontrol.client.DashboardPainter.Surface(){
                private float layer;
                public void item(String id,int x,int y,int size){
                    var item=net.sprocketgames.basecontrol.terminal.DesktopResource.lookup("item",id);if(item==null || item.stack().isEmpty())return;
                    pose.pushPose();pose.translate(x+size/2f,y+size/2f,layer+=0.02f);pose.scale(size,-size,0.01f);
                    net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(item.stack(),net.minecraft.world.item.ItemDisplayContext.GUI,15728880,
                            net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,pose,buffers,panel.getLevel(),0);pose.popPose();
                }
                private void label(String s,int x,int y,int color,int bg){font.drawInBatch(s,x,y,color,false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,bg,15728880);}
                public void text(String s,int x,int y,int color){pose.pushPose();pose.translate(0,0,layer+=0.02f);label(s,x,y,color,0);pose.popPose();}
                public void text(String s,int x,int y,int color,int scale){pose.pushPose();pose.translate(x,y,layer+=0.02f);pose.scale(scale,scale,1);label(s,0,0,color,0);pose.popPose();}
                public void rect(int x,int y,int w,int h,int color){
                    if(w<=0 || h<=0)return;
                    float z=layer+=0.02f;
                    var matrix=pose.last();var vertices=buffers.getBuffer(net.minecraft.client.renderer.RenderType.debugQuads());
                    vertices.addVertex(matrix,x,y,z).setColor(color);
                    vertices.addVertex(matrix,x,y+h,z).setColor(color);
                    vertices.addVertex(matrix,x+w,y+h,z).setColor(color);
                    vertices.addVertex(matrix,x+w,y,z).setColor(color);
                }
            },PanelClient.map(data,panel.dashboardPicture),panel.dashboardPicture.profile().brightness()));
        }else PanelClient.draw(data,(text,x,y,color) -> font.drawInBatch(text,x,y,color,false,pose.last().pose(),
                buffers,Font.DisplayMode.NORMAL,0,15728880));
        pose.popPose();
    }
}
