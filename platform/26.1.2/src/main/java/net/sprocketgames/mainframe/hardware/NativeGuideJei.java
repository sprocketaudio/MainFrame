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
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IModIngredientRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue;
import net.sprocketgames.mainframe.hardware.RecoveryJeiRecipes.Display;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteSync;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteText;

@JeiPlugin
public final class NativeGuideJei extends GuideJei {
    private IJeiRuntime runtime;
    private static final IRecipeType<MaterialRouteView.Route> SYNTHESIS=IRecipeType.create("mainframe","material_synthesis",MaterialRouteView.Route.class);
    private static final IRecipeType<BiologicalCatalogue.Display> BIO=IRecipeType.create("mainframe","bio_synthesis",BiologicalCatalogue.Display.class);
    private static final IRecipeType<Display> FURNACE=IRecipeType.create("mainframe","induction_processing",Display.class);
    private static final IRecipeType<Display> EXTRACTOR=IRecipeType.create("mainframe","mineral_extraction",Display.class);

    private static final IRecipeType<Display> PRESS=IRecipeType.create("mainframe","industrial_pressing",Display.class);
    private static final IRecipeType<Display> LASER=IRecipeType.create("mainframe","laser_fabrication",Display.class);

    @Override public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath("mainframe","construction_guide");
    }

    @Override public void registerIngredients(IModIngredientRegistration registration){
        NativeJeiSignatures.register(registration);
    }

    @Override public void registerRecipeTransferHandlers(mezz.jei.api.registration.IRecipeTransferRegistration registration){
        for(var type:List.of(PRESS,LASER,FURNACE,EXTRACTOR)){
            registration.addRecipeTransferHandler(new mezz.jei.api.recipe.transfer.IRecipeTransferHandler<net.sprocketgames.mainframe.terminal.PhysicalMenu,Display>(){
                public Class<net.sprocketgames.mainframe.terminal.PhysicalMenu> getContainerClass(){return net.sprocketgames.mainframe.terminal.PhysicalMenu.class;}
                public java.util.Optional<net.minecraft.world.inventory.MenuType<net.sprocketgames.mainframe.terminal.PhysicalMenu>> getMenuType(){return java.util.Optional.empty();}
                public IRecipeType<Display> getRecipeType(){return type;}
                public mezz.jei.api.recipe.transfer.IRecipeTransferError transferRecipe(net.sprocketgames.mainframe.terminal.PhysicalMenu menu,Display display,
                        IRecipeSlotsView slots,net.minecraft.world.entity.player.Player player,boolean maximum,boolean execute){
                    return net.sprocketgames.mainframe.terminal.MachineJei.transfer(registration.getTransferHelper(),menu,
                            display.row(),display.inputs(),slots,player,maximum,execute);
                }
            },type);
        }
    }

    @Override public void registerGuiHandlers(mezz.jei.api.registration.IGuiHandlerRegistration registration){
        net.sprocketgames.mainframe.terminal.MachineJei.register(registration);
        registration.addGuiContainerHandler(net.sprocketgames.mainframe.platform.ComputerScreen.class,
                new mezz.jei.api.gui.handlers.IGuiContainerHandler<net.sprocketgames.mainframe.platform.ComputerScreen>(){
                    @Override public List<net.minecraft.client.renderer.Rect2i> getGuiExtraAreas(net.sprocketgames.mainframe.platform.ComputerScreen screen){
                        return List.of(new net.minecraft.client.renderer.Rect2i(0,0,screen.width,screen.height));
                    }
                });
        registration.addGuiContainerHandler(net.sprocketgames.mainframe.hardware.power.BoilerScreen.class,
                new mezz.jei.api.gui.handlers.IGuiContainerHandler<net.sprocketgames.mainframe.hardware.power.BoilerScreen>(){
                    @Override public List<net.minecraft.client.renderer.Rect2i> getGuiExtraAreas(net.sprocketgames.mainframe.hardware.power.BoilerScreen screen){
                        return List.of(new net.minecraft.client.renderer.Rect2i(0,0,screen.width,screen.height));
                    }
                });
    }

    @Override public void registerCategories(IRecipeCategoryRegistration registration){
        var gui=registration.getJeiHelpers().getGuiHelper();
        var cpu=gui.drawableBuilder(Identifier.fromNamespaceAndPath("mainframe","textures/gui/jei_cpu.png"),0,0,16,16)
                .setTextureSize(16,16).build();
        var gpu=gui.drawableBuilder(Identifier.fromNamespaceAndPath("mainframe","textures/gui/jei_gpu.png"),0,0,16,16)
                .setTextureSize(16,16).build();
        var synthesiser=gui.createDrawableItemStack(stack("material_synthesiser"));
        var synthesis=new SynthesisRoute(synthesiser,cpu,gpu);
        var synthesisLink=new RecoveryJeiRecipes.SynthesisLink(()->runtime,synthesis,synthesisButton(synthesiser));
        registration.addRecipeCategories(synthesis,NativeJeiSignatures.category(gui,gpu),
                new Category(FURNACE,"induction_furnace",gui.createDrawableItemStack(stack("induction_furnace")),cpu,synthesisLink),
                new Category(EXTRACTOR,"mineral_extractor",gui.createDrawableItemStack(stack("mineral_extractor")),cpu,synthesisLink),
                new Category(PRESS,"industrial_press",gui.createDrawableItemStack(stack("industrial_press")),cpu,null),
                new Category(LASER,"laser_fabricator",gui.createDrawableItemStack(stack("laser_fabricator")),cpu,null));
    }

    private static IDrawable synthesisButton(IDrawable icon){
        var background=Identifier.withDefaultNamespace("widget/button");
        return new IDrawable(){
            @Override public int getWidth(){return RecoveryJeiRecipes.LINK_SIZE;}
            @Override public int getHeight(){return RecoveryJeiRecipes.LINK_SIZE;}
            @Override public void draw(GuiGraphicsExtractor graphics,int x,int y){
                graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,background,x,y,getWidth(),getHeight());
                icon.draw(graphics,x+1,y+1);
            }
        };
    }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration registration){
        registration.addCraftingStation(SYNTHESIS,stack("material_synthesiser").getItem());
        NativeJeiSignatures.registerCatalysts(registration);
        registration.addCraftingStation(FURNACE,stack("induction_furnace").getItem());
        registration.addCraftingStation(EXTRACTOR,stack("mineral_extractor").getItem());
        registration.addCraftingStation(PRESS,stack("industrial_press").getItem());
        registration.addCraftingStation(LASER,stack("laser_fabricator").getItem());
    }

    @Override public void registerAdvanced(mezz.jei.api.registration.IAdvancedRegistration registration){
        registration.addSimpleRecipeManagerPlugin(SYNTHESIS,new MaterialJeiRows.Lookup<>(
                MaterialJeiRows::routes,MaterialJeiRows::uses,(row,ingredient)->!row.mystery() && ingredient.getItemStack()
                        .filter(stack->MaterialJeiRows.matches(stack,row.output())).isPresent()));
        registration.addSimpleRecipeManagerPlugin(NativeJeiSignatures.MINING,JeiSignatures.miningLookup());
    }

    @Override public void onRuntimeAvailable(IJeiRuntime runtime){
        super.onRuntimeAvailable(runtime);
        net.sprocketgames.mainframe.terminal.StationClient.viewerFocus(runtime.getIngredientListOverlay()::hasKeyboardFocus);
        this.runtime=runtime;
        var registered=new HashSet<Display>();
        var manager=runtime.getRecipeManager();
        manager.createRecipeCategoryLookup().get().count();
        JeiManufacturingOrder.apply(Minecraft.getInstance().gameDirectory.toPath());
        MaterialRouteSync.listen(view->{
            JeiSignatures.refresh(runtime.getIngredientManager(),view);
            if(view.families().isEmpty())manager.hideRecipeCategory(NativeJeiSignatures.MINING);
            else manager.unhideRecipeCategory(NativeJeiSignatures.MINING);
            if(MaterialJeiRows.routes().isEmpty()){
                manager.hideRecipeCategory(SYNTHESIS);
            }else{
                manager.unhideRecipeCategory(SYNTHESIS);
            }
        });
        ProductionCatalogue.listen(synced->{
            var rows=RecoveryJeiRecipes.group(synced);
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
        runtime=null;
        MaterialRouteSync.listen(view->{});
        ProductionCatalogue.listen(rows->{});
        super.onRuntimeUnavailable();
        net.sprocketgames.mainframe.terminal.StationClient.viewerFocus(()->false);
    }

    private record BioCategory(IDrawable icon) implements IRecipeCategory<BiologicalCatalogue.Display> {
        @Override public IRecipeType<BiologicalCatalogue.Display> getRecipeType(){return BIO;}
        @Override public Component getTitle(){return Component.translatable("mainframe.bio.title");}
        @Override public IDrawable getIcon(){return icon;}
        @Override public int getWidth(){return 176;}
        @Override public int getHeight(){return 64;}
        @Override public void setRecipe(IRecipeLayoutBuilder layout,BiologicalCatalogue.Display row,IFocusGroup focuses){
            if(!MaterialRouteSync.view().biology().contains(row))return;
            var recipe=row.recipe();
            var product=recipe.product();
            layout.addSlot(RecipeIngredientRole.CRAFTING_STATION,4,6).addItemStacks(List.of(stack("optical_visor")));
            if(!recipe.input().isEmpty())layout.addInputSlot(4,38).addItemStacks(List.of(ProductionCatalogue.stack(recipe.input(),recipe.inputCount())));
            var attachments=BioJei.attachments(row);
            int x=154-19*(attachments.size()-1);
            for(String module:attachments){
                layout.addSlot(RecipeIngredientRole.CRAFTING_STATION,x,6).addItemStacks(List.of(stack(module)));
                x+=19;
            }
            layout.addOutputSlot(154,38).addItemStacks(List.of(ProductionCatalogue.stack(product.item(),product.quantity())));
        }
        @Override public void draw(BiologicalCatalogue.Display row,IRecipeSlotsView slots,GuiGraphicsExtractor graphics,double mx,double my){
            if(!MaterialRouteSync.view().biology().contains(row))return;
            var font=Minecraft.getInstance().font;
            var lines=BioJei.lines(row);
            int topWidth=126-19*BioJei.attachments(row).size();
            for(int i=0;i<lines.size();i++){
                var text=font.plainSubstrByWidth(lines.get(i).getString(),i<2?topWidth:126);
                graphics.text(font,text,25,4+i*12+(i>=2?8:0),i==0?0xff513568:0xff383838,false);
            }
        }
    }

    private record SynthesisRoute(IDrawable icon,IDrawable cpu,IDrawable gpu) implements IRecipeCategory<MaterialRouteView.Route>{
        @Override public IRecipeType<MaterialRouteView.Route> getRecipeType(){return SYNTHESIS;}
        @Override public Component getTitle(){return MaterialRouteText.text("synthesis_heading");}
        @Override public IDrawable getIcon(){return icon;}
        @Override public int getWidth(){return SynthesisRecipeCard.WIDTH;}
        @Override public int getHeight(){return SynthesisRecipeCard.HEIGHT;}
        @Override public void setRecipe(IRecipeLayoutBuilder layout,MaterialRouteView.Route row,IFocusGroup focuses){
            if(row.mystery() || MaterialJeiRows.current(row)==null)return;
            layout.addOutputSlot(SynthesisRecipeCard.OUTPUT_X,SynthesisRecipeCard.OUTPUT_Y)
                    .addItemStacks(List.of(ProductionCatalogue.stack(row.output(),row.yield())))
                    .addRichTooltipCallback((slot,tip)->tip.add(MaterialRouteText.produces(row.yield())));
            var attachments=MaterialJeiRows.attachments(row);
            for(int i=0;i<attachments.size();i++){
                layout.addSlot(RecipeIngredientRole.CRAFTING_STATION,ProductionRecipeLayout.attachmentX(i,attachments.size()),ProductionRecipeLayout.ATTACHMENT_Y)
                        .addItemStacks(List.of(stack(attachments.get(i))))
                        .addRichTooltipCallback((slot,tip)->tip.add(Component.translatable("mainframe.jei.synthesis.installed")));
            }
            var content=SynthesisRecipeCard.of(row);
            layout.addInputSlot(SynthesisRecipeCard.SIGNATURE_X,SynthesisRecipeCard.REQUIREMENT_Y)
                    .add(JeiSignatures.TYPE,JeiSignatures.input(row))
                    .addRichTooltipCallback((slot,tip)->tip.add(content.signatureTooltip()));
            for(var requirement:content.requirements()){
                var role=RecipeIngredientRole.CRAFTING_STATION;
                layout.addSlot(role,SynthesisRecipeCard.requirementX(requirement),SynthesisRecipeCard.REQUIREMENT_Y)
                        .addItemStacks(List.of(ProductionCatalogue.stack(requirement.id(),1)))
                        .addRichTooltipCallback((slot,tip)->tip.add(SynthesisRecipeCard.requirementTooltip(requirement)));
            }
        }
        @Override public void draw(MaterialRouteView.Route row,IRecipeSlotsView slots,GuiGraphicsExtractor graphics,double mx,double my){
            if(row.mystery()){net.sprocketgames.mainframe.client.MysteryIcon.draw(graphics::fill,getWidth()/2-8,getHeight()/2-8,0xff335958);return;}
            var current=MaterialJeiRows.current(row);
            if(current==null)return;
            var content=SynthesisRecipeCard.of(current);
            SynthesisRecipeCard.draw(graphics::fill,content);
            var font=Minecraft.getInstance().font;
            drawFitted(graphics,font,content.heading());
            var cpuWork=content.work(font,false);
            var gpuWork=content.work(font,true);
            cpu.draw(graphics,cpuWork.x(),cpuWork.y());
            gpu.draw(graphics,gpuWork.x(),gpuWork.y());
            drawFitted(graphics,font,cpuWork.text());
            drawFitted(graphics,font,gpuWork.text());
            if(!current.unlocked())drawLock(graphics,SynthesisRecipeCard.OUTPUT_X+20,SynthesisRecipeCard.OUTPUT_Y+8);
        }
        @Override public void getTooltip(mezz.jei.api.gui.builder.ITooltipBuilder tooltip,MaterialRouteView.Route row,IRecipeSlotsView slots,double x,double y){
            if(row.mystery()){MaterialRouteText.mystery(row.hint()).forEach(tooltip::add);return;}
            var current=MaterialJeiRows.current(row);
            if(current==null)return;
            var font=Minecraft.getInstance().font;
            var content=SynthesisRecipeCard.of(current);
            if(content.work(font,false).contains(x,y)){
                tooltip.add(Component.translatable("mainframe.jei.synthesis.cpu"));
                tooltip.add(Component.translatable("mainframe.jei.synthesis.cpu_hint"));
            }else if(content.work(font,true).contains(x,y)){
                tooltip.add(Component.translatable("mainframe.jei.synthesis.gpu"));
                tooltip.add(Component.translatable("mainframe.jei.synthesis.gpu_hint"));
                if(current.minMips()>0)tooltip.add(MaterialRouteText.text("min_mips",current.minMips()));
            }else MaterialRouteText.tooltip(current,MaterialJeiRows.family(current)).forEach(tooltip::add);
        }
    }

    static void drawFitted(GuiGraphicsExtractor graphics,net.minecraft.client.gui.Font font,SynthesisRecipeCard.Text line){
        int width=font.width(line.label());
        if(width==0)return;
        if(width<=line.width()){
            graphics.text(font,line.label(),line.x(),line.y(),line.colour(),false);
            return;
        }
        float scale=line.width()/(float)width;
        graphics.pose().pushMatrix();
        graphics.pose().translate(line.x(),line.y());
        graphics.pose().scale(scale,1);
        graphics.text(font,line.label(),0,0,line.colour(),false);
        graphics.pose().popMatrix();
    }

    private static void drawLock(GuiGraphicsExtractor graphics,int x,int y){
        graphics.fill(x,y+2,x+5,y+6,0xff493719);
        graphics.fill(x+1,y+3,x+4,y+5,0xffedc27b);
        graphics.fill(x+1,y,x+4,y+1,0xffedc27b);
        graphics.fill(x,y+1,x+1,y+3,0xffedc27b);
        graphics.fill(x+4,y+1,x+5,y+3,0xffedc27b);
    }

    private static IRecipeType<Display> type(Display display){
        return switch(display.row().machine()){
            case "industrial_press" -> PRESS;
            case "laser_fabricator" -> LASER;
            case "mineral_extractor" -> EXTRACTOR;
            default -> FURNACE;
        };
    }
    private static net.minecraft.world.item.ItemStack stack(String id){return ProductionCatalogue.stack("mainframe:"+id,1);}

    private record Category(IRecipeType<Display> type,String machine,IDrawable icon,IDrawable cpu,
                            RecoveryJeiRecipes.SynthesisLink synthesisLink) implements IRecipeCategory<Display> {
        @Override public IRecipeType<Display> getRecipeType(){return type;}
        @Override public Component getTitle(){return Component.translatable("block.mainframe."+machine);}
        @Override public IDrawable getIcon(){return icon;}
        @Override public int getWidth(){return ProductionRecipeLayout.WIDTH;}
        @Override public int getHeight(){return ProductionRecipeLayout.HEIGHT;}
        @Override public void createRecipeExtras(IRecipeExtrasBuilder extras,Display display,IFocusGroup focuses){
            if(synthesisLink!=null)synthesisLink.add(extras,display);
        }
        @Override public void setRecipe(IRecipeLayoutBuilder layout,Display display,IFocusGroup focuses){
            layout.moveRecipeTransferButton(getWidth()-14,getHeight()-14);
            if(display.row().stage().equals("mystery"))return;
            var row=display.row();
            var design=ProductionRecipeLayout.of(row);
            int y=ProductionRecipeLayout.SLOT_Y;
            int index=0;
            if(row.ingredients().isEmpty()){
                layout.addInputSlot(design.inputX(index++),y)
                        .addItemStacks(display.inputs().stream().map(input->ProductionCatalogue.stack(input,row.inputs())).toList());
            }else for(var ingredient:row.ingredients()){
                layout.addInputSlot(design.inputX(index++),y).addItemStacks(ingredient.items().stream()
                        .map(id->ProductionCatalogue.stack(id,ingredient.count())).toList());
            }
            if(row.reagents()>0)layout.addInputSlot(design.inputX(index),y)
                    .addItemStacks(List.of(ProductionCatalogue.stack(row.reagent(),row.reagents())));
            layout.addOutputSlot(ProductionRecipeLayout.OUTPUT_X,y)
                    .addItemStacks(List.of(ProductionCatalogue.stack(row.output(),row.outputs())));
            var attachments=display.attachments();
            for(int i=0;i<attachments.size();i++){
                layout.addSlot(RecipeIngredientRole.CRAFTING_STATION,design.attachmentX(i),ProductionRecipeLayout.ATTACHMENT_Y)
                        .addItemStacks(List.of(stack(attachments.get(i))));
            }
        }
        @Override public void draw(Display display,IRecipeSlotsView slots,GuiGraphicsExtractor graphics,double mx,double my){
            if(display.row().stage().equals("mystery")){net.sprocketgames.mainframe.client.MysteryIcon.draw(graphics::fill,getWidth()/2-8,getHeight()/2-8,0xff335958);return;}
            var row=display.row();
            var design=ProductionRecipeLayout.of(row);
            var font=Minecraft.getInstance().font;
            var stage=Component.translatable("mainframe.jei.production."+(row.ingredients().isEmpty()?row.stage():"standard"));
            if(!row.yield().isEmpty())stage.append(" ("+row.yield()+"×)");
            graphics.text(font,stage,ProductionRecipeLayout.HEADER_X,ProductionRecipeLayout.HEADER_Y,ProductionRecipeLayout.TITLE,false);
            for(int i=0;i<design.inputs();i++)
                ProductionRecipeLayout.slotFrame(graphics::fill,design.inputX(i),ProductionRecipeLayout.SLOT_Y,design.inputColour(i,row.reagents()>0));
            ProductionRecipeLayout.slotFrame(graphics::fill,ProductionRecipeLayout.OUTPUT_X,ProductionRecipeLayout.SLOT_Y,ProductionRecipeLayout.OUTPUT);
            for(int i=0;i<row.attachments().size();i++)ProductionRecipeLayout.attachmentAccent(graphics::fill,design.attachmentX(i));
            var bar=design.bar();
            bar.draw(graphics::fill);
            var work=Component.translatable("mainframe.jei.production.work",
                    java.text.NumberFormat.getIntegerInstance(java.util.Locale.ROOT).format(row.work()));
            int x=bar.center()-(19+font.width(work))/2;
            cpu.draw(graphics,x,ProductionRecipeLayout.WORK_Y);
            graphics.text(font,work,x+19,ProductionRecipeLayout.WORK_Y+4,0xff333333,false);
            if(row.minMips()>0){
                var minimum=Component.translatable("mainframe.jei.production.min_mips",row.minMips());
                graphics.text(font,minimum,ProductionRecipeLayout.MIN_MIPS_X,
                        ProductionRecipeLayout.MIN_MIPS_Y,0xff333333,false);
            }
        }
        @Override public void getTooltip(mezz.jei.api.gui.builder.ITooltipBuilder tooltip,Display display,IRecipeSlotsView slots,double x,double y){
            if(display.row().stage().equals("mystery")){MaterialRouteText.mystery(display.row().hint()).forEach(tooltip::add);return;}
            var row=display.row();
            var design=ProductionRecipeLayout.of(row);
            if(y>=ProductionRecipeLayout.WORK_Y && y<ProductionRecipeLayout.WORK_Y+16 && x>=design.barStart() && x<design.barEnd()){
                tooltip.add(Component.translatable("mainframe.jei.production.work_hint"));
                tooltip.add(Component.translatable("mainframe.jei.production.work_hint_description"));
                if(row.ingredients().isEmpty())
                    tooltip.add(Component.translatable("mainframe.jei.production.mode_hint"));
                tooltip.add(Component.translatable("mainframe.jei.production.work_hint_compare"));
            }
            if(row.minMips()>0){
                var minimum=Component.translatable("mainframe.jei.production.min_mips",row.minMips());
                int left=ProductionRecipeLayout.MIN_MIPS_X;
                if(x>=left && x<left+Minecraft.getInstance().font.width(minimum) && y>=ProductionRecipeLayout.MIN_MIPS_Y && y<ProductionRecipeLayout.HEIGHT)
                    tooltip.add(Component.translatable("mainframe.jei.production.min_mips_hint",row.minMips()));
            }
        }
    }
}
