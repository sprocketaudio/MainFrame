package net.sprocketgames.mainframe.manufacturing;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;

/** Run on an isolated, powered test installation with two presses, laser, furnace and extractor. */
public final class FactoryOrderCheck {
    static final Orders.Session session=new Orders.Session();
    static final String PAPER="minecraft:paper", GPU="mainframe:graphics_processor";
    static int taken;
    static String order;
    static String transfer;
    static boolean moved;
    static final String TRACE="mainframe:circuit_trace";
    static final String COPPER="minecraft:copper_ingot";
    static void check(boolean value,String message){
        if(!value)throw new AssertionError(message);
    }
    static Orders.Detail op(CpuEntity host,ServerPlayer player,String action,String id,String value,int quantity){
        String result=Orders.edit(host,player,session,new Orders.Command(action,id,value,quantity));
        check(result.isEmpty(),action+" "+id+" "+result);
        return Orders.view(host,player,session).detail();
    }
    static void checkOrderedPriority(CpuEntity host,ServerPlayer player,MachineEntity station,MachineEntity.Job lane){
        var id=station.deviceId();
        String key=lane.selection();
        int original=lane.priority;
        for(int priority:new int[]{2,0,original}){
            check(ManufacturingService.edit(host,player,id,null,key,"priority",Integer.toString(priority))
                    && lane.priority==priority,"ordered priority "+priority);
        }
        check(!ManufacturingService.edit(host,player,id,null,key,"priority","3") && lane.priority==original,"invalid priority");
        check(!ManufacturingService.edit(host,player,id,null,key,"start_batch","5"),"changed ordered target");
    }

