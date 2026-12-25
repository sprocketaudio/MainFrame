package net.sprocketgames.mainframe.terminal;

import java.util.Comparator;
import java.util.Map;
import net.sprocketgames.mainframe.MainframeItems;

public final class ItemPickerOrder {
    private static Map<String,Integer> ranks=Map.of();

    public static void setRanks(Map<String,Integer> order){
        ranks=Map.copyOf(order);
    }

    public static Comparator<String> comparator(){
        var order=ranks;
        return Comparator.comparingInt((String id)->order.getOrDefault(id,Integer.MAX_VALUE))
                .thenComparing(MainframeItems.catalogueOrder());
    }

    private ItemPickerOrder(){}
}
