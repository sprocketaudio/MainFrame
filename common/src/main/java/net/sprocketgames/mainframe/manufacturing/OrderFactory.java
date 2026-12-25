package net.sprocketgames.mainframe.manufacturing;

import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.OrderPlan;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.Row;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;

/** Immutable recipe index shared until reload. Machine and permission snapshots never outlive one evaluation. */
final class OrderFactory implements OrderPlan.Factory {
    record Recipe(String key,String nativeId,Row row,UUID signature) {
        String item(){return row.output();}
        Orders.Option option(boolean manualOnly){
            var first=row.ingredients().isEmpty()?null:row.ingredients().getFirst();
            return new Orders.Option(key,row.machine(),first==null?row.input():first.items().getFirst(),
                    first==null?row.inputs():first.count(),row.outputs(),manualOnly);
        }
    }
    private static final class Recipes {
        final List<Row> source;
        final Map<String,Recipe> byKey=new HashMap<>();
        final Map<String,List<Recipe>> products=new HashMap<>();
        final Map<String,ProductFilter> categories=new HashMap<>();
        final List<String> catalogueOrder;
        final Map<String,String> names=new HashMap<>();
        final OrderRoutes rules;
        Recipes(ServerLevel world,List<Row> rows){
            source=rows;
            var eligible=rows.stream().filter(row->MachineKind.isFabrication(row.machine())).toList();
            rules=new OrderRoutes(world,eligible);
            for(var row:eligible){
                if(row.outputs()<1 || row.output().isEmpty())continue;
                String id=row.recipeId();
                if(id.isEmpty())continue;
                String key=row.stage()+"|"+id+"|"+row.input();
                var recipe=new Recipe(key,id,row,UUID.nameUUIDFromBytes(row.toString().getBytes(StandardCharsets.UTF_8)));
                byKey.put(key,recipe);
                products.computeIfAbsent(row.output(),ignored->new ArrayList<>()).add(recipe);
                categories.computeIfAbsent(row.output(),ProductFilter::category);
                names.computeIfAbsent(row.output(),item->NativeMachine.itemStack(item).getHoverName().getString().toLowerCase(Locale.ROOT));
            }
            catalogueOrder=products.keySet().stream()
                    .sorted(net.sprocketgames.mainframe.MainframeItems.catalogueOrder())
                    .toList();
        }
    }

    private static Recipes cached;
    final CpuEntity cpu;
    final AdvancedNetwork network;
    final UUID actor;
    final Map<String,MachineEntity> machines=new LinkedHashMap<>();
    private final Set<String> connectedTypes=new HashSet<>();
    final Map<String,Integer> load=new HashMap<>();
    final Orders.Session session;
    private final Set<Row> visible;
    private final Recipes recipes;

