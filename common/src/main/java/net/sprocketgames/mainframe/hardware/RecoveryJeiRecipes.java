package net.sprocketgames.mainframe.hardware;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Supplier;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.inputs.IJeiGuiEventListener;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.Row;

/** Builds recovery cards from the synced recipes without changing their machine inputs. */
final class RecoveryJeiRecipes {
    static final int LINK_SIZE = 18;

    record Display(Row row,List<String> inputs,String canonicalInput) {
        List<String> attachments(){
            return net.sprocketgames.mainframe.client.AttachmentIcons.required(row.machine(),
                    row.attachments().stream().map(id->id.substring(id.indexOf(':')+1)).toList());
        }
    }

    private RecoveryJeiRecipes(){}

    static List<Display> group(List<Row> rows){
        var groups=new LinkedHashMap<Row,List<Row>>();
        for(var row:rows)groups.computeIfAbsent(groupKey(row),key->new ArrayList<>()).add(row);
        var displays=new ArrayList<Display>(groups.size());
        groups.forEach((key,variants)->{
            // Prefer normal ore first when both variants are present.
            var inputs=variants.stream().map(Row::input).distinct()
                    .sorted(java.util.Comparator.comparing(id->!id.equals(key.input()))).toList();
            displays.add(new Display(variants.getFirst(),inputs,key.input()));
        });
        displays.sort(java.util.Comparator
                .comparing((Display display)->display.row().machine())
                .thenComparing(display->display.row().output())
                .thenComparing(Display::canonicalInput)
                .thenComparingInt(display->stageOrder(display.row().stage())));
        return List.copyOf(displays);
    }

    private static int stageOrder(String stage){
        return switch(stage){
            case "standard" -> 0;
            case "precision" -> 1;
            case "assisted" -> 2;
            default -> 3;
        };
    }

    private static Row groupKey(Row row){
        if((!row.machine().equals("induction_furnace") && !row.machine().equals("mineral_extractor"))
                || !row.ingredients().isEmpty() || !row.input().endsWith("_ore"))return row;
        String input=row.input();
        int name=Math.max(input.indexOf(':'),input.lastIndexOf('/'))+1;
        if(input.startsWith("deepslate_",name))input=input.substring(0,name)+input.substring(name+"deepslate_".length());
        return new Row(row.machine(),row.stage(),input,row.inputs(),row.output(),row.outputs(),
                row.reagents()==0?"":row.reagent(),row.reagents(),row.work(),"",row.ingredients(),
                row.attachments(),row.yield(),row.minMips());
    }

    static MaterialRouteView.Route synthesisFor(Display display,List<MaterialRouteView.Route> routes){
        if(!display.row().ingredients().isEmpty() || !display.canonicalInput().endsWith("_ore"))return null;
        MaterialRouteView.Route compatible=null;
        for(var route:routes){
            if(!display.inputs().contains(route.output()))continue;
            if(route.output().equals(display.canonicalInput()))return route;
            if(compatible==null)compatible=route;
        }
        return compatible;
    }

    record SynthesisLink(Supplier<IJeiRuntime> runtime,IRecipeCategory<MaterialRouteView.Route> synthesis,IDrawable buttonIcon) {
        void add(IRecipeExtrasBuilder extras,Display display){
            if(synthesisFor(display,MaterialJeiRows.routes())==null)return;
            var layout=ProductionRecipeLayout.of(display.row());
            int x=layout.inputX(0)+(16-LINK_SIZE)/2;
            int y=ProductionRecipeLayout.SLOT_Y+19;
            var area=new ScreenRectangle(x,y,LINK_SIZE,LINK_SIZE);
            extras.addDrawableWidget(buttonIcon).setPosition(x,y)
                    .setTooltip(Component.translatable("mainframe.jei.production.view_synthesis"));
            extras.addGuiEventListener(new IJeiGuiEventListener(){
                @Override public ScreenRectangle getArea(){return area;}
                @Override public boolean mouseClicked(double x,double y,int button){return button==0;}
                @Override public boolean mouseReleased(double x,double y,int button){
                    if(button!=0)return false;
                    var jei=runtime.get();
                    if(jei==null)return false;
                    var recipe=synthesisFor(display,MaterialJeiRows.routes());
                    if(recipe==null)return false;
                    jei.getRecipesGui().showRecipes(synthesis,List.of(recipe),List.of());
                    return true;
                }
            });
        }
    }
}
