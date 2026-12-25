package net.sprocketgames.mainframe.wear;

import com.google.gson.Gson;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.sprocketgames.mainframe.cartography.Cartography;
import net.sprocketgames.mainframe.software.Software;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.hardware.BiologicalCatalogue;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.PlayerFeedback;

final class FieldNotes {
    record Note(String type,String title,String dimension,long pos,long time,String description,int count){}
    record View(String device,String name,int tier,int battery,Set<String> apps,Set<String> running,Set<String> hidden,Set<String> off,int trailColour,int routeColour,int trajectoryColour,Options config){}
    record Section(String name,List<String> keys){
        Section(String name,String... keys){this(name,List.of(keys));}
    }
    static final Map<String,List<Section>> SECTIONS=Map.of(
            StructuralScan.APP,List.of(new Section("detection",StructuralScan.OPTIONS)),
            "navigation",List.of(new Section("display","compass","coordinates","light","biome","dimension","time_day","weather"),
                    new Section("wayfinding","waypoints","deaths","breadcrumbs","route_guidance")),
            OrderPins.APP,List.of(new Section("diagnostics","faults","readings"),
                    new Section("orders","order_machines","order_right"),
                    new Section("network","data_cables","power_cables","display_cables","activity","endpoints","all_networks")),
            "motion_tracking",List.of(new Section("movement","hostile","friendly","players","direction","motion_trails"),
                    new Section("warnings","approaching","incoming_projectiles")),
            "trajectory_prediction",List.of(new Section("display","path","impact"),new Section("projectiles","bow","trident","throwables")),
            "threat_analysis",List.of(new Section("display","health","threat_armour","threat_attack","threat_effects"),
                    new Section("assessment","threat_class","threat_focus","threat_variants")));
    // Opt in on existing visors too, including those with an empty saved off list.
    private static final Set<String> EXTRA_READINGS=Set.of("time_day","weather","players");
    private static Set<String> disabled(ItemStack item){
        var off=Visors.list(item,"off");
        var readings=Visors.list(item,"readings");
        for(String key:EXTRA_READINGS)if(!readings.contains(key))off.add(key);
        return off;
    }
    static final List<String> DEFAULT_OFF=List.of("light","biome","dimension","breadcrumbs","order_machines",
            "data_cables","power_cables","display_cables","activity","endpoints","all_networks",
            "friendly");
    static final int NAME_LIMIT=44;
    static final List<String> ICONS=List.of("home","pickaxe","mountain","diamond","skull","warning","flag","portal");
    static final int[] COLOURS={0xff92eed9,0xffffb35c,0xffc3aaff,0xff9bd3ff,0xfffd8585,0xfff3f7ad,0xff95e78b,0xffedf3ff};
    static int trailColour(String value){
        if(value.length()!=1)return 0;
        int index=value.charAt(0)-'0';
        return index>=0 && index<COLOURS.length?index:0;
    }
    static String marker(Note n){return "mark_"+n.time+"_"+n.pos;}
    static boolean landmark(Note n){return n.type.equals("mark") || n.type.equals("death");}
    static final class Options{
        int motion_range=16,motion_interval=10;
        boolean detect_players=true;
    }
    private static Options settings=new Options();
    private static void configure(ServerLevel world){
        settings=new Options();
        world.getServer().getResourceManager().listResources("visor",id->id.getPath().equals("visor/settings.json")
                && id.getNamespace().equals("mainframe")).forEach((key,file)->{
            try(var reader=file.openAsReader()){
                Options next=JSON.fromJson(reader,Options.class);
                next.motion_range=Math.clamp(next.motion_range,2,32);
                next.motion_interval=Math.clamp(next.motion_interval,5,100);
                settings=next;
            }catch(Exception error){com.mojang.logging.LogUtils.getLogger().error("Invalid visor settings",error);}
        });
    }
    static final Gson JSON=new Gson();
    private static final String KEY="mf_field_";
    private static final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    private static final class Session {
        View last;
        Threats threats;
        final StructuralScan structure=new StructuralScan();
        OrderPins orders=new OrderPins();
        UUID id;
        final ArrayList<Note> notes=new ArrayList<>();
        int request=-1,notesAt=-10;
    }
    private static String dim(ServerPlayer p){return StationPlatform.dimension((ServerLevel)p.level());}
    private static Session session(ServerPlayer p,UUID id){
        var s=sessions.computeIfAbsent(p,k->new Session());
        if(!Objects.equals(id,s.id)){
            s.notes.clear();
            s.id=id;
            s.threats=id==null?null:new Threats(p,id);
            s.orders=new OrderPins();
            if(id!=null){
                String encoded=NativeVisor.data(p.getPersistentData(),KEY+id);
                if(!encoded.isBlank())s.notes.addAll(read(encoded));
            }
        }
        return s;
    }
    private static List<Note> read(String encoded){
        // The cartography atlas keeps its own independent trail for route finding.
        return Arrays.stream(JSON.fromJson(encoded,Note[].class)).filter(note->!note.type.equals("route")).toList();
    }
    static void sync(ServerPlayer p,ItemStack item,UUID library,boolean restore){
        String local=KEY+Visors.identity(item),remote=KEY+"backup_"+library;
        var tag=p.getPersistentData();
        String data=NativeVisor.data(tag,restore?remote:local);
        if(!data.isBlank()){
            var notes=new ArrayList<Note>();
            if(restore && !NativeVisor.data(tag,local).isBlank())notes.addAll(read(NativeVisor.data(tag,local)));
            var existing=new HashSet<>(notes);
            var markers=new HashSet<String>();
            for(var note:notes)if(landmark(note))markers.add(marker(note));
            for(var note:read(data)){
                if(!existing.add(note) || landmark(note) && !markers.add(marker(note)))continue;
                notes.add(note);
                if(notes.size()>128 || JSON.toJson(notes).length()>19000)notes.removeLast();
            }
            tag.putString(restore?local:remote,JSON.toJson(notes));
            if(restore)sessions.remove(p);
        }
        Threats.sync(p,Visors.identity(item),library,restore);
        if(restore)sessions.remove(p);
        Visors.write(item,"sync",String.valueOf(p.level().getGameTime()));
    }
    static void register(){
        Profiles.register();
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e)->configure(e.getServer().overworld()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.OnDatapackSyncEvent e)->{
            if(e.getPlayer()==null)configure(e.getPlayerList().getServer().overworld());
        });
        var bus=NeoForge.EVENT_BUS;
        bus.addListener((PlayerEvent.Clone e)->{
            var old=e.getOriginal().getPersistentData();
            NativeVisor.copy(old,e.getEntity().getPersistentData());
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e)->sessions.remove(e.getEntity()));
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST,(LivingDropsEvent e)->{
            if(!(e.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel server))return;
            for(var player:server.players()){
                var s=sessions.get(player);
                boolean killed=e.getSource().getEntity()==player;
                if(s==null || s.threats==null || !s.threats.observing(mob,killed)
                        || !Visors.active(player,Threats.APP) || !allowed(player,mob.blockPosition()))continue;
                s.threats.death(player,mob,killed,e.getDrops());
            }
        });
    }
    static boolean allowed(ServerPlayer p,BlockPos pos){
        var world=(ServerLevel)p.level();
        try(var context=AccessPolicy.inspection(p)){return world.hasChunkAt(pos) && AccessPolicy.allowed(world,pos,p.getUUID());}
    }
    static void death(ServerPlayer p){
        var s=sessions.get(p);
        if(s!=null && s.last!=null && s.last.running.contains("navigation"))record(p,s,"death","Death",p.blockPosition(),"",1);
    }
    static void encounter(ServerPlayer p,LivingEntity entity,float taken){
        if(!(entity instanceof Mob mob) || mob.isInvisibleTo(p) || !Visors.active(p,Threats.APP)
                || !allowed(p,mob.blockPosition()))return;
        session(p,Visors.device(p)).threats.combat(p,mob,taken);
    }
    private static String trim(String name,int size){return name.substring(0,Math.min(name.length(),size));}
    private static void record(ServerPlayer p,Session s,String type,String name,BlockPos pos,String text,int n){
        String dim=dim(p);
        var note=new Note(type,trim(name,64),dim,pos.asLong(),p.level().getGameTime(),trim(text,1500),n);
        var next=new ArrayList<>(s.notes);
        next.addFirst(note);
        save(p,s,next,note);
    }
    private static boolean save(ServerPlayer p,Session s,ArrayList<Note> next,Note added){
        String encoded=JSON.toJson(next);
        while(next.size()>128 || encoded.length()>19000){
            int old=next.size()-1;
            while(old>=0 && landmark(next.get(old)))old--;
            if(old<0 && added!=null && added.type.equals("death")){
                old=next.size()-1;
                while(old>=0 && !next.get(old).type.equals("death"))old--;
            }
            if(old<0 || next.get(old)==added)return false;
            next.remove(old);
            encoded=JSON.toJson(next);
        }
        s.notes.clear();
        s.notes.addAll(next);
        p.getPersistentData().putString(KEY+s.id,encoded);
        return true;
    }
    private static void markers(ServerPlayer p,Session s){
        WearPacket.send(p,"markers",JSON.toJson(s.notes.stream().filter(FieldNotes::landmark).toList()));
    }
    private static void waypoint(ServerPlayer p,ItemStack item,Session s,WearPacket packet){
        // Keep position and dimension server-owned. An edit identifies the original on this visor.
        String[] fields=packet.value().split(":",5);
        if(fields.length!=5 || !s.id.toString().equals(fields[0]) || !Visors.installed(item).contains("navigation"))return;
        var next=new ArrayList<>(s.notes);
        int index=-1;
        if(!fields[1].isEmpty()){
            for(int i=0;i<next.size();i++){
                var note=next.get(i);
                if(landmark(note) && marker(note).equals(fields[1])){index=i;break;}
            }
            if(index<0)return;
        }
        if(packet.op().equals("delete_mark")){
            if(index<0)return;
            next.remove(index);
            if(!save(p,s,next,null))return;
            var off=Visors.list(item,"off");
            if(off.remove(fields[1]))Visors.write(item,"off",String.join(",",off));
        }else{
            String icon=fields[2],name=fields[4].strip();
            if(!ICONS.contains(icon) || fields[3].length()!=1 || name.length()>NAME_LIMIT
                    || name.codePoints().anyMatch(c->Character.isISOControl(c) || c==167))return;
            int colour=Character.digit(fields[3].charAt(0),10);
            if(colour<0 || colour>=COLOURS.length)return;
            Note point;
            if(index<0){
                if(!Visors.active(p,"navigation"))return;
                var pos=p.blockPosition();
                if(name.isEmpty())name=pos.toShortString();
                point=new Note("mark",name,dim(p),pos.asLong(),p.level().getGameTime(),icon,colour);
                for(var note:next)if(landmark(note) && marker(note).equals(marker(point)))return;
                next.addFirst(point);
            }else{
                var old=next.get(index);
                if(name.isEmpty())return;
                if(old.type.equals("death"))icon="skull";
                point=new Note(old.type,name,old.dimension,old.pos,old.time,icon,colour);
                next.set(index,point);
            }
            if(!save(p,s,next,point)){
                WearPacket.send(p,"waypoint_full","");
                return;
            }
            if(index<0){
                if(fields[4].isBlank())PlayerFeedback.actionBar(p,"mainframe.visor.waypoint_added",name);
                if(Visors.active(p,"cartography"))Cartography.waymark(p,p.blockPosition(),name);
            }
        }
        markers(p,s);
    }
    static void checkScan(ServerPlayer p){
        var s=sessions.get(p);
        if(s!=null && s.threats!=null)s.threats.checkScan(p);
    }
    static void tick(ServerPlayer p,ItemStack item,Set<String> ids){
        Profiles.check(p);
        if(item.isEmpty() && !sessions.containsKey(p))return;
        var s=session(p,Visors.identity(item));
        int tier=item.isEmpty()?0:1;
        if(s.last==null || s.last.tier!=tier || tier!=0 && p.tickCount%100==0)
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new WearPacket("#wear",p.getId()+","+tier));
        View view=new View(String.valueOf(s.id),Visors.customName(item),tier,Visors.battery(item),Software.orderedModules(Visors.installed(item)),ids,Visors.list(item,"hidden"),disabled(item),trailColour(Visors.read(item,"trail_colour")),Visors.read(item,"route_colour").isEmpty()?3:trailColour(Visors.read(item,"route_colour")),trailColour(Visors.read(item,"trajectory_colour")),settings);
        if(!view.equals(s.last)){
            boolean load=s.last==null || !s.last.device.equals(view.device) || !s.last.apps.equals(view.apps);
            s.last=view;
            WearPacket.send(p,"view",JSON.toJson(view));
            if(load && view.apps.contains("navigation"))markers(p,s);
        }
        if(tier==0){sessions.remove(p);return;}
        s.threats.tick(p,ids.contains(Threats.APP),view.hidden.contains(Threats.APP));
        s.structure.tick(p,view);
        if(p.tickCount%10==0)s.orders.update(p,view);
        if(ids.contains("machine_diagnostics") && !view.hidden.contains("machine_diagnostics") && p.tickCount%10==0)diagnose(p);
    }
    static void request(ServerPlayer p,WearPacket packet){
        if(packet.op().equals("held_order_pref")){
            int split=packet.value().indexOf(':');
            if(split<0)return;
            var hand=switch(packet.value().substring(0,split)){
                case "main"->net.minecraft.world.InteractionHand.MAIN_HAND;
                case "off"->net.minecraft.world.InteractionHand.OFF_HAND;
                default->null;
            };
            String option=packet.value().substring(split+1);
            if(hand==null || !Visors.authorise(p.getItemInHand(hand),p))return;
            if(option.equals("status") || option.startsWith("unpin:") || option.startsWith("select:")){
                if(!option.equals("status")){
                    int separator=option.indexOf(':');
                    OrderPins.change(p,option.substring(0,separator),option.substring(separator+1));
                }
                OrderPins.menu(p);
            }else if(OrderPins.OPTIONS.contains(option))
                toggleOrderOption(p.getItemInHand(hand),option);
            return;
        }
        ItemStack item=Visors.equipped(p);
        if(item.isEmpty())return;
        var s=session(p,Visors.identity(item));
        if(s.request==p.tickCount)return;
        s.request=p.tickCount;
        if(packet.op().equals("notes") || packet.op().equals("profiles")){
            if(p.tickCount-s.notesAt<4)return;
            s.notesAt=p.tickCount;
        }
        switch(packet.op()){
            case "unpin","next","previous"->OrderPins.change(p,packet.op(),"");
            case "rename"->{
                String prefix=s.id+":";
                if(packet.value().startsWith(prefix))Visors.rename(item,packet.value().substring(prefix.length()));
            }
            case "running","hidden"->Visors.toggle(p,item,packet.value(),packet.op());
            case "trail_colour","route_colour","trajectory_colour"->{
                String value=packet.value();
                String owner=packet.op().equals("trajectory_colour")?"trajectory_prediction":"navigation";
                if(Visors.installed(item).contains(owner) && value.equals(Integer.toString(trailColour(value))))
                    Visors.write(item,packet.op(),value);
            }
            case "preference"->{
                var installed=Visors.installed(item);
                String value=packet.value();
                if(OrderPins.OPTIONS.contains(value)){
                    toggleOrderOption(item,value);
                    return;
                }
                var markers=s.notes.stream().filter(FieldNotes::landmark).map(FieldNotes::marker).toList();
                boolean valid=installed.contains("navigation") && markers.contains(value);
                for(String id:installed)
                    for(var section:SECTIONS.getOrDefault(id,List.of()))valid|=section.keys.contains(value);
                if(!valid)return;
                String key=EXTRA_READINGS.contains(value)?"readings":"off";
                var off=Visors.list(item,key);
                off.removeIf(k->k.startsWith("mark_") && !markers.contains(k));
                if(!off.remove(value))off.add(value);
                Visors.write(item,key,String.join(",",off));
            }
            case "mark","delete_mark"->waypoint(p,item,s,packet);
            case "notes"->{
                if(Visors.installed(item).contains(Threats.APP))s.threats.send(p);
            }
            case "profiles"->{
                s.threats.stopListing();
                if(!Visors.installed(item).contains(Profiles.APP))return;
                var result=new ArrayList<Note>();
                for(var org:BiologicalCatalogue.organisms()){
                    boolean known=BiologicalCatalogue.known((ServerLevel)p.level(),p.getUUID(),org);
                    if(!known && org.hidden())continue;
                    var rule=BiologicalCatalogue.acquisition(org);
                    result.add(new Note("bio",org.target(),"",0,0,known?"known":String.join(", ",rule.events()),0));
                    if(result.size()==160)break;
                }
                String payload=JSON.toJson(result);
                if(payload.length()<40000)WearPacket.send(p,"notes",payload);
            }
        }
    }

    private static void toggleOrderOption(ItemStack item,String option){
        var off=Visors.list(item,"off");
        if(!off.remove(option))off.add(option);
        Visors.write(item,"off",String.join(",",off));
    }
    private static void diagnose(ServerPlayer p){
        var hit=p.pick(p.blockInteractionRange(),1,false);
        String text="";
        if(hit instanceof BlockHitResult block && hit.getType()==HitResult.Type.BLOCK && allowed(p,block.getBlockPos())){
            try(var scope=AccessPolicy.inspection(p)){
                var detail=net.sprocketgames.mainframe.manufacturing.ManufacturingService.local(p,block.getBlockPos());
                if(detail!=null){
                    var lines=new StringJoiner("\n");
                    lines.add(detail.machine().name()+"  "+detail.machine().status());
                    for(var job:detail.jobs())lines.add(job.item()+"  "+job.status()+"  "+Math.round(job.rate())+"/min");
                    if(detail.synthesis()!=null)for(var row:detail.synthesis().rows())if(row.configured())lines.add(row.id()+"  "+row.status());
                    if(detail.synthesis()==null)for(var kind:net.sprocketgames.mainframe.client.AttachmentIcons.supported(detail.machine().type()))
                        if(!detail.attachments().contains(kind.name()))lines.add("- "+kind.id);
                    text=lines.toString();
                }else{
                    var lines=new StringJoiner("\n");
                    for(var row:net.sprocketgames.mainframe.hardware.CpuInspection.visor(p,block.getBlockPos())){
                        if(row.value()==null || row.value().getString().isEmpty())continue;
                        if(row.target()==null && !Set.of("utilisation","work_rate","consumption","temperature","average","hottest","maximum","formation","boot").contains(row.label()))continue;
                        String key=row.label().startsWith("mainframe.")?row.label():"mainframe.inspect."+row.label();
                        String label=row.label().isBlank()?"":net.minecraft.network.chat.Component.translatable(key).getString()+"  ";
                        lines.add(label+row.value().getString()+(row.target()==null?"":"  "+row.target().toShortString()));
                        if(row.target()!=null)WearPacket.send(p,"fault",Long.toString(row.target().asLong()));
                    }
                    text=lines.toString();
                }
            }
        }
        WearPacket.send(p,"inspect",trim(text,512));
    }
}
