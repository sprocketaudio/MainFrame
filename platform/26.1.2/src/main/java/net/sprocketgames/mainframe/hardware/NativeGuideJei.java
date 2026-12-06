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
        registration.addRecipeCategories(
                new Category(FURNACE,"induction_furnace",gui.createDrawableItemStack(stack("induction_furnace"))),
                new Category(EXTRACTOR,"mineral_extractor",gui.createDrawableItemStack(stack("mineral_extractor"))),
                new Category(PRESS,"industrial_press",gui.createDrawableItemStack(stack("industrial_press"))),
                new Category(LASER,"laser_fabricator",gui.createDrawableItemStack(stack("laser_fabricator"))));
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

    private record Category(IRecipeType<Row> type,String machine,IDrawable icon) implements IRecipeCategory<Row> {
        @Override public IRecipeType<Row> getRecipeType(){return type;}
        @Override public Component getTitle(){return Component.translatable("block.mainframe."+machine);}
        @Override public IDrawable getIcon(){return icon;}
        @Override public int getWidth(){return 175;}
        @Override public int getHeight(){return 74;}
        @Override public void setRecipe(IRecipeLayoutBuilder layout,Row row,IFocusGroup focuses){
            if(!row.ingredients().isEmpty()){
                int x=7;
                for(var ingredient:row.ingredients()){
                    layout.addInputSlot(x,23).setStandardSlotBackground().addItemStacks(ingredient.items().stream()
                            .map(id->ProductionCatalogue.stack(id,ingredient.count())).toList());
                    x+=22;
                }
                layout.addOutputSlot(83,23).setOutputSlotBackground()
                        .addItemStacks(List.of(ProductionCatalogue.stack(row.output(),row.outputs())));
                return;
            }
            layout.addInputSlot(7,23).setStandardSlotBackground().addItemStacks(List.of(ProductionCatalogue.stack(row.input(),row.inputs())));
            if(row.reagents()>0)layout.addInputSlot(32,23).setStandardSlotBackground()
                    .addItemStacks(List.of(ProductionCatalogue.stack(row.reagent(),row.reagents())));
            layout.addOutputSlot(83,23).setOutputSlotBackground().addItemStacks(List.of(ProductionCatalogue.stack(row.output(),row.outputs())));
            if(!row.stage().equals("standard")){
                layout.addSlot(RecipeIngredientRole.CRAFTING_STATION,87,55).setStandardSlotBackground()
                        .addItemStacks(List.of(stack(type==EXTRACTOR?"resonance_controller":"thermal_regulator")));
                if(row.stage().equals("assisted"))layout.addSlot(RecipeIngredientRole.CRAFTING_STATION,111,55)
                        .setStandardSlotBackground().addItemStacks(List.of(stack("reagent_injector")));
            }
        }
        @Override public void draw(Row row,IRecipeSlotsView slots,GuiGraphicsExtractor graphics,double mx,double my){
            var font=Minecraft.getInstance().font;
            var stage=!row.ingredients().isEmpty()?"mainframe.jei.production."+row.stage():"mainframe.station.production."+(type==EXTRACTOR?"extraction.":"recovery.")+row.stage();
            graphics.text(font,Component.translatable(stage),6,5,0xff333333,false);
            graphics.text(font,Component.literal("→"),row.ingredients().isEmpty()?62:70,27,0xff444444,false);
            graphics.text(font,Component.translatable("mainframe.jei.production.work",row.work()),106,27,0xff444444,false);
            if(row.ingredients().isEmpty() && !row.stage().equals("standard"))graphics.text(font,
                    Component.translatable("mainframe.jei.production.attachments"),6,59,0xff444444,false);
        }
    }
}