    OrderFactory(AdvancedNetwork network,UUID viewer,Orders.Session session,Collection<UUID> selected){
        this.network=network;
        this.cpu=network.cpu();
        this.actor=viewer==null?cpu.ownerId():viewer;
        this.session=session;
        var world=(ServerLevel)cpu.getLevel();
        var rows=ProductionCatalogue.orderRecipes(world,null);
        if(cached==null || cached.source!=rows)cached=new Recipes(world,rows);
        recipes=cached;
        visible=viewer==null?null:session.visible(ProductionCatalogue.orderRecipes(world,viewer));
        for(var id:selected){
            var machine=network.machine(id,actor);
            if(machine==null || !machine.kind.fabrication())continue;
            String key=id.toString();
            machines.put(key,machine);
            connectedTypes.add(machine.type());
        }
    }
    Recipe lookup(String key){return recipes.byKey.get(key);}
    boolean visible(Recipe recipe){return recipe!=null && (visible==null || visible.contains(recipe.row));}
    List<Recipe> routes(String item){
        return recipes.products.getOrDefault(item,List.of()).stream().filter(this::visible).toList();
    }
    Orders.CpuRequirement requirement(Recipe r){
        return new Orders.CpuRequirement(r.item(),r.row.minMips(),cpu.formation().processing());
    }
    String check(Recipe r,String machine){
        if(!visible(r))return "recipe_changed";
        if(cpu.formation()==null)return "disconnected";
        // Competing work limits scheduling time. Only the recipe's hardware minimum gates admission.
        if(cpu.formation().processing()<r.row.minMips())return "missing_cpu";
        var m=machines.get(machine);
        if(m==null || !m.type().equals(r.row.machine()))return "disconnected";
        if(!m.orders.accepting())return "reserved";
        return "ready";
    }
    boolean manualOnly(Recipe r){return recipes.rules.rank(r.row)==OrderRoutes.Rank.MANUAL_ONLY;}
    boolean needsChoice(Recipe r){
        return manualOnly(r) && !r.key.equals(session.routes.get(r.item()));
    }
    private record Choice(Recipe recipe,String machine,int score){}
    // Prefer routes with fewer unavailable prerequisites before using their nominal efficiency as a tie breaker.
    private int dependencyCost(Recipe r){
        int cost=0;
        for(var input:r.row.ingredients()){
            if(input.items().stream().anyMatch(id->recipes.rules.external(id) || !recipes.products.containsKey(id)))continue;
            boolean canMake=input.items().stream().flatMap(id->routes(id).stream())
                    .anyMatch(child->!manualOnly(child) && machines.keySet().stream().anyMatch(key->check(child,key).equals("ready")));
            cost+=canMake?10:15000;
        }
        return cost;
    }
    private Choice choose(String item,String filter,boolean overrides,boolean product){
        Choice best=null, manualPrompt=null;
        String forced=overrides?session.routes.get(item):null;
        String device=overrides?session.machines.get(item):null;
        String preferred=cpu.orders.preference(item);
        for(var r:routes(item)){
            if(product && !connectedTypes.contains(r.row.machine()))continue;
            if(forced!=null && !forced.equals(r.key) || !filter.isEmpty() && !filter.equals(r.row.machine()))continue;
            if(manualOnly(r) && !r.key.equals(forced)){
                // Keep the product visible without ranking a recycling recipe against manufacturing routes.
                if(manualPrompt==null)manualPrompt=new Choice(r,"",0);
                continue;
            }
            int priority=r.key.equals(preferred)?100000:0;
            if(best==null || priority-200000>best.score)best=new Choice(r,"",priority-200000);
            if(recipes.rules.rank(r.row)==OrderRoutes.Rank.PREFERRED)priority+=10000;
            priority-=dependencyCost(r);
            int inputCount=r.row.inputs()>0?r.row.inputs():r.row.ingredients().stream().mapToInt(FabricationRecipes.Ingredient::count).sum();
            priority+=Math.min(300,r.row.outputs()*30/Math.max(1,inputCount));
            for(var entry:machines.entrySet()){
                var key=entry.getKey();
                var m=entry.getValue();
                if(!m.type().equals(r.row.machine()) || device!=null && !device.equals(key))continue;
                int score=priority+switch(check(r,key)){
                    case "ready" -> 300000;
                    case "missing_cpu" -> 10000;
                    default -> 0;
                };
                if(m.productionPaused())score-=1000;
                score-=Math.min(5000,load.getOrDefault(key,0)*100);
                score+=m.settings.cpuLimited?m.settings.cpuPercent:100;
                if(score>best.score)best=new Choice(r,key,score);
            }
        }
        return best!=null?best:manualPrompt;
    }
    // Walk automatic components with the same cycle and size limits as the order preview.
    // No stock is consumed or required, and the machine filter only applies to the final product.
    private final class Capability implements OrderPlan.Factory {
        private final Map<String,OrderPlan.Route> components=new HashMap<>();
        private OrderPlan.Route root;
        boolean supports(Choice choice){
            var recipe=choice.recipe;
            root=route(choice);
            try{
                for(var step:OrderPlan.plan(recipe.item(),1,this)){
                    if(!check(lookup(step.route.id()),step.route.machine()).equals("ready"))return false;
                }
                return true;
            }catch(ArithmeticException invalid){return false;}
        }
        @Override public OrderPlan.Route select(String item){
            if(item.equals(lookup(root.id()).item()))return root;
            if(recipes.rules.external(item))return null;
            return components.computeIfAbsent(item,id->{
                var choice=choose(id,"",false,false);
                return choice==null || manualOnly(choice.recipe)?null:route(choice);
            });
        }
    }
    int categories(String filter){
        int mask=ProductFilter.ALL.bit()|ProductFilter.CRAFTABLE.bit();
        for(var recipe:recipes.byKey.values()){
            String machine=recipe.row.machine();
            if(connectedTypes.contains(machine) && (filter.isEmpty() || machine.equals(filter)) && visible(recipe))
                mask|=recipes.categories.get(recipe.item()).bit();
        }
        return mask;
    }
    List<Orders.Entry> catalogue(String query,String filter){
        var capability=session.products==ProductFilter.CRAFTABLE?new Capability():null;
        String search=query.strip().toLowerCase(Locale.ROOT);
        List<Orders.Entry> result=new ArrayList<>();
        for(String item:recipes.catalogueOrder){
            if(capability==null && session.products!=ProductFilter.ALL && recipes.categories.get(item)!=session.products)continue;
            if(!item.contains(search) && !recipes.names.get(item).contains(search))continue;
            var choice=choose(item,filter,false,true);
            if(choice==null)continue;
            String status=manualOnly(choice.recipe)?"select_route":check(choice.recipe,choice.machine);
            if(capability!=null && (!status.equals("ready") || !capability.supports(choice)))continue;
            result.add(new Orders.Entry(item,item,choice.recipe.row.machine(),1,0,status,
                    status.equals("missing_cpu")?requirement(choice.recipe):null));
        }
        return result;
    }
    @Override public OrderPlan.Route select(String item){
        boolean root=item.equals(session.id);
        if(!root && recipes.rules.external(item))return null;
        var choice=choose(item,root?session.filter:"",true,root);
        if(choice==null)return null;
        if(needsChoice(choice.recipe)){
            if(!root)return null;
            return new OrderPlan.Route(choice.recipe.key,"",1,List.of());
        }
        load.merge(choice.machine,1,Integer::sum);
        return route(choice);
    }
    private OrderPlan.Route route(Choice choice){
        var machine=choice.machine;
        var row=choice.recipe.row;
        var inputs=new ArrayList<OrderPlan.Input>();
        for(var input:row.ingredients()){
            String preferred=input.items().stream().filter(id->!recipes.rules.external(id) && !routes(id).isEmpty())
                    .findFirst().orElse(input.items().getFirst());
            inputs.add(new OrderPlan.Input(preferred,input.count(),input.items(),false));
        }
        return new OrderPlan.Route(choice.recipe.key,machine,row.outputs(),inputs);
    }
}
