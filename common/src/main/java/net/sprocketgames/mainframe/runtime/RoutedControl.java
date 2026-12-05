package net.sprocketgames.mainframe.runtime;

import java.util.*;
import net.sprocketgames.mainframe.core.TransferProfile;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Arbitration occurs at the physical output's owning computer, including for instructions received through routers. */
public final class RoutedControl {
    private record Target(AdvancedNetwork owner,UUID actuator) {}
    private record Offer(AdvancedNetwork source,UUID actor,boolean on,int priority,long expiry,boolean manual,TransferProfile profile,Integer strength) {}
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
        pending.offers.put(actor,new Offer(source,actor,mode==1,15,dest.time()+duration,true,null,null));
        pending.nextCheck=0;return true;
    }
    static void offer(AdvancedNetwork from,AdvancedNetwork dest,UUID id,UUID actor,boolean on,int priority,boolean manual) {
        offer(from,dest,id,actor,on,priority,manual,null);
    }
    static void offer(AdvancedNetwork from,AdvancedNetwork dest,UUID id,UUID actor,boolean on,int priority,boolean manual,TransferProfile profile) {
        offer(from,dest,id,actor,on,priority,manual,profile,null);
    }
    static int appliedSignal(AdvancedNetwork source,AdvancedNetwork destination,UUID id){
        var pending=ACTIVE.get(new Target(destination,id));
        if(pending==null || pending.effective==null || pending.effective.source!=source
                || pending.effective.strength==null || pending.effective.expiry<=destination.time() || pending.last==null)return 0;
        return Math.max(0,pending.last.inspectionSignal());
    }
    static void offerSignal(AdvancedNetwork from,AdvancedNetwork dest,UUID id,UUID actor,int strength){
        offer(from,dest,id,actor,strength>0,0,false,null,strength);
    }
    private static void offer(AdvancedNetwork from,AdvancedNetwork dest,UUID id,UUID actor,boolean on,int priority,boolean manual,TransferProfile profile,Integer strength){
        long now=dest.time();
        var key=new Target(dest,id);var pending=ACTIVE.computeIfAbsent(key,k->new Pending());
        var token=manual?actor:from.id();
        if(pending.offers.size()<32 || pending.offers.containsKey(token)) {
            var prior=pending.offers.put(token,new Offer(from,actor,on,priority,now+(manual?100:20),manual,profile,strength));
            if(prior==null || prior.on!=on || prior.priority!=priority || !Objects.equals(prior.profile,profile) || !Objects.equals(prior.strength,strength))pending.nextCheck=now;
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
                if(pending.last!=null)pending.last.releaseOutput(k.owner.id());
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
                var endpoint=offer.manual?k.owner.localEndpoint(k.actuator,false,offer.actor):null;
                if(offer.manual && (!offer.source.permits(offer.actor) || endpoint==null || !endpoint.canAct(offer.actor))){
                    it.remove();continue;
                }
                boolean local=offer.source==k.owner;
                if(!local && !offer.source.neighbours(offer.actor).contains(k.owner)){it.remove();continue;}
                int score=(local?32:0)+(offer.manual?16:0)+offer.priority;
                if(best==null || score>rank || score==rank && compare(offer,best)<0){best=offer;rank=score;}
            }
            var device=best==null?null:k.owner.localEndpoint(k.actuator,false,best.actor);
            if(device!=null && best.source!=k.owner && !k.owner.payRemoteDelivery())device=null;
            if(p.last!=null && device!=p.last)p.last.releaseOutput(k.owner.id());
            if(device!=null && (best.strength!=null ? device.controlSignal(best.actor,k.owner.id(),best.strength) : best.manual ? device.manualOutput(best.actor,k.owner.id(),best.on) : device.controlProfile(best.actor,k.owner.id(),best.on,best.profile))){
                p.last=device;p.effective=best;
                p.authority=best.source==k.owner?(best.manual?"manual":"local"):"routed";
                ACTIVE.put(k,p);
            } else if(p.last!=null)p.last.releaseOutput(k.owner.id());
        }
    }
    private static int compare(Offer a,Offer b){
        int byCpu=a.source.id().compareTo(b.source.id());
        return byCpu!=0?byCpu:a.actor.compareTo(b.actor);
    }
}
