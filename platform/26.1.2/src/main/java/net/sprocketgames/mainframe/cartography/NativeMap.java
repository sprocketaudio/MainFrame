package net.sprocketgames.mainframe.cartography;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

final class NativeMap extends MapClient.Chart {
    static boolean routeFloor(String name){
        var id=Identifier.tryParse(name);
        return id!=null && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(id)
                .map(block->block instanceof net.minecraft.world.level.block.StairBlock
                        || block instanceof net.minecraft.world.level.block.SlabBlock
                        || block.defaultBlockState().isCollisionShapeFullBlock(
                        net.minecraft.world.level.EmptyBlockGetter.INSTANCE,net.minecraft.core.BlockPos.ZERO)).orElse(false);
    }
    private static final Identifier TEXTURE=Identifier.fromNamespaceAndPath("mainframe","map_view");
    private DynamicTexture texture;
    private GuiGraphicsExtractor g;
    NativeMap(Screen parent,boolean compactSurvey){super(parent,compactSurvey);}
    static String username(net.minecraft.client.multiplayer.PlayerInfo info){return info.getProfile().name();}
    static void send(MapPacket p){net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(p);}
    @Override public void removed(){
        super.removed();
        if(texture!=null)minecraft.getTextureManager().release(TEXTURE);
        texture=null;
    }
    @Override void upload(int x,int y,int w,int h,Viewport viewport,boolean changed){
        if(texture==null || texture.getPixels().getWidth()!=w || texture.getPixels().getHeight()!=h){
            texture=new DynamicTexture("MainFrame cartography",w,h,false);
            minecraft.getTextureManager().register(TEXTURE,texture);
            changed=true;
        }
        if(changed){
            var image=texture.getPixels();
            for(int row=0;row<h;row++)for(int col=0;col<w;col++){
                int pixel=viewport.pixels[row*w+col];
                image.setPixel(col,row,pixel);
            }
            texture.upload();
        }
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,TEXTURE,x,y,0f,0f,w,h,w,h,0xffffffff);
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent e,boolean twice){return click(e.x(),e.y(),e.button());}
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent e){return release(e.button());}
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent e,double dx,double dy){return drag(e.button(),e.x(),e.y(),dx,dy);}
    @Override public void extractRenderState(GuiGraphicsExtractor graphics,int mx,int my,float partial){
        this.g=graphics;
        paint(new MapClient.Canvas(){
            public void item(net.minecraft.world.item.ItemStack stack,int x,int y){
                net.sprocketgames.mainframe.terminal.NativeResources.item(g,stack,x,y);
            }
            public void fill(int x,int y,int w,int h,int c){g.fill(x,y,x+w,y+h,c);}
            public void sprite(String id,int x,int y,int w,int h){
                g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,Identifier.fromNamespaceAndPath("mainframe","desktop/"+id),x,y,w,h);
            }
        },(x,y,s,c)->g.text(font,s,x,y,c,false),mx,my);
    }
}
