package net.sprocketgames.mainframe.wear;

import net.sprocketgames.mainframe.terminal.ItemHover;
import net.sprocketgames.mainframe.terminal.NativeResources;
import net.minecraft.client.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.*;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class NativeDisplay extends VisorClient.Panel {
    static void openQuickMenu(net.minecraft.world.InteractionHand hand){
        var screen=new NativeDisplay();
        screen.quickHand=hand;
        Minecraft.getInstance().setScreen(screen);
    }
    static long time(){return Minecraft.getInstance().level.getOverworldClockTime();}
    static String biome(net.minecraft.resources.ResourceKey<?> key){return key.identifier().toString();}
    static void register(IEventBus bus){
        bus.addListener((RegisterKeyMappingsEvent event)->{
            var category=KeyMapping.Category.register(net.minecraft.resources.Identifier.fromNamespaceAndPath("mainframe","optics"));
            var open=new KeyMapping("key.mainframe.visor",InputConstants.Type.KEYSYM,86,category);
            var mark=new KeyMapping("key.mainframe.waymark",InputConstants.Type.KEYSYM,-1,category);
            var map=new KeyMapping("key.mainframe.cartography",InputConstants.Type.KEYSYM,org.lwjgl.glfw.GLFW.GLFW_KEY_M,category);
            var survey=new KeyMapping("key.mainframe.survey",InputConstants.Type.KEYSYM,org.lwjgl.glfw.GLFW.GLFW_KEY_G,category);
            var pinnedOrder=new KeyMapping("key.mainframe.pinned_order",InputConstants.Type.KEYSYM,org.lwjgl.glfw.GLFW.GLFW_KEY_P,category);
            event.register(open);event.register(mark);event.register(map);event.register(survey);
            event.register(pinnedOrder);
            var nextOrder=new KeyMapping("key.mainframe.next_order",InputConstants.Type.KEYSYM,org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_BRACKET,category);
            var previousOrder=new KeyMapping("key.mainframe.previous_order",InputConstants.Type.KEYSYM,org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_BRACKET,category);
            event.register(nextOrder);
            event.register(previousOrder);
            NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post tick)->{
                var mc=Minecraft.getInstance();
                VisorTrail.tick(mc);
                while(nextOrder.consumeClick())if(mc.screen==null && VisorClient.device!=null)request("next","");
                while(previousOrder.consumeClick())if(mc.screen==null && VisorClient.device!=null)request("previous","");
                while(pinnedOrder.consumeClick())if(mc.screen==null && VisorClient.device!=null)
                    request("preference","pinned_order");
                while(open.consumeClick())if(VisorClient.device!=null && mc.screen==null)mc.setScreen(new NativeDisplay());
                while(map.consumeClick()){
                    if(mc.screen==null && mc.player!=null && mc.level!=null && VisorClient.device!=null
                            && VisorClient.device.running().contains("cartography"))
                        net.sprocketgames.mainframe.cartography.MapClient.open(null);
                }
                while(survey.consumeClick()){
                    if(mc.screen==null && mc.player!=null && mc.level!=null && VisorClient.device!=null
                            && VisorClient.device.running().contains("geological_survey"))
                        net.sprocketgames.mainframe.cartography.MapClient.quickSurvey();
                }
                while(mark.consumeClick())if(mc.screen==null)VisorClient.quickWaypoint();
            });
        });
        bus.addListener((EntityRenderersEvent.AddLayers event)->VisorLayer.register(event));
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Post event)->{
            VisorClient.partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
            VisorClient.hud(paint(event.getGuiGraphics()));
        });
    }
    static Overlay.Projection structuralProjection(Minecraft mc,VisorClient.Paint paint,int width,int height){
        var camera=mc.gameRenderer.getMainCamera();
        double scale=height*.5/Math.tan(Math.toRadians(camera.getFov()*.5));
        return new Overlay.Projection(camera.position(),Overlay.axis(camera.forwardVector()),
                Overlay.axis(camera.leftVector()).scale(-1),Overlay.axis(camera.upVector()),scale,width,height,paint);
    }
    static void request(String op,String value){
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new WearPacket(op,value));
    }
    static VisorClient.Paint paint(GuiGraphicsExtractor g){
        return new VisorClient.Paint(){
            public void sprite(String key,int x,int y,int w,int h){
                g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,net.minecraft.resources.Identifier.fromNamespaceAndPath("mainframe","desktop/"+key),x,y,w,h);
            }
            public void item(net.minecraft.world.item.ItemStack stack,int x,int y){
                NativeResources.item(g,stack,x,y);
            }
            public void itemTip(net.minecraft.world.item.ItemStack stack,int x,int y){
                g.setTooltipForNextFrame(Minecraft.getInstance().font,stack,x,y);
            }
            public void visor(int x,int y){
                NativeResources.item(g,Visors.basic().getDefaultInstance(),x,y);
            }
            public void tip(String text,int x,int y){
                g.setTooltipForNextFrame(Minecraft.getInstance().font,net.minecraft.network.chat.Component.literal(text),x,y);
            }
            public void box(int x,int y,int w,int h,int c){g.fill(x,y,x+w,y+h,c);}
            public void label(int x,int y,String text,int c){g.text(Minecraft.getInstance().font,text,x,y,c,false);}
            public void shadow(int x,int y,String text,int c){g.text(Minecraft.getInstance().font,text,x,y,c,true);}
            public void scaledShadow(int x,int y,String text,int colour,float scale){
                g.pose().pushMatrix();
                g.pose().translate(x,y);g.pose().scale(scale,scale);
                shadow(0,0,text,colour);
                g.pose().popMatrix();
            }
            public void compactCoordinates(int x,int y,int width,String[] numbers){
                g.pose().pushMatrix();
                g.pose().translate(x,y);g.pose().scale(.5f,.5f);
                NavigationHud.compactCoordinates(this,width,numbers);
                g.pose().popMatrix();
            }
        };
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){
        ItemHover.begin(this,x,y);
        draw(paint(g),x,y);
        search.extractRenderState(g,x,y,delta);
        rename.extractRenderState(g,x,y,delta);
        waypointName.extractRenderState(g,x,y,delta);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event){
        return renameKey(event.key()) || super.keyPressed(event);
    }
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,double dx,double dy){
        return event.button()==0 && dragScroll(event.y()) || super.mouseDragged(event,dx,dy);
    }
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event){
        return event.button()==0 && releaseScroll() || super.mouseReleased(event);
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean twice){return click(event.x(),event.y(),event.button()) || super.mouseClicked(event,twice);}
}
