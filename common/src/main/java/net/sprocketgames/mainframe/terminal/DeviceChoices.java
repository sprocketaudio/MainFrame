package net.sprocketgames.mainframe.terminal;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Keeps a complete scrollable list while the server refreshes its rows in bounded batches. */
final class DeviceChoices {
    private record Key(UUID id,String role) {}
    private final Map<Key,StationView.Device> visible=new LinkedHashMap<>();
    private final Map<Key,StationView.Device> incoming=new LinkedHashMap<>();

    Collection<StationView.Device> values(){return visible.values();}

    void update(StationView snapshot){
        update(snapshot.devices(),snapshot.deviceListReset(),snapshot.deviceListComplete());
    }

    void update(List<StationView.Device> rows,boolean reset,boolean complete){
        if(reset){
            visible.clear();
            incoming.clear();
        }
        for(var row:rows){
            var key=new Key(row.id(),row.role());
            incoming.put(key,row);
            visible.put(key,row);
        }
        if(complete){
            visible.clear();
            visible.putAll(incoming);
            incoming.clear();
        }
    }
}
