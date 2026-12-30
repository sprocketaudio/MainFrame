package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue;
import net.sprocketgames.mainframe.manufacturing.SupplyTransfer;
import net.minecraft.network.chat.Component;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGlobalGuiHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.gui.handlers.IScreenHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IClickableIngredient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/** Only loaded through the optional JEI plugin. */
public final class MachineJei implements IScreenHandler<StationScreen>, IGhostIngredientHandler<StationScreen> {
    private java.lang.ref.WeakReference<StationScreen> dragging=new java.lang.ref.WeakReference<>(null);
    private record Area(Class<? extends Screen> screenClass,int guiLeft,int guiTop,int guiXSize,int guiYSize,
                        int screenWidth,int screenHeight) implements IGuiProperties {}
    public static mezz.jei.api.recipe.transfer.IRecipeTransferError transfer(
            mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper helper,PhysicalMenu menu,
            net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.Row row,List<String> inputs,
            mezz.jei.api.gui.ingredient.IRecipeSlotsView slots,net.minecraft.world.entity.player.Player player,
            boolean maximum,boolean execute){
        var station=menu.station;
        var detail=station.physicalDetail();
        if(detail==null || !row.machine().equals(detail.machine().type()) || row.output().isEmpty())return helper.createInternalError();
        var id=detail.machine().id();
        if(detail.collectionPending() || !station.canStock(id))return helper.createUserErrorWithTooltip(
                Component.translatable("mainframe.jei.stock.unavailable"));
        var result=SupplyTransfer.plan(ProductionCatalogue.visibleRows(),row,inputs,detail.process(),station.transferStock(),station.transferReagent(),player,maximum);
        if(!result.ok()){
            var message=Component.translatable("mainframe.jei.stock."+result.error());
            var views=slots.getSlotViews(mezz.jei.api.recipe.RecipeIngredientRole.INPUT);
            var missing=result.missing().stream().filter(i->i<views.size()).map(views::get).toList();
            return missing.isEmpty()?helper.createUserErrorWithTooltip(message):helper.createUserErrorForMissingSlots(message,missing);
        }
        if(execute)PhysicalScreen.stock(new StationPacket.StockRecipe(station.session(),id,
                new SupplyTransfer.Request(row.machine(),row.stage(),row.output(),row.recipeId(),inputs,maximum)));
        return null;
    }

    public static void register(IGuiHandlerRegistration registration){
        if(!StationClient.viewerInstalled){
            StationClient.viewerInstalled=true;
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ScreenEvent.Opening event)->{
                if(net.minecraft.client.Minecraft.getInstance().screen instanceof PhysicalScreen physical
                        && event.getNewScreen() instanceof mezz.jei.api.runtime.IRecipesGui)StationClient.child(physical.station);
            });
        }
        registration.addGuiContainerHandler(PhysicalScreen.class,new mezz.jei.api.gui.handlers.IGuiContainerHandler<PhysicalScreen>(){
            @Override public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
                    IClickableIngredientFactory factory,PhysicalScreen screen,double x,double y){
                return clickable(factory,screen.station.machineItem(x,y));
            }
        });
        var handler=new MachineJei();
        registration.addGuiScreenHandler(StationScreen.class,handler);
        registration.addGuiScreenHandler(PhysicalScreen.class,screen->properties(screen,screen.station));
        registration.addGhostIngredientHandler(StationScreen.class,handler);
        registration.addGhostIngredientHandler(PhysicalScreen.class,new IGhostIngredientHandler<PhysicalScreen>(){
            @Override public <I> List<Target<I>> getTargetsTyped(PhysicalScreen screen,ITypedIngredient<I> ingredient,boolean start){
                return handler.getTargetsTyped(screen.station,ingredient,start);
            }
            @Override public boolean shouldHighlightTargets(){return handler.shouldHighlightTargets();}
            @Override public void onComplete(){handler.onComplete();}
        });
        registration.addGlobalGuiHandler(new IGlobalGuiHandler(){
            @Override public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
                    IClickableIngredientFactory factory,double x,double y){
                var screen=net.minecraft.client.Minecraft.getInstance().screen;
                if(screen instanceof StationScreen)return Optional.empty();
                return clickable(factory,ItemHover.get(screen,x,y));
            }
        });
    }
    @Override public IGuiProperties apply(StationScreen screen){
        return properties(screen,screen);
    }
    private static IGuiProperties properties(Screen screen,StationScreen station){
        if(screen.width<2 || screen.height<2)return null;
        var b=station.jeiArea();
        return b==null?null:new Area(screen.getClass(),b.x(),b.y(),b.w(),b.h(),screen.width,screen.height);
    }
    @Override public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
            IClickableIngredientFactory factory,StationScreen screen,double x,double y){
        return clickable(factory,screen.machineItem(x,y));
    }
    private static Optional<? extends IClickableIngredient<?>> clickable(
            IClickableIngredientFactory factory,StationScreenBase.HoverItem hover){
        if(hover==null || hover.stack().isEmpty())return Optional.empty();
        var b=hover.area();
        return factory.createBuilder(hover.stack()).buildWithArea(b.x(),b.y(),b.w(),b.h());
    }
    @Override public <I> List<Target<I>> getTargetsTyped(StationScreen screen,ITypedIngredient<I> ingredient,boolean start){
        var targets=new ArrayList<Target<I>>();
        for(var drop:screen.machineDrops(ingredient.getItemStack().orElse(ItemStack.EMPTY))){
            targets.add(new Target<I>(){
                @Override public Rect2i getArea(){
                    var b=drop.area();
                    return new Rect2i(b.x(),b.y(),b.w(),b.h());
                }
                @Override public void accept(I ignored){drop.accept().run();}
            });
        }
        if(start){
            onComplete();
            screen.machineDropHighlight=!targets.isEmpty();
            dragging=new java.lang.ref.WeakReference<>(screen);
        }
        return targets;
    }
    @Override public boolean shouldHighlightTargets(){return false;}
    @Override public void onComplete(){
        var screen=dragging.get();
        if(screen!=null)screen.machineDropHighlight=false;
        dragging.clear();
    }
}
