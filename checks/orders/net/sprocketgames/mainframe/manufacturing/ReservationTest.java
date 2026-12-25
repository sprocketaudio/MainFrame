package net.sprocketgames.mainframe.manufacturing;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

public final class ReservationTest {
    public static void main(String[] args){
        var first=UUID.randomUUID();
        var second=UUID.randomUUID();
        var third=UUID.randomUUID();
        var pinned=UUID.randomUUID();
        var queue=List.of(first,second,third,pinned);
        var owners=new HashMap<UUID,List<Orders.Reservation>>();
        owners.put(pinned,List.of(new Orders.Reservation(third,"Press 3"),new Orders.Reservation(second,"Press 1")));
        owners.put(second,List.of(new Orders.Reservation(first,"Laser 1")));
        var tracked=Orders.followReservations(queue,pinned,id->owners.getOrDefault(id,List.of()),id->true);
        if(!tracked.owner().equals(first) || !tracked.machine().equals("Laser 1"))throw new AssertionError("earliest chain");
        if(Orders.followReservations(queue,pinned,id->owners.getOrDefault(id,List.of()),id->!id.equals(first))!=null)
            throw new AssertionError("restricted details");
        owners.remove(second);
        if(!Orders.followReservations(queue,pinned,id->owners.getOrDefault(id,List.of()),id->true).owner().equals(second))
            throw new AssertionError("return to intermediate order");
        owners.clear();
        if(!Orders.followReservations(queue,pinned,id->List.of(),id->true).owner().equals(pinned))
            throw new AssertionError("return to pin");
        System.out.println("PASS earliest reservation, chain, restricted access and release");
    }
}
