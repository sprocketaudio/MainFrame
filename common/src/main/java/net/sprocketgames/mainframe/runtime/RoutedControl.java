package net.sprocketgames.mainframe.runtime;

import java.util.*;
import net.sprocketgames.mainframe.manufacturing.MachineEntity;
import net.sprocketgames.mainframe.core.TransferProfile;
import net.sprocketgames.mainframe.runtime.AccessPolicy.Requester;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Arbitration occurs at the physical output's owning computer, including for instructions received through routers. */
public final class RoutedControl {
    private record Target(AdvancedNetwork owner,UUID actuator,String recipe) {
        Target(AdvancedNetwork owner,UUID actuator){this(owner,actuator,"");}
        void release(ControlEndpoint endpoint){
            if(recipe.isEmpty())endpoint.releaseOutput(owner.id());
            else if(endpoint instanceof MachineEntity machine)machine.releaseRecipe(owner.id(),recipe);
        }
        boolean apply(ControlEndpoint device,Offer best){
            if(!recipe.isEmpty())return device instanceof MachineEntity machine && machine.controlRecipe(best.actor,owner.id(),recipe,best.on);
            if(best.strength!=null)return device.controlSignal(best.actor,owner.id(),best.strength);
            if(best.manual)return device.manualOutput(best.actor,owner.id(),best.on);
            return device.controlProfile(best.actor,owner.id(),best.on,best.profile);
        }
    }
    private record Offer(AdvancedNetwork source,UUID actor,boolean on,int priority,long expiry,boolean manual,TransferProfile profile,Integer strength,boolean automation,Requester requester) {
        // Only a directly issued manual command can retain its originating player.
        AccessPolicy.Interaction resume() {
            return requester==null ? null : requester.resume();
        }
    }
    private static final class Pending {
        final Map<UUID,Offer> offers=new HashMap<>();
        ControlEndpoint last;
        String authority="";
        Offer effective;
        long nextCheck;
    }
    private static final LinkedHashMap<Target,Pending> ACTIVE=new LinkedHashMap<>();
    private RoutedControl() {}
    static void install(){
        NeoForge.EVENT_BUS.addListener(RoutedControl::tick);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->ACTIVE.clear());
    }
    public static String authority(AdvancedNetwork owner,UUID id) {
        var p=ACTIVE.get(new Target(owner,id));return p==null?"":p.authority;
    }
    public static String authority(AdvancedNetwork source,UUID id,UUID actor) {
        var owner=source.destination(id,actor);
        return owner==null?"":authority(owner,id);
    }
    public static boolean manual(AdvancedNetwork source,UUID id,UUID actor,boolean on) {
        var dest=source.destination(id,actor);
        if(dest==null || !source.online())return false;
        offer(source,dest,id,actor,on,15,true);return true;
    }
    public static boolean widget(AdvancedNetwork network,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Board board,int action,UUID actor){
        if(board==null || action<0 || action/3>=board.widgets().size())return false;
        var widget=board.widgets().get(action/3);
        boolean pulse=widget.kind()==net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Kind.PULSE;
        if(!widget.control() || widget.output()==null || pulse && action%3!=1)return false;
        return command(network,widget.output(),actor,action%3,widget.holdTicks());
    }
    public static net.sprocketgames.mainframe.core.StarterRule.Reading commandState(AdvancedNetwork source,UUID id,UUID actor){
        var missing=net.sprocketgames.mainframe.core.StarterRule.Reading.missing();
        if(id==null || !source.online() || !source.permits(actor))return missing;
        var owner=source.destination(id,actor);
        var endpoint=owner==null?null:owner.localEndpoint(id,false,actor);
        if(endpoint==null || !endpoint.canAct(actor))return missing;
        long now=owner.time();
        int output=endpoint.inspectionSignal();
        var pending=ACTIVE.get(new Target(owner,id));
        if(pending==null || pending.effective==null || pending.effective.expiry<=now)return new net.sprocketgames.mainframe.core.StarterRule.Reading(0,now,true,Math.max(0,output),output>=0?15:0,0);
        var current=pending.effective;
        var own=pending.offers.get(actor);
        long mode=own!=null && own.source==source && own!=current?3:current.manual?(current.on?1:2):0;
        return new net.sprocketgames.mainframe.core.StarterRule.Reading(mode,now,true,Math.max(0,output),output>=0?15:0,current.manual?current.expiry-now:0);
    }
    public static boolean command(AdvancedNetwork source,UUID id,UUID actor,int mode,int duration){
        var dest=source.destination(id,actor);
        if(dest==null || !source.online() || !source.permits(actor))return false;
        var endpoint=dest.localEndpoint(id,false,actor);
        if(endpoint==null || !endpoint.canAct(actor))return false;
        var key=new Target(dest,id);
        var pending=ACTIVE.get(key);
        if(mode==0){
            if(pending!=null){pending.offers.remove(actor);pending.nextCheck=0;}
            return true;
        }
        if(mode<1 || mode>2 || duration<1 || duration>1200)return false;
        if(pending==null){pending=new Pending();ACTIVE.put(key,pending);}
        if(pending.offers.size()>=32 && !pending.offers.containsKey(actor))return false;
        pending.offers.put(actor,new Offer(source,actor,mode==1,15,dest.time()+duration,true,null,null,false,Requester.capture(actor)));
        pending.nextCheck=0;return true;
    }
    static void offer(AdvancedNetwork from,AdvancedNetwork dest,UUID id,UUID actor,boolean on,int priority,boolean manual) {
        offer(from,dest,id,actor,on,priority,manual,null);
    }
    static void offer(AdvancedNetwork from,AdvancedNetwork dest,UUID id,UUID actor,boolean on,int priority,boolean manual,TransferProfile profile) {
        offer(from,dest,id,actor,on,priority,manual,profile,null,false,"");
    }
    static void offerProgram(AdvancedNetwork source,AdvancedNetwork destination,UUID id,UUID actor,boolean on,
                             int priority,TransferProfile profile,boolean known,String recipe){
        offer(source,destination,id,actor,on,priority,false,profile,null,known,recipe);
    }
    static int appliedSignal(AdvancedNetwork source,AdvancedNetwork destination,UUID id){
        var pending=ACTIVE.get(new Target(destination,id));
        if(pending==null || pending.effective==null || pending.effective.source!=source
                || pending.effective.strength==null || pending.effective.expiry<=destination.time() || pending.last==null)return 0;
        return Math.max(0,pending.last.inspectionSignal());
    }
    static void offerSignal(AdvancedNetwork from,AdvancedNetwork dest,UUID id,UUID actor,int strength){
        offer(from,dest,id,actor,strength>0,0,false,null,strength,true,"");
    }
    private static void offer(AdvancedNetwork from,AdvancedNetwork dest,UUID id,UUID actor,boolean on,int priority,boolean manual,TransferProfile profile,Integer strength,boolean automation,String recipe){
        long now=dest.time();
        var key=new Target(dest,id,recipe);var pending=ACTIVE.computeIfAbsent(key,k->new Pending());
        var token=manual?actor:from.id();
        if(pending.offers.size()<32 || pending.offers.containsKey(token)) {
            var prior=pending.offers.put(token,new Offer(from,actor,on,priority,now+(manual?100:20),manual,profile,strength,automation,manual?Requester.capture(actor):null));
            if(prior==null || prior.on!=on || prior.priority!=priority || prior.automation!=automation || !Objects.equals(prior.profile,profile) || !Objects.equals(prior.strength,strength))pending.nextCheck=now;
        }
    }
    static void withdraw(AdvancedNetwork source,boolean lostTopology) {
        var it=ACTIVE.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();var pending=entry.getValue();var k=entry.getKey();
            if(lostTopology && k.owner==source)pending.offers.clear();
            else pending.offers.values().removeIf(o->o.source==source && (lostTopology || !o.manual));
            pending.nextCheck=0;
            if(pending.offers.isEmpty()){
                if(pending.last!=null)k.release(pending.last);
                it.remove();
            }
        }
    }
    private static void tick(ServerTickEvent.Post event){
        Map<AdvancedNetwork,Boolean> available=new HashMap<>();
        int count=Math.min(ACTIVE.size(),128);
        for(int i=0;i<count;i++){
            var e=ACTIVE.pollFirstEntry();var k=e.getKey();var p=e.getValue();
            long now=k.owner.time();
            if(now<p.nextCheck){ACTIVE.put(k,p);continue;}
            p.nextCheck=now+4;
            if(k.owner.removed() || !available.computeIfAbsent(k.owner,AdvancedNetwork::online))p.offers.clear();
            Offer best=null;int rank=-1;
            var it=p.offers.values().iterator();
            while(it.hasNext()){
                var offer=it.next();
                if(offer.expiry<=now || !available.computeIfAbsent(offer.source,AdvancedNetwork::online)) {it.remove();continue;}
                try(var request=offer.resume()){
                    if(offer.requester!=null && !offer.requester.active()){it.remove();continue;}
                    var endpoint=offer.manual?k.owner.localEndpoint(k.actuator,false,offer.actor):null;
                    if(offer.manual && (!offer.source.permits(offer.actor) || endpoint==null || !endpoint.canAct(offer.actor))){
                        it.remove();continue;
                    }
                    if(offer.source!=k.owner && !offer.source.neighbours(offer.actor).contains(k.owner)){it.remove();continue;}
                }
                int score=(offer.source==k.owner?32:0)+(offer.manual?16:0)+offer.priority;
                if(best==null || score>rank || score==rank && compare(offer,best)<0){best=offer;rank=score;}
            }
            try(var request=best==null?null:best.resume()){
                var device=best==null?null:k.owner.localEndpoint(k.actuator,false,best.actor);
                if(device!=null && best.source!=k.owner && !k.owner.payRemoteDelivery())device=null;
                if(p.last!=null && device!=p.last)k.release(p.last);
                if(device!=null && k.apply(device,best)){
                    if(best.automation)net.sprocketgames.mainframe.hardware.MainframeMilestones.award(k.owner.level(),best.actor,net.sprocketgames.mainframe.hardware.MainframeMilestones.LOOK_NO_HANDS);
                    p.last=device;p.effective=best;
                    p.authority=best.source==k.owner?(best.manual?"manual":"local"):"routed";
                    ACTIVE.put(k,p);
                } else if(p.last!=null)k.release(p.last);
            }
        }
    }
    private static int compare(Offer a,Offer b){
        int byCpu=a.source.id().compareTo(b.source.id());
        return byCpu!=0?byCpu:a.actor.compareTo(b.actor);
    }
}
