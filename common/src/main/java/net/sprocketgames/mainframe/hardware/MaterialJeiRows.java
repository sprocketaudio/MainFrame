package net.sprocketgames.mainframe.hardware;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.advanced.ISimpleRecipeManagerPlugin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteSync;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteText;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue;

final class MaterialJeiRows {
    static List<String> attachments(MaterialRouteView.Route route){
        return net.sprocketgames.mainframe.client.AttachmentIcons.required("material_synthesiser",route.setup().attachments());
    }
    private static MaterialRouteView source;
    private static List<MaterialRouteView.Route> visible=List.of();
    static List<MaterialRouteView.Route> routes(){
        var view=MaterialRouteSync.view();
        if(source!=view){
            var rows=new java.util.ArrayList<MaterialRouteView.Route>();
            for(var row:view.routes())switch(row.preview()){
                case SHOW -> rows.add(row);
                case MYSTERY -> rows.add(row.anonymous(rows.size()));
                case OMIT -> {}
            }
            visible=List.copyOf(rows);
            source=view;
        }
        return visible;
    }

    static MaterialRouteView.Route current(MaterialRouteView.Route row){
        return routes().stream().filter(route->route.id().equals(row.id())).findFirst().orElse(null);
    }

    static boolean uses(MaterialRouteView.Route route,ITypedIngredient<?> ingredient){
        if(route.mystery())return false;
        var signature=ingredient.getIngredient(JeiSignatures.TYPE);
        return signature.isPresent()?route.family().equals(signature.get().family())
                :ingredient.getItemStack().filter(stack->usesItem(route,stack)).isPresent();
    }

    private static boolean usesItem(MaterialRouteView.Route route,ItemStack stack){
        if(attachments(route).stream().anyMatch(id->matches(stack,"mainframe:"+id)))return true;
        var calibration=route.setup().calibration();
        return !calibration.equals("none") && matches(stack,MaterialRouteText.calibrationItem(calibration));
    }

    static boolean matches(ItemStack stack,String id){
        return stack.is(ProductionCatalogue.stack(id,1).getItem());
    }

    record Lookup<T>(Supplier<List<T>> rows,BiPredicate<T,ITypedIngredient<?>> input,
                     BiPredicate<T,ITypedIngredient<?>> output) implements ISimpleRecipeManagerPlugin<T> {
        @Override public List<T> getAllRecipes(){return rows.get();}
        @Override public boolean isHandledInput(ITypedIngredient<?> ingredient){return !getRecipesForInput(ingredient).isEmpty();}
        @Override public boolean isHandledOutput(ITypedIngredient<?> ingredient){return !getRecipesForOutput(ingredient).isEmpty();}
        @Override public List<T> getRecipesForInput(ITypedIngredient<?> ingredient){return find(ingredient,input);}
        @Override public List<T> getRecipesForOutput(ITypedIngredient<?> ingredient){return find(ingredient,output);}

        private List<T> find(ITypedIngredient<?> ingredient,BiPredicate<T,ITypedIngredient<?>> matches){
            return rows.get().stream().filter(row->matches.test(row,ingredient)).toList();
        }
    }

    static Component family(MaterialRouteView.Route route){
        return family(route.family())
                .<Component>map(family->Component.literal(family.name())).orElseGet(()->Component.literal(route.family()));
    }

    static java.util.Optional<MaterialRouteView.Family> family(String id){
        return MaterialRouteSync.view().families().stream().filter(family->family.id().equals(id)).findFirst();
    }
}
