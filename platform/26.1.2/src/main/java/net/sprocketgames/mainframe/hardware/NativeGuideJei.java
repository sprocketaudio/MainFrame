package net.sprocketgames.mainframe.hardware;

import java.util.HashSet;
import java.util.List;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.Row;

@JeiPlugin
public final class NativeGuideJei extends GuideJei {
    private static final IRecipeType<Row> FURNACE=IRecipeType.create("mainframe","induction_processing",Row.class);
    private static final IRecipeType<Row> EXTRACTOR=IRecipeType.create("mainframe","mineral_extraction",Row.class);

    private static final IRecipeType<Row> PRESS=IRecipeType.create("mainframe","industrial_pressing",Row.class);
    private static final IRecipeType<Row> LASER=IRecipeType.create("mainframe","laser_fabrication",Row.class);

    @Override public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath("mainframe","construction_guide");
    }

    @Override public void registerCategories(IRecipeCategoryRegistration registration){
        var gui=registration.getJeiHelpers().getGuiHelper();
        var cpu=gui.drawableBuilder(Identifier.fromNamespaceAndPath("mainframe","textures/gui/jei_cpu.png"),0,0,16,16)
                .setTextureSize(16,16).build();
        registration.addRecipeCategories(
                new Category(FURNACE,"induction_furnace",gui.createDrawableItemStack(stack("induction_furnace")),cpu),
                new Category(EXTRACTOR,"mineral_extractor",gui.createDrawableItemStack(stack("mineral_extractor")),cpu),
                new Category(PRESS,"industrial_press",gui.createDrawableItemStack(stack("industrial_press")),cpu),
                new Category(LASER,"laser_fabricator",gui.createDrawableItemStack(stack("laser_fabricator")),cpu));
    }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration registration){
        registration.addCraftingStation(FURNACE,stack("induction_furnace").getItem());
        registration.addCraftingStation(EXTRACTOR,stack("mineral_extractor").getItem());
        registration.addCraftingStation(PRESS,stack("industrial_press").getItem());
        registration.addCraftingStation(LASER,stack("laser_fabricator").getItem());
    }

    @Override public void onRuntimeAvailable(IJeiRuntime runtime){
        super.onRuntimeAvailable(runtime);
        var registered=new HashSet<Row>();
        var manager=runtime.getRecipeManager();
        manager.createRecipeCategoryLookup().get().count();
        JeiManufacturingOrder.apply(Minecraft.getInstance().gameDirectory.toPath());
        ProductionCatalogue.listen(rows->{
            var visible=new HashSet<>(rows);
            for(var type:List.of(FURNACE,EXTRACTOR,PRESS,LASER)){
                var selected=rows.stream().filter(r->type(r)==type).toList();
                var additions=selected.stream().filter(r->!registered.contains(r)).toList();
                var restored=selected.stream().filter(registered::contains).toList();
                var obsolete=registered.stream().filter(r->type(r)==type && !visible.contains(r)).toList();
                if(!additions.isEmpty())manager.addRecipes(type,additions);
                if(!restored.isEmpty())manager.unhideRecipes(type,restored);
                if(!obsolete.isEmpty())manager.hideRecipes(type,obsolete);
            }
            registered.addAll(rows);
        });
    }

    @Override public void onRuntimeUnavailable(){
        ProductionCatalogue.listen(rows->{});
        super.onRuntimeUnavailable();
    }

    private static IRecipeType<Row> type(Row row){
        return switch(row.machine()){
            case "industrial_press" -> PRESS;
            case "laser_fabricator" -> LASER;
            case "mineral_extractor" -> EXTRACTOR;
            default -> FURNACE;
        };
    }
    private static net.minecraft.world.item.ItemStack stack(String id){return ProductionCatalogue.stack("mainframe:"+id,1);}

    private record Category(IRecipeType<Row> type,String machine,IDrawable icon,IDrawable cpu) implements IRecipeCategory<Row> {
        @Override public IRecipeType<Row> getRecipeType(){return type;}
        @Override public Component getTitle(){return Component.translatable("block.mainframe."+machine);}
        @Override public IDrawable getIcon(){return icon;}
        @Override public int getWidth(){return ProductionRecipeLayout.WIDTH;}
        @Override public int getHeight(){return ProductionRecipeLayout.HEIGHT;}
        @Override public void setRecipe(IRecipeLayoutBuilder layout,Row row,IFocusGroup focuses){
            var design=ProductionRecipeLayout.of(row);
            int y=ProductionRecipeLayout.SLOT_Y;
            int index=0;
            if(row.ingredients().isEmpty()){
                layout.addInputSlot(design.inputX(index++),y)
                        .addItemStacks(List.of(ProductionCatalogue.stack(row.input(),row.inputs())));
            }else for(var ingredient:row.ingredients()){
                layout.addInputSlot(design.inputX(index++),y).addItemStacks(ingredient.items().stream()
                        .map(id->ProductionCatalogue.stack(id,ingredient.count())).toList());
            }
            if(row.reagents()>0)layout.addInputSlot(design.inputX(index),y)
                    .addItemStacks(List.of(ProductionCatalogue.stack(row.reagent(),row.reagents())));
            layout.addOutputSlot(ProductionRecipeLayout.OUTPUT_X,y)
                    .addItemStacks(List.of(ProductionCatalogue.stack(row.output(),row.outputs())));
            for(int i=0;i<row.attachments().size();i++)
                layout.addSlot(RecipeIngredientRole.CRAFTING_STATION,design.attachmentX(i),ProductionRecipeLayout.ATTACHMENT_Y)
                        .addItemStacks(List.of(ProductionCatalogue.stack(row.attachments().get(i),1)));
        }
        @Override public void draw(Row row,IRecipeSlotsView slots,GuiGraphicsExtractor graphics,double mx,double my){
            var design=ProductionRecipeLayout.of(row);
            var font=Minecraft.getInstance().font;
            var stage=Component.translatable("mainframe.jei.production."+(row.ingredients().isEmpty()?row.stage():"standard"));
            if(!row.yield().isEmpty())stage.append(" ("+row.yield()+"×)");
            graphics.text(font,stage,2,5,0xff333333,false);
            for(int i=0;i<design.inputs();i++)
                slotFrame(graphics,design.inputX(i),design.inputColour(i,row.reagents()>0));
            slotFrame(graphics,ProductionRecipeLayout.OUTPUT_X,ProductionRecipeLayout.OUTPUT);
            for(int i=0;i<row.attachments().size();i++){
                int accent=design.attachmentX(i)+6;
                graphics.fill(accent,18,accent+4,19,ProductionRecipeLayout.ATTACHMENT);
            }
            int filled=(int)(System.nanoTime()/75_000_000L%(design.segmentCount()+1));
            for(int i=0;i<design.segmentCount();i++){
                int x=design.segmentX(i);
                graphics.fill(x,29,x+4,37,i<filled?0xff648b85:0xffb3b8b3);
            }
            var work=Component.translatable("mainframe.jei.production.work",
                    java.text.NumberFormat.getIntegerInstance(java.util.Locale.ROOT).format(row.work()));
            int x=design.barCenter()-(19+font.width(work))/2;
            cpu.draw(graphics,x,ProductionRecipeLayout.WORK_Y);
            graphics.text(font,work,x+19,ProductionRecipeLayout.WORK_Y+4,0xff333333,false);
        }
        private static void slotFrame(GuiGraphicsExtractor graphics,int x,int color){
            int y=ProductionRecipeLayout.SLOT_Y;
            graphics.fill(x-1,y-1,x+17,y+17,color);
            graphics.fill(x,y,x+16,y+16,0xffdeded9);
        }
        @Override public void getTooltip(mezz.jei.api.gui.builder.ITooltipBuilder tooltip,Row row,IRecipeSlotsView slots,double x,double y){
            var design=ProductionRecipeLayout.of(row);
            if(y>=ProductionRecipeLayout.WORK_Y && y<ProductionRecipeLayout.WORK_Y+16 && x>=design.barStart() && x<design.barEnd()){
                tooltip.add(Component.translatable("mainframe.jei.production.work_hint"));
                tooltip.add(Component.translatable("mainframe.jei.production.work_hint_description"));
                tooltip.add(Component.translatable("mainframe.jei.production.work_hint_compare"));
            }
        }
    }
}
