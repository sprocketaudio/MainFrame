package net.sprocketgames.mainframe.manufacturing;

import java.util.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.sprocketgames.mainframe.manufacturing.FabricationRecipes.Ingredient;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.Row;

/** A dry run owns all its stacks. Commit only after a fresh server-side plan succeeds. */
public final class SupplyTransfer {
    public record Request(String machine,String stage,String output,String recipe,List<String> inputs,boolean maximum) {}
    public record Result(String error,List<Integer> missing,List<ItemStack> supply,ItemStack reagent,List<ItemStack> inventory,int batches) {
        public boolean ok(){return error.isEmpty();}
    }
    private static Result fail(String error,List<Integer> missing){
        return new Result(error,missing,List.of(),ItemStack.EMPTY,List.of(),0);
    }
    static List<String> precisionOnly(Collection<Row> catalogue,List<String> variants){
        return variants.stream().filter(input->catalogue.stream().noneMatch(r->r.machine().equals("mineral_extractor")
                && r.stage().equals("assisted") && r.input().equals(input))).toList();
    }
    public static Result plan(Collection<Row> catalogue,Row row,List<String> variants,String mode,List<ItemStack> supply,ItemStack reagent,
                              Player player,boolean maximum){
        if(supply.size()!=MachineEntity.SUPPLY_SLOTS)return fail("unavailable",List.of());
        // Ordinary smelting recipes have no recovery stages and work with either attachment.
        boolean ordinary = row.machine().equals("induction_furnace") && row.stage().equals("standard")
                && row.yield().isEmpty() && (mode.equals("precision") || mode.equals("assisted"));
        if(row.ingredients().isEmpty() && !ordinary && !row.stage().equals(mode)){
            if(!row.machine().equals("mineral_extractor") || !mode.equals("assisted") || !row.stage().equals("precision"))
                return fail("mode",List.of());
            variants=precisionOnly(catalogue,variants);
            if(variants.isEmpty())return fail("mode",List.of());
        }
        var needs=row.ingredients().isEmpty()?List.of(new Ingredient(variants,row.inputs())):row.ingredients();
        if(row.reagents()>0 && reagent==null)return fail("mode",List.of());
        var bag=new ArrayList<ItemStack>();
        for(int i=0;i<36;i++)bag.add(player.getInventory().getItem(i).copy());
        var bins=new ArrayList<ItemStack>();
        supply.forEach(stack->bins.add(stack.copy()));
        if(row.reagents()>0){
            needs=new ArrayList<>(needs);
            needs.add(new Ingredient(List.of(row.reagent()),row.reagents()));
            bins.add(reagent.copy());
        }
        var groups=new ArrayList<Group>();
        for(int i=0;i<bins.size();i++)group(groups,bins.get(i),i,false);
        for(int i=0;i<bag.size();i++)group(groups,bag.get(i),i,true);
        var choices=new ArrayList<List<Group>>();
        var missing=new ArrayList<Integer>();
        for(int i=0;i<needs.size();i++){
            var need=needs.get(i);
            boolean injector=i==needs.size()-1 && row.reagents()>0;
            var options=groups.stream().filter(g->need.accepts(g.stack) && g.stack.getMaxStackSize()>=need.count())
                    .filter(g->g.available(injector)>=need.count()).toList();
            if(options.isEmpty())missing.add(i);
            choices.add(options);
        }
        if(!missing.isEmpty())return fail("missing",missing);
        // Constrain exact inputs first, then resolve overlapping tags within each batch.
        var order=new ArrayList<Integer>();
        for(int i=0;i<needs.size();i++)order.add(i);
        order.sort(Comparator.comparingInt(i->choices.get(i).size()));
        var planner=new SupplyTransfer(needs,choices,order,bins,bag);
        int batches=0;
        do{
            if(!planner.take(0)){
                if(batches==0)return planner.full?fail("space",List.of()):fail("missing",order);
                break;
            }
            batches++;
        }while(maximum);
        return new Result("",List.of(),bins.subList(0,MachineEntity.SUPPLY_SLOTS),
                row.reagents()>0?bins.getLast():ItemStack.EMPTY,bag,batches);
    }

    private static final class Group {
        final ItemStack stack;
        final List<Integer> sources=new ArrayList<>();
        int stocked,secondary,carried;
        Group(ItemStack stack){this.stack=stack.copyWithCount(1);}
        int available(boolean injector){return carried+(injector?secondary:stocked);}
    }
    private static void group(List<Group> groups,ItemStack stack,int index,boolean bag){
        if(stack.isEmpty())return;
        var g=groups.stream().filter(x->ItemStack.isSameItemSameComponents(x.stack,stack)).findFirst().orElse(null);
        if(g==null){g=new Group(stack);groups.add(g);}
        if(bag){g.sources.add(index);g.carried+=stack.getCount();}
        else if(index==MachineEntity.SUPPLY_SLOTS)g.secondary+=stack.getCount();
        else g.stocked+=stack.getCount();
    }
    private final List<Ingredient> needs;
    private final List<List<Group>> choices;
    private final List<Integer> order;
    private final List<ItemStack> bins,bag;
    private boolean full;
    private SupplyTransfer(List<Ingredient> needs,List<List<Group>> choices,List<Integer> order,List<ItemStack> bins,List<ItemStack> bag){
        this.needs=needs;this.choices=choices;this.order=order;this.bins=bins;this.bag=bag;
    }
    private boolean take(int depth){
        if(depth==order.size())return true;
        int index=order.get(depth),count=needs.get(index).count();
        boolean injector=bins.size()>MachineEntity.SUPPLY_SLOTS && index==needs.size()-1;
        for(var group:choices.get(index)){
            if(group.available(injector)<count)continue;
            int used=Math.min(count,injector?group.secondary:group.stocked);
            int moved=count-used;
            int start=injector?MachineEntity.SUPPLY_SLOTS:0,end=injector?bins.size():MachineEntity.SUPPLY_SLOTS;
            int left=moved;
            var edits=new HashMap<Integer,ItemStack>();
            for(int pass=0;pass<2 && left>0;pass++)for(int i=start;i<end && left>0;i++){
                var slot=bins.get(i);
                if(pass==0?!ItemStack.isSameItemSameComponents(slot,group.stack):!slot.isEmpty())continue;
                int n=Math.min(left,Math.min(64,group.stack.getMaxStackSize())-slot.getCount());
                if(n<=0)continue;
                edits.put(i,slot);
                bins.set(i,group.stack.copyWithCount(slot.getCount()+n));
                left-=n;
            }
            if(left>0){full=true;edits.forEach(bins::set);continue;}
            if(injector)group.secondary-=used;else group.stocked-=used;
            group.carried-=moved;
            if(take(depth+1)){
                for(int slot:group.sources){
                    int n=Math.min(bag.get(slot).getCount(),moved);
                    bag.get(slot).shrink(n);moved-=n;
                    if(moved==0)break;
                }
                return true;
            }
            if(injector)group.secondary+=used;else group.stocked+=used;
            group.carried+=moved;
            edits.forEach(bins::set);
        }
        return false;
    }
}
