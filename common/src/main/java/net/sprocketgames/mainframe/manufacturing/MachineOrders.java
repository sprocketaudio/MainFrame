package net.sprocketgames.mainframe.manufacturing;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.hardware.MaterialCatalogue;
import net.sprocketgames.mainframe.terminal.ProductionView;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.manufacturing.MachineEntity.Job;

/** Local, short-lived execution grants. Each output and its receipt share a block entity save. */
public final class MachineOrders {
    public record Need(String item,long required) {}
    public record Request(UUID job,UUID order,String recipe,String output,int yield,
                          long total,boolean runnable,String status,List<Need> needs,String target) {}

    private final MachineEntity machine;
    private final Map<UUID,Request> queue=new LinkedHashMap<>();
    private UUID host;
    private long deadline;
    private int revision;

    MachineOrders(MachineEntity machine){this.machine=machine;}

    public boolean accepting(){
        return machine.kind.fabrication() && machine.readable() && !machine.settings.collectionPending && !machine.settings.rejectOrders;
    }
    public boolean bound(){return machine.kind.fabrication() && machine.settings.ordersPending;}
    public long produced(UUID job){return machine.settings.receipts.getOrDefault(job,0L);}
    public boolean running(UUID job){return lane(job)!=null;}
    Job lane(UUID job){
        for(var line:machine.settings.jobs)if(line!=null && job.equals(line.orderJob))return line;
        return null;
    }
    ProductionView.OrderQueue view(CpuEntity cpu,UUID viewer,int offset){
        if(!machine.kind.fabrication() || cpu==null && !held() && !bound())return null;
        if(cpu==null || !cpu.computerId().equals(host) || offset<0 || queue.isEmpty())
            return new ProductionView.OrderQueue(accepting(),held() && !bound(),0,0,List.of());
        var level=(ServerLevel)machine.getLevel();
        var rows=new ArrayList<ProductionView.OrderRow>();
        int total=0;
        for(var r:queue.values()){
            if(MaterialCatalogue.concealed(level,viewer,r.output()) || MaterialCatalogue.concealed(level,viewer,r.target())
                    || r.needs().stream().anyMatch(n->MaterialCatalogue.concealed(level,viewer,n.item())))continue;
            if(total++<offset || rows.size()>=12)continue;
            var line=lane(r.job());
            var needs=r.needs().stream().map(n->new ProductionView.OrderItem(n.item(),n.required())).toList();
            rows.add(new ProductionView.OrderRow(r.target(),r.order().toString().substring(0,6),r.output(),
                    line==null?-1:machine.settings.jobs.indexOf(line),produced(r.job()),r.total(),r.status(),needs));
        }
        return new ProductionView.OrderQueue(accepting(),held() && !bound(),offset,total,List.copyOf(rows));
    }
    Request request(Job job){return job.orderJob==null?null:queue.get(job.orderJob);}
    boolean held(){return !machine.settings.finishedRecipes.isEmpty();}

    public void disconnected(UUID cpu){
        if(cpu.equals(host))reset();
    }
    void reset(){
        queue.clear();
        host=null;
    }
    void resume(){
        machine.settings.finishedRecipes.clear();
        for(var line:machine.settings.jobs)if(line!=null)line.orderBuffer=false;
        machine.setChanged();
    }
    private static boolean idle(Job line){
        return automatic(line) && !line.buffered();
    }
    private static boolean automatic(Job line){
        return line.automaticRecipe && line.enabled && !line.reuse && line.primary==null &&
                line.priority==1 && line.batch==0 && line.progress==0;
    }
    private boolean ready(Request r){
        return r.runnable() && !machine.monitor.recipePaused(r.recipe());
    }
    public boolean available(String recipe){
        if(!accepting())return false;
        boolean vacant=machine.hasLane();
        for(var line:machine.settings.jobs){
            if(line==null)continue;
            if(line.selection().equals(recipe))return line.orderJob==null && automatic(line) && (!line.buffered() || line.orderBuffer);
            if(line.orderJob==null && idle(line))vacant=true;
        }
        return vacant;
    }

