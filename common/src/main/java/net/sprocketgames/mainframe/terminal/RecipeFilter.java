package net.sprocketgames.mainframe.terminal;

import java.util.Locale;
import java.util.function.Function;
import net.sprocketgames.mainframe.hardware.MaterialRouteView;
import net.sprocketgames.mainframe.hardware.RouteRequirements;

/** Text search over the production rows supplied by the machine. */
final class RecipeFilter {
    private final Function<String,String> name;
    private String query="", term="";

    RecipeFilter(Function<String,String> name){this.name=name;}
    String query(){return query;}
    void search(String value){
        query=value;
        term=value.strip().toLowerCase(Locale.ROOT);
    }
    boolean active(){return !term.isEmpty();}
    private boolean text(String value){return value.toLowerCase(Locale.ROOT).contains(term);}
    private boolean item(String id){return !id.isEmpty() && (text(id) || text(name.apply(id)));}

    boolean matches(ProductionView.Job job){
        return term.isEmpty() || item(job.item()) || item(job.input()) || item(job.reagent())
                || job.ingredients().stream().anyMatch(i->item(i.item()));
    }
    boolean matches(String output,MaterialRouteView.Route route,Function<String,String> family){
        if(term.isEmpty() || item(output))return true;
        return route!=null && (text(family.apply(route.family())) ||
                RouteRequirements.items(route.setup()).stream().anyMatch(i->item(i.id())));
    }
}
