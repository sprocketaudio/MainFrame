package net.sprocketgames.mainframe.cartography;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

final class NativeMap extends MapClient.Chart {
    static boolean routeFloor(String name){
        var id=ResourceLocation.tryParse(name);
        return id!=null && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(id)
                .map(block->block instanceof net.minecraft.world.level.block.StairBlock
                        || block instanceof net.minecraft.world.level.block.SlabBlock
                        || block.defaultBlockState().isCollisionShapeFullBlock(
                        net.minecraft.world.level.EmptyBlockGetter.INSTANCE,net.minecraft.core.BlockPos.ZERO)).orElse(false);
    }
    private static final ResourceLocation TEXTURE=ResourceLocation.fromNamespaceAndPath("mainframe","map_view");
    private DynamicTexture texture;
    private GuiGraphics g;
    NativeMap(Screen parent,boolean compactSurvey){
        super(parent,compactSurvey);
        minecraft=net.minecraft.client.Minecraft.getInstance();
        font=minecraft.font;
    }
    static String username(net.minecraft.client.multiplayer.PlayerInfo info){return info.getProfile().getName();}
    static void send(MapPacket p){net.neoforged.neoforge.network.PacketDistributor.sendToServer(p);}
    @Override public void removed(){
        super.removed();
        if(texture!=null)minecraft.getTextureManager().release(TEXTURE);
        texture=null;
    }
    @Override void upload(int x,int y,int w,int h,Viewport viewport,boolean changed){
        if(texture==null || texture.getPixels().getWidth()!=w || texture.getPixels().getHeight()!=h){
            texture=new DynamicTexture(w,h,false);
            minecraft.getTextureManager().register(TEXTURE,texture);
            changed=true;
        }
        if(changed){
            var image=texture.getPixels();
            for(int row=0;row<h;row++)for(int col=0;col<w;col++){
                int pixel=viewport.pixels[row*w+col];
                image.setPixelRGBA(col,row,(pixel&0xff00ff00)|((pixel&255)<<16)|((pixel>>16)&255));
            }
            texture.upload();
        }
        g.blit(TEXTURE,x,y,0f,0f,w,h,w,h);
    }
    @Override public boolean mouseClicked(double x,double y,int button){return click(x,y,button);}
    @Override public boolean mouseReleased(double x,double y,int button){return release(button);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){return drag(button,x,y,dx,dy);}
    @Override public void render(GuiGraphics graphics,int mx,int my,float partial){
        this.g=graphics;
        paint(new MapClient.Canvas(){
            public void item(net.minecraft.world.item.ItemStack stack,int x,int y){
                net.sprocketgames.mainframe.terminal.NativeResources.item(g,stack,x,y);
            }
            public void fill(int x,int y,int w,int h,int c){g.fill(x,y,x+w,y+h,c);}
            public void sprite(String id,int x,int y,int w,int h){
                net.sprocketgames.mainframe.terminal.StationScreen.drawSprite(g,id,x,y,w,h);
            }
        },(x,y,s,c)->g.drawString(font,s,x,y,c,false),mx,my);
    }
}
