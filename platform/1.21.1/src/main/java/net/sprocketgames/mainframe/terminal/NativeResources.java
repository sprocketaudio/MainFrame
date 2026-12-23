package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class NativeResources {
    public static void item(GuiGraphics graphics,ItemStack stack,int x,int y){
        track(graphics,stack,x,y,16);
        graphics.renderItem(stack,x,y);
    }

    static void track(GuiGraphics graphics,ItemStack stack,int x,int y,int size){
        var pose=graphics.pose().last().pose();
        int left=Math.round(x*pose.m00()+pose.m30()),top=Math.round(y*pose.m11()+pose.m31());
        if(ItemHover.mouseX>=left && ItemHover.mouseY>=top && graphics.containsPointInScissor(ItemHover.mouseX,ItemHover.mouseY))
            ItemHover.item(stack,left,top,Math.round(size*pose.m00()),Math.round(size*pose.m11()));
    }

    static boolean itemComponentsReady(){return true;}

    static DesktopResource resolve(String family,String id){
        var key=ResourceLocation.tryParse(id);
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
            case "chemical" -> {
                if(net.neoforged.fml.ModList.get().isLoaded("mekanism"))return Chemicals.entry(id,key);
            }
        }
        return new DesktopResource(family,id,id,ItemStack.EMPTY);
    }
    public static void draw(GuiGraphics graphics,DesktopResource r,int x,int y){
        if(!r.stack().isEmpty()){
            item(graphics,r.stack(),x,y);
            return;
        }
        var key=ResourceLocation.tryParse(r.id());if(key==null)return;
        var mc=Minecraft.getInstance();
        net.minecraft.client.renderer.texture.TextureAtlasSprite sprite=null;
        int color=-1;
        if(r.family().equals("fluid")){
            var fluid=BuiltInRegistries.FLUID.getOptional(key).orElse(null);
            if(fluid==null)return;
            var ext=net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions.of(fluid);
            var texture=ext.getStillTexture();if(texture==null)return;
            sprite=mc.getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(texture);
            color=ext.getTintColor();
        }else if(r.family().equals("block")){
            var block=BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
            if(block==null)return;
            sprite=mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(block.defaultBlockState());
        }else if(r.family().equals("chemical") && net.neoforged.fml.ModList.get().isLoaded("mekanism")){
            var chem=Chemicals.get(key);
            if(chem==null)return;
            sprite=mc.getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(chem.getIcon());
            color=chem.getTint()|0xff000000;
        }
        if(sprite!=null){graphics.blit(x,y,0,16,16,sprite,((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,((color>>>24)&255)/255f);}
    }
    private static final class Chemicals {
        static mekanism.api.chemical.Chemical get(ResourceLocation key){return mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.getOptional(key).orElse(null);}
        static DesktopResource entry(String id,ResourceLocation key){
            var chem=get(key);
            return new DesktopResource("chemical",id,chem==null?id:chem.getTextComponent().getString(),ItemStack.EMPTY);
        }
    }
    private NativeResources(){}
}