    private static void checkProcessingSave(MachineEntity machine,CpuEntity cpu){
        var saved=machine.snapshot();
        try{
            var id=UUID.randomUUID();
            var line=new MachineEntity.Job(machine.kind==MachineKind.FURNACE?"minecraft:glass":"minecraft:diamond");
            line.automaticRecipe=true;
            line.smeltingOutput=line.id;
            line.orderJob=id;
            line.input=new ItemStack(machine.kind==MachineKind.FURNACE?Items.SAND:Items.DIAMOND_ORE,7);
            line.output=NativeMachine.itemStack(line.id).copyWithCount(3);
            line.progress=17;
            line.reuse=true;
            machine.settings.jobs.add(line);
            var previous=new MachineEntity.Job("minecraft:gold_ingot");
            previous.orderBuffer=true;
            previous.output=new ItemStack(Items.GOLD_INGOT,4);
            machine.settings.jobs.add(previous);
            machine.supply.set(0,line.input.copyWithCount(13));
            machine.settings.ordersPending=true;
            machine.settings.rejectOrders=true;
            machine.settings.finishedRecipes.add(line.id);
            machine.settings.receipts.put(id,3L);
            var original=machine.snapshot();
            for(int pass=0;pass<2;pass++){
                machine.decode(machine.encode(machine.getLevel().registryAccess()),machine.getLevel().registryAccess());
                check(machine.readable() && !machine.orders.bound() && !machine.orders.held() && !machine.settings.rejectOrders
                        && machine.settings.jobs.stream().allMatch(j->j.orderJob==null && !j.orderBuffer),"legacy processing flags");
                check(machine.settings.jobs.getFirst().progress==17 && machine.settings.jobs.getFirst().reuse,"lost progress or reuse");
                machine.orders.sync(cpu.computerId(),List.of(new MachineOrders.Request(id,UUID.randomUUID(),"legacy",line.id,1,8,true,"ready",List.of(),line.id)));
                check(!machine.orders.bound() && !machine.orders.running(id) && machine.orders.view(cpu,machine.ownerId(),0)==null,"legacy grant");
                var now=machine.snapshot();
                check(ItemStack.listMatches(original.stacks(),now.stacks()) && ItemStack.listMatches(original.supply(),now.supply()),"changed processing stacks");
            }
        }finally{machine.restore(saved);}
    }
    public static String run(CpuEntity host,ServerPlayer player,List<MachineEntity> devices,int elapsed){
        var press=devices.getFirst();
        if(elapsed==0){
            var network=AdvancedNetwork.forViewer(host,player.getUUID());
            check(network!=null && network.machineIds().size()==5,"discovery "+(network==null?null:network.machineIds()));
            var catalogue=new OrderFactory(network,player.getUUID(),new Orders.Session(),network.machineIds());
            var all=catalogue.catalogue("","");
            check(catalogue.machines.size()==3 && catalogue.machines.values().stream().allMatch(m->m.kind.fabrication()),"processing machine assignment");
            check(all.stream().allMatch(e->MachineKind.isFabrication(e.machine()) &&
                    catalogue.routes(e.item()).stream().allMatch(r->MachineKind.isFabrication(r.row().machine()))),"processing recipe in browser");
            for(var item:List.of(COPPER,"minecraft:glass","mainframe:silverspar","minecraft:gold_nugget")){
                check(catalogue.routes(item).isEmpty() && all.stream().noneMatch(e->e.item().equals(item)),"processing product "+item);
                op(host,player,"new",item,item,0);
                check(!Orders.edit(host,player,session,new Orders.Command("create",item,"",0)).isEmpty(),"created "+item);
            }
            var ram=op(host,player,"new","mainframe:ram","",0);
            ram=op(host,player,"quantity","","",5);
            check(ram.jobs().stream().noneMatch(j->j.item().equals("minecraft:glass")) && ram.jobs().stream()
                    .flatMap(j->j.needs().stream()).anyMatch(n->n.item().equals("minecraft:glass") && n.required()==4 && n.source().isEmpty()),
                    "Glass must be an external input for two RAM batches");
            for(var machine:devices){
                var id=machine.deviceId();
                var details=ManufacturingService.view(host,player,id);
                check(details!=null && (details.queue()!=null)==machine.kind.fabrication(),"remote Manufacturing "+machine.type());
                if(!machine.kind.recovery())continue;
                check(!machine.orders.accepting() && !machine.orders.bound() && catalogue.catalogue("",machine.type()).isEmpty(),"orders on "+machine.type());
                check(!ManufacturingService.edit(host,player,id,null,"","accept_orders","false"),"accepted order setting");
                check(!Orders.edit(host,player,session,new Orders.Command("machine","mainframe:ram",id.toString(),0)).isEmpty(),"invalid assignment");
                check(ManufacturingService.edit(host,player,id,null,"","export","true") && machine.settings.export &&
                        ManufacturingService.edit(host,player,id,null,"","export","false"),"remote export setting");
                checkProcessingSave(machine,host);
            }
            System.out.println("PASS Press and Fabricator only, glass supplied, remote Manufacturing, processing save migration");
            boolean otherProducts=false;
            String previous=null;
            var catalogueOrder=net.sprocketgames.mainframe.MainframeItems.catalogueOrder();
            for(var entry:all){
                boolean local=entry.item().startsWith("mainframe:");
                check(!local || !otherProducts,"MainFrame product after external product "+entry.item());
                if(!local)otherProducts=true;
                check(previous==null || catalogueOrder.compare(previous,entry.item())<=0,
                        "Product sort "+previous+" / "+entry.item());
                previous=entry.item();
            }
            check(otherProducts && all.getFirst().item().startsWith("mainframe:"),"Expected both product groups");
            check(catalogue.catalogue("","industrial_press").equals(all.stream()
                    .filter(e->e.machine().equals("industrial_press")).toList()),"Press filter changed product order");
            System.out.println("PASS Creative-tab order and press filter across "+all.size()+" products");
            String advanced="mainframe:advanced_integrated_circuit";
            var filtered=op(host,player,"filter","","",1);
            check(filtered!=null && session.products==ProductFilter.CRAFTABLE,"Craftable filter");
            catalogue.session.products=ProductFilter.CRAFTABLE;
            var craftable=catalogue.catalogue("","");
            check(craftable.stream().noneMatch(e->e.item().equals(advanced)) && craftable.size()<all.size(),
                    "Craftable included unsupported CPU");
            check(craftable.stream().anyMatch(e->e.item().equals(GPU)),"Craftable required ingredients in stock");
            var pressOnly=op(host,player,"filter","industrial_press","circuit trace",1);
            check(pressOnly!=null && pressOnly.item().equals(TRACE) && Orders.view(host,player,session).total()==1,
                    "Craftable, machine and search filters");
            op(host,player,"filter","","",0);
            check(Orders.view(host,player,session).total()==all.size(),"All did not restore the catalogue");
            var blocked=op(host,player,"new",advanced,"",0);
            var limit=new Orders.CpuRequirement(advanced,40,16);
            check(blocked.status().equals("missing_cpu") && limit.equals(blocked.cpu()),"incorrect hardware limit "+blocked.cpu());
            check(all.stream().anyMatch(e->e.item().equals(advanced) && limit.equals(e.cpu())),"missing product CPU tooltip");
            check(Orders.edit(host,player,session,new Orders.Command("create",advanced,"",0)).equals("unavailable"),
                    "unsupported CPU accepted order");
            System.out.println("PASS recipe requires 40 MIPS on a 16 MIPS CPU, preview and product agree");
            player.getInventory().setItem(19,new ItemStack(Items.SUGAR_CANE,64));
            var preview=op(host,player,"new",PAPER,"paper",0);
            check(preview!=null && preview.status().equals("ready"),"paper recipe "+preview);
            op(host,player,"machine",PAPER,press.deviceId().toString(),0);
            preview=op(host,player,"quantity","","",5);
            var line=preview.jobs().getFirst();
            check(line.produced()==6 && line.needs().getFirst().required()==3,"rounded paper "+line);
            var active=op(host,player,"create",PAPER,"",0);
            order=active.id();
            op(host,player,"pause",order,"",0);
            check(press.intakeItems(new ItemStack(Items.SUGAR_CANE,9),9)==9,"supply");
            var saved=host.orders.save();
            var legacy=com.google.gson.JsonParser.parseString(new String(saved,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var pending=legacy.getAsJsonArray("pending");
            for(int i=3;i<=4;i++){
                var old=pending.get(0).deepCopy().getAsJsonObject();
                var oldId=UUID.randomUUID().toString();
                old.addProperty("id",oldId);
                var oldPart=old.getAsJsonArray("parts").get(0).getAsJsonObject();
                oldPart.addProperty("job",UUID.randomUUID().toString());
                oldPart.addProperty("machine",devices.get(i).deviceId().toString());
                oldPart.addProperty("key",i==3?"standard|minecraft:glass|minecraft:sand":"assisted|test:diamond|minecraft:diamond_ore");
                pending.add(old);
            }
            host.orders.load(legacy.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            check(com.google.gson.JsonParser.parseString(new String(host.orders.save(),java.nio.charset.StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("pending").size()==1,"processing tickets retained");
            check(Orders.active(host,player,order).paused(),"paused reload");
            op(host,player,"new",PAPER,"paper",0);
            op(host,player,"machine",PAPER,press.deviceId().toString(),0);
            var competing=op(host,player,"quantity","","",16);
            check(competing.jobs().getFirst().needs().getFirst().required()==8,"stock altered competing order "+competing);
            var other=op(host,player,"create",PAPER,"",0);
            op(host,player,"cancel",other.id(),"",0);
            op(host,player,"active",order,"",0);
            op(host,player,"resume",order,"",0);
        }
        if(elapsed<=155){
            for(var line:press.settings.jobs)if(line!=null && line.output.is(Items.PAPER)){
                taken+=line.output.getCount();
                line.output=ItemStack.EMPTY;
                press.setChanged();
            }
            if(elapsed==15)host.orders.load(host.orders.save());
            if(elapsed==21)press.restore(press.snapshot());
        }
        if(elapsed==155){
            check(taken==6 && Orders.finished(host,order),"output removed "+taken+" "+Orders.active(host,player,order));
            check(press.supply.stream().mapToInt(ItemStack::getCount).sum()==6,"surplus stock");
            var history=op(host,player,"history",order,"",0);
            check(history.completed()==6,"history "+history);
            var repeat=op(host,player,"repeat",order,"",0);
            check(repeat.quantity()==5 && repeat.completed()==0,"repeat");
            // Production components in a different press cannot cover local demand.
            var other=devices.get(2);
            other.settings.rejectOrders=true;
            other.supply.set(0,NativeMachine.itemStack(TRACE).copyWithCount(3));
            String board="mainframe:circuit_board";
            var trace=op(host,player,"new",board,"",0);
            trace=op(host,player,"machine",board,press.deviceId().toString(),0);
            trace=op(host,player,"machine",TRACE,press.deviceId().toString(),0);
            check(trace.jobs().size()==2 && trace.jobs().getLast().needs().getFirst().required()==1,"other machine stock "+trace);
            other.supply.set(0,ItemStack.EMPTY);
            other.settings.rejectOrders=false;
            press.supply.set(2,NativeMachine.itemStack(TRACE));
            trace=Orders.view(host,player,session).detail();
            check(trace.jobs().size()==2 && trace.status().equals("ready") && trace.jobs().getFirst().item().equals(TRACE),"already supplied "+trace);
            press.supply.set(2,ItemStack.EMPTY);
            var route=trace.jobs().stream().filter(job->job.item().equals(TRACE)).findFirst().orElseThrow().recipe();
            op(host,player,"route",TRACE,route,0);
            op(host,player,"remember",TRACE,"1",0);
            host.orders.load(host.orders.save());
            trace=op(host,player,"new",TRACE,"",0);
            check(trace.jobs().getFirst().remembered() && trace.jobs().getFirst().recipe().equals(route),"saved press preference");
            op(host,player,"remember",TRACE,"0",0);
            op(host,player,"new",board,"",0);
            op(host,player,"machine",board,press.deviceId().toString(),0);
            op(host,player,"machine",TRACE,other.deviceId().toString(),0);
            op(host,player,"quantity","","",12);
            transfer=op(host,player,"create",board,"",0).id();
            check(other.intakeItems(new ItemStack(Items.COPPER_BLOCK,1),1)==1,"Supply rejected copper block");
            check(press.intakeItems(new ItemStack(Items.REDSTONE,3),3)==3,"Supply rejected redstone");
            check(press.intakeItems(new ItemStack(Items.PAPER,6),6)==6,"Supply rejected paper");
        }
        if(elapsed>155 && elapsed<315 && !moved){
            var details=Orders.active(host,player,transfer);
            if(details!=null && details.jobs().getFirst().status().equals("complete")){
                var copper=details.jobs().getLast().needs().getFirst();
                check(copper.required()==1 && copper.source().equals(devices.get(2).deviceId().toString()),"transfer "+details);
                var origin=devices.get(2);
                int slot=0;
                while(slot<origin.size() && (origin.stack(slot).isEmpty() || !MachineEntity.item(origin.stack(slot)).equals(TRACE)))slot++;
                check(slot<origin.size(),"physical trace");
                var taken=origin.stack(slot).split(1);
                check(Orders.active(host,player,transfer).jobs().getLast().needs().getFirst().equals(copper),"partial extraction altered plan");
                check(press.intakeItems(taken,1)==1,"manual transfer");
                // Initialise the production export cursor before exercising the capability against a remote target.
                origin.export((net.minecraft.server.level.ServerLevel)host.getLevel());
                int inserted=0;
                for(int i=0;i<6 && inserted==0;i++)inserted=NativeMachine.push(origin,(net.minecraft.server.level.ServerLevel)host.getLevel(),
                        press.getBlockPos(),net.minecraft.core.Direction.UP,slot,2,0);
                check(inserted==2 && origin.stack(slot).getCount()==45,"capability transfer");
                check(Orders.active(host,player,transfer).jobs().getLast().needs().getFirst().equals(copper),"delivery altered plan");
                moved=true;
            }
        }
        if(elapsed==315){
            check(moved && Orders.finished(host,transfer),"press transfer "+Orders.active(host,player,transfer));
            check(press.settings.jobs.stream().anyMatch(j->j!=null && !j.output.isEmpty() && MachineEntity.item(j.output).equals("mainframe:circuit_board") &&
                    j.output.getCount()==12),"board output");
            System.out.println("PASS physical transfer, external insertion, constant batch totals, press route override and preference");
            var gpu=op(host,player,"new",GPU,"graphics proc",0);
            gpu=op(host,player,"quantity","","",16);
            check(gpu!=null && gpu.jobs().size()==6 && gpu.status().equals("ready"),"GPU graph "+gpu);
            check(gpu.jobs().stream().flatMap(j->j.needs().stream()).noneMatch(n->n.item().contains("pickaxe")),"equipment recycling");
            check(gpu.jobs().stream().noneMatch(j->!j.item().startsWith("mainframe:")),"expanded basic material "+gpu);
            check(gpu.cpu()==null,"individual CPU minimum incorrectly blocked multi-job order");
            int jobs=gpu.jobs().size();
            check(Orders.edit(host,player,session,new Orders.Command("manual","mainframe:integrated_circuit","",1)).equals("invalid"),"manual override");
            var totals=new HashMap<String,Integer>();
            for(var job:gpu.jobs())for(var n:job.needs())totals.merge(n.item(),n.required(),Integer::sum);
            check(totals.get(COPPER)==32 && totals.get("minecraft:copper_block")==1 && totals.get(TRACE)==11 && totals.get("mainframe:silicon_wafer")==24,"GPU batch totals "+totals);
            var active=op(host,player,"create",GPU,"",0);
            order=active.id();
            var assigned=active.jobs().stream().filter(j->j.item().equals(TRACE)).findFirst().orElseThrow();
            var station=devices.stream().filter(d->d.deviceId().toString().equals(assigned.machine())).findFirst().orElseThrow();
            var lane=station.settings.jobs.stream().filter(j->j!=null && j.orderJob!=null && j.selection().equals("mainframe:press/circuit_trace")).findFirst().orElseThrow();
            checkOrderedPriority(host,player,station,lane);
            check(!lane.reuse && ManufacturingService.edit(host,player,station.deviceId(),null,lane.selection(),"reuse","true") && lane.reuse,"ordered reuse on");
            check(!ManufacturingService.edit(host,player,station.deviceId(),null,lane.selection(),"pin","true"),"ordered recipe changed");
            check(ManufacturingService.edit(host,player,station.deviceId(),null,lane.selection(),"reuse","false") && !lane.reuse,"ordered reuse off");
            System.out.println("PASS player controls reuse, full input totals, immutable ordered recipe");
            press.settings.customName="Electronics Press";
            var chosen=Orders.active(host,player,order).jobs().stream().filter(j->j.machine().equals(press.deviceId().toString())).findFirst();
            if(chosen.isEmpty()){
                devices.get(2).settings.customName="Electronics Press";
                press.settings.customName="Circuit Press";
            }
            check(Orders.active(host,player,order).jobs().stream().anyMatch(j->j.name().equals("Electronics Press")),"name");
            System.out.println("PASS shared queue, rounding, extraction, competing orders, reload, repeat, recursive GPU "+jobs+" jobs");
            return order;
        }
        return "";
    }
}
