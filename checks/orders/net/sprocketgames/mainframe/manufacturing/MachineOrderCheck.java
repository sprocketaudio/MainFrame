package net.sprocketgames.mainframe.manufacturing;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.manufacturing.MachineOrders.Request;
import net.sprocketgames.mainframe.manufacturing.MachineOrders.Need;

/** Dedicated server fixture. Call after placing a clean owned Industrial Press, before its first service tick. */
public final class MachineOrderCheck {
    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
    private static Request request(FabricationRecipes.Recipe recipe,UUID order,boolean ready){
        var needs=recipe.ingredients().stream()
                .map(i->new Need(i.items().getFirst(),i.count())).toList();
        return new Request(UUID.randomUUID(),order,recipe.id(),recipe.output(),recipe.count(),
                recipe.count(),ready,ready?"ready":"awaiting_materials",needs,recipe.output());
    }

    public static void run(MachineEntity machine,CpuEntity cpu){
        run(machine,cpu,false);
    }
    public static void run(MachineEntity machine,CpuEntity cpu,boolean fullOutput){
        var level=(ServerLevel)machine.getLevel();
        var orders=machine.orders;
        var host=cpu.computerId();
        var order=UUID.randomUUID();
        check(machine.kind==MachineKind.PRESS && machine.size()==0 && machine.supply.stream().allMatch(ItemStack::isEmpty)
                && machine.allowed(machine.ownerId()) && orders.accepting() && !orders.bound(),"Required a clean, owned Industrial Press");
        var saved=machine.snapshot();
        try{
            var paper=request(FabricationRecipes.get(level,machine.type(),"mainframe:press/paper"),order,true);
            var six=new ArrayList<Request>();
            six.add(paper);
            FabricationRecipes.all(level).values().stream().filter(r->r.machine().equals(machine.type()) && !r.id().equals(paper.recipe()))
                    .limit(5).forEach(r->six.add(request(r,order,true)));
            check(six.size()==6,"Press recipe fixture is missing");
            orders.sync(host,six);
            check(machine.size()==16 && orders.running(paper.job()) && !orders.running(six.getLast().job()),"Queue exceeded four lines");
            var future=NativeMachine.itemStack(six.getLast().needs().getFirst().item());
            check(machine.intakeItems(future,1)==1,"Queued recipe rejected a supported ingredient");
            orders.sync(host,six.subList(2,6));
            check(orders.running(six.getLast().job()),"Next job was not assigned");
            orders.sync(host,List.of());
            check(machine.supply.stream().mapToInt(ItemStack::getCount).sum()==1 && !orders.bound(),"Cancellation changed stock");
            machine.restore(saved);

            var locked=new MachineEntity.Job(paper.recipe());
            machine.settings.jobs.add(locked);
            orders.sync(host,List.of(paper));
            check(!orders.running(paper.job()) && machine.settings.jobs.getFirst()==locked && !locked.automaticRecipe,
                    "Overwrote locked line");
            machine.restore(saved);
            var waiting=six.subList(1,6).stream().map(r->request(FabricationRecipes.get(level,machine.type(),r.recipe()),order,false)).toList();
            orders.sync(host,waiting);
            var queue=new ArrayList<>(waiting);
            queue.add(paper);
            orders.sync(host,queue);
            check(orders.running(paper.job()),"Waiting jobs blocked the only runnable prerequisite");
            machine.settings.rejectOrders=true;
            check(!orders.permits(orders.lane(paper.job()),cpu),"Disabled machine still runnable");
            machine.restore(saved);

            orders.sync(host,List.of(paper));
            check(machine.intakeItems(new ItemStack(Items.SUGAR_CANE,8),8)==8,"Supply rejected sugar cane");
            orders.sync(host,List.of(paper));
            machine.routeStock(level,cpu.formation().processing());
            var line=orders.lane(paper.job());
            // A machine accepts only one service visit per tick. Use a second press for a blocked job.
            if(fullOutput){
                line.output=new ItemStack(Items.PAPER,64);
                check(machine.visit(cpu,"Order test",value->value,400,400,()->true)==0 && orders.produced(paper.job())==0
                        && line.output.getCount()==64 && machine.supply.getFirst().getCount()==8,"Full output consumed ingredients or issued a receipt");
                return;
            }
            check(machine.visit(cpu,"Order test",value->value,400,400,()->true)==200,"Expected one paid press operation");
            check(line.output.is(Items.PAPER) && line.output.getCount()==2 && machine.supply.getFirst().getCount()==7,"Incorrect press result");
            line.output=ItemStack.EMPTY;
            check(!orders.permits(line,cpu) && orders.produced(paper.job())==2,"Extraction or surplus changed completion");
            machine.restore(machine.snapshot());
            check(!orders.permits(orders.lane(paper.job()),cpu),"A stale grant survived a reload");
            orders.sync(host,List.of(paper));
            machine.routeStock(level,cpu.formation().processing());
            check(orders.produced(paper.job())==2,"Lost the completion receipt on reload");
            check(!orders.running(paper.job()),"Replayed a completed operation");
            check(orders.held(),"Completed batch became continuous on reload");
            check(machine.settings.jobs.stream().allMatch(java.util.Objects::isNull),"Finished recipe started again");
            orders.resume();
            machine.routeStock(level,cpu.formation().processing());
            check(machine.settings.jobs.stream().anyMatch(j->j!=null && j.id.equals(paper.recipe())),"Automatic recipes did not resume");
        }finally{
            machine.restore(saved);
            machine.setChanged();
        }
    }
}
