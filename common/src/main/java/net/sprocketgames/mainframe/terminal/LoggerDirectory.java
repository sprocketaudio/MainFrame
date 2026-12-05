package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.terminal.StationPacket.LoggerSource;
import net.sprocketgames.mainframe.terminal.StationPacket.LoggerSources;

/** The Add Logger picker streams its own directory independently of the desktop device page. */
final class LoggerDirectory {
    private List<AdvancedNetwork.Entry> entries;
    private List<LoggerSource> published=List.of();
    private final List<LoggerSource> collecting=new ArrayList<>();
    private int cursor;
    private boolean streaming;
    private long refreshAfter;

    void update(ServerPlayer player,UUID session,AdvancedNetwork network,List<AdvancedNetwork.Entry> sources,long now){
        if(!sources.equals(entries)){
            entries=List.copyOf(sources);
            collecting.clear();
            cursor=0;
            streaming=true;
        }else if(cursor==entries.size()){
            if(now<refreshAfter)return;
            collecting.clear();
            cursor=0;
        }
        boolean first=cursor==0;
        int previousSize=collecting.size();
        int end=Math.min(entries.size(),cursor+LoggerSources.BATCH);
        UUID actor=player.getUUID();
        while(cursor<end){
            var entry=entries.get(cursor++);
            if(!entry.role().equals("sensor") && !entry.role().equals("system"))continue;
            var endpoint=network.endpoint(entry.id(),true,actor);
            if(endpoint==null || !endpoint.inspectionVisible(actor))continue;
            var inputs=endpoint.measurements(actor).stream().sorted().toList();
            if(inputs.isEmpty())continue;
            String name=network.deviceName(endpoint,actor);
            if(name.isBlank())name=Component.translatable("mainframe.station.sensor").getString()+" "+entry.address();
            if(entry.routed())name=Component.translatable("mainframe.station.routed_name",name).getString();
            collecting.add(new LoggerSource(entry.id(),name,inputs));
        }
        boolean done=cursor==entries.size();
        if(streaming){
            send(player,session,first,done,collecting.subList(previousSize,collecting.size()));
        }else if(done && !published.equals(collecting)){
            // A sensor can change its available measurements without changing its network identity.
            for(int i=0;i<Math.max(1,collecting.size());i+=LoggerSources.BATCH){
                int stop=Math.min(collecting.size(),i+LoggerSources.BATCH);
                send(player,session,i==0,stop==collecting.size(),collecting.subList(i,stop));
            }
        }
        if(done){
            published=List.copyOf(collecting);
            streaming=false;
            refreshAfter=now+100;
        }
    }

    private static void send(ServerPlayer player,UUID session,boolean reset,boolean done,List<LoggerSource> batch){
        PacketDistributor.sendToPlayer(player,new LoggerSources(session,reset,done,List.copyOf(batch)));
    }
}
