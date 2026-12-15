package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class NativeResources {
    static boolean itemComponentsReady(){return StationPlatform.GUIDE_TABLET.get().builtInRegistryHolder().areComponentsBound();}

    static DesktopResource resolve(String family,String id){
        var key=Identifier.tryParse(id);
        if(key!=null)switch(family){
            case "item" -> {
                var item=BuiltInRegistries.ITEM.getOptional(key).orElse(null);
                if(item!=null){
                    var stack=item.getDefaultInstance();
                    return new DesktopResource(family,id,stack.getHoverName().getString(),stack);
                }
            }
            case "block" -> {
                var block=BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
                if(block!=null)return new DesktopResource(family,id,block.getName().getString(),block.asItem().getDefaultInstance());
            }
            case "fluid" -> {
                var fluid=BuiltInRegistries.FLUID.getOptional(key).orElse(null);
                if(fluid!=null)return new DesktopResource(family,id,fluid.getFluidType().getDescription().getString(),ItemStack.EMPTY);
            }

        }
        return new DesktopResource(family,id,id,ItemStack.EMPTY);
    }
    public static void draw(GuiGraphicsExtractor graphics,DesktopResource r,int x,int y){
        if(!r.stack().isEmpty()){
            graphics.item(r.stack(),x,y);
            return;
        }
        var key=Identifier.tryParse(r.id());if(key==null)return;
        var mc=Minecraft.getInstance();
        net.minecraft.client.renderer.texture.TextureAtlasSprite sprite=null;
        int color=-1;
        if(r.family().equals("fluid")){
            var fluid=BuiltInRegistries.FLUID.getOptional(key).orElse(null);
            if(fluid==null)return;
            var model=mc.getModelManager().getFluidStateModelSet().get(fluid.defaultFluidState());
            sprite=model.stillMaterial().sprite();
            if(model.fluidTintSource()!=null)color=model.fluidTintSource().color(fluid.defaultFluidState());
        }else if(r.family().equals("block")){
            var block=BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
            if(block==null)return;
            sprite=mc.getModelManager().getBlockStateModelSet().getParticleMaterial(block.defaultBlockState()).sprite();
        }
        if(sprite!=null){graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,sprite,x,y,16,16,color);}
    }

    private NativeResources(){}
}
