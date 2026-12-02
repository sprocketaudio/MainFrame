package net.sprocketgames.basecontrol.runtime;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.IntToLongFunction;
import net.sprocketgames.basecontrol.core.StarterRule.Reading;

/** A sensor counts its sided inventory once for all selectors observed on this tick. */
public final class InventorySample {
    private Object handler;
    private long tick;
    private long total;
    private boolean valid;
    private final Map<String,Long> counts=new HashMap<>();

    public Reading read(Object source,long now,int slots,String selector,IntFunction<String> type,IntToLongFunction amount) {
        if(slots<0 || slots>256) return Reading.missing();
        if(handler!=source || tick!=now) {
            handler=source;
            tick=now;
            counts.clear();
            total=0;
            valid=true;
            for(int slot=0;slot<slots;slot++) {
                long n=amount.applyAsLong(slot);
                if(n<0 || Long.MAX_VALUE-total<n) { valid=false; break; }
                if(n==0) continue;
                total+=n;
                counts.merge(type.apply(slot),n,Long::sum);
            }
        }
        return valid?Reading.of(selector.isEmpty()?total:counts.getOrDefault(selector,0L),now):Reading.missing();
    }
}