    /** A new grant replaces the entire queue, including any cancelled assignments, without moving inventory. */
    public void sync(UUID cpu,List<Request> requests){
        var settings=machine.settings;
        if(!machine.kind.fabrication() || !machine.readable() || settings.collectionPending)return;
        if(!accepting())requests=List.of();
        host=cpu;
        revision=ManufacturingService.catalogueRevision();
        deadline=machine.getLevel().getGameTime()+10;
        queue.clear();
        for(var r:requests){
            if(produced(r.job())>=r.total())continue;
            queue.put(r.job(),r);
        }
        boolean pending=!queue.isEmpty();
        if(settings.ordersPending!=pending){
            settings.ordersPending=pending;
            machine.setChanged();
        }
        for(int i=0;i<settings.jobs.size();i++){
            var line=settings.jobs.get(i);
            if(line==null || line.orderJob==null)continue;
            var r=request(line);
            if(r==null || !r.recipe().equals(line.selection()) || !accepting()){
                release(i,line);
            }
        }
        if(!accepting())return;
        for(var r:queue.values())if(ready(r) && !running(r.job()))assign(r);
    }
    private void release(int slot,Job line){
        // End a finite batch without turning the same recipe into a continuous automatic job.
        machine.settings.finishedRecipes.add(line.selection());
        line.orderJob=null;
        line.priority=1; // An order-specific priority must not pin a completed buffer.
        line.progress=0;
        line.lastWork=Long.MIN_VALUE;
        line.activeRecipe=null;
        if(line.buffered()){
            line.orderBuffer=true;
            line.status="Batch complete";
        }else{
            machine.settings.jobs.set(slot,null);
            machine.jobsChanged();
        }
        machine.setChanged();
    }

    private void assign(Request r){
        String key=r.recipe();
        var jobs=machine.settings.jobs;
        int empty=jobs.indexOf(null),free=-1;
        for(int i=0;i<jobs.size();i++){
            var line=jobs.get(i);
            if(line==null)continue;
            var existing=request(line);
            boolean reclaimable=idle(line) && (existing==null || !ready(existing));
            if(line.selection().equals(key)){
                if(!reclaimable && !(line.orderBuffer && automatic(line)))return;
                line.orderBuffer=false;
                line.orderJob=r.job();
                line.status="Waiting for CPU";
                machine.setChanged();
                return;
            }
            if(reclaimable)free=i;
        }
        if(machine.hasLane()){
            free=empty>=0?empty:jobs.size();
        }else if(free<0)return;
        var line=new Job(key);
        line.operator=machine.ownerId();
        line.automaticRecipe=true;
        line.orderJob=r.job();
        machine.installLane(free,line);
        machine.setChanged();
    }
    boolean automaticRecipeBlocked(String selection){
        return machine.settings.finishedRecipes.contains(selection)
                || bound() && (host==null || queue.values().stream().anyMatch(r->r.recipe().equals(selection)));
    }
    boolean permits(Job line,CpuEntity cpu){
        if(line.orderBuffer)return false;
        if(line.orderJob==null)return true;
        var request=request(line);
        return accepting() && request!=null && request.runnable() && cpu!=null && cpu.computerId().equals(host)
                && machine.getLevel().getGameTime()<=deadline && revision==ManufacturingService.catalogueRevision()
                && produced(line.orderJob)<=request.total()-request.yield();
    }
    boolean matches(Job line,FabricationRecipes.Recipe recipe){
        if(line.orderJob==null)return true;
        var r=request(line);
        return r!=null && recipe.output().equals(r.output()) && recipe.count()==r.yield();
    }
    void completed(Job line,int count){
        if(line.orderJob==null)return;
        var receipts=machine.settings.receipts;
        long done=produced(line.orderJob)+count;
        receipts.remove(line.orderJob);
        receipts.put(line.orderJob,done);
        if(receipts.size()>1024){
            var it=receipts.keySet().iterator();
            while(it.hasNext())if(!queue.containsKey(it.next())){it.remove();break;}
        }
    }
}
