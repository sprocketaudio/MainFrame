package net.sprocketgames.basecontrol.runtime;

import java.util.function.ToIntBiFunction;
import net.minecraft.world.inventory.SimpleContainerData;
import net.sprocketgames.basecontrol.core.PortLimits;
import net.sprocketgames.basecontrol.core.PortLimits.Family;

public final class PortMenuData extends SimpleContainerData {
    public enum Field { FILTER, RATE, BATCH, DELIVERED, FLOW }
    private static final int FIELDS = Field.values().length;
    public PortMenuData() { super(1 + 2 * FIELDS * Family.values().length); }
    public boolean available() { return get(0) != 0; }
    public boolean chemicals() { return get(0)==2; }
    public int number(Family f, Field field) {
        int index = 1+2*(f.ordinal()*FIELDS+field.ordinal());
        return get(index+1)<<16 | get(index)&65535;
    }
    public void snapshot(PortLimits limits, long tick, boolean measured, ToIntBiFunction<Family,String> ids) {
        snapshot(limits,tick,measured,false,ids);
    }
    public void snapshot(PortLimits limits, long tick, boolean measured, boolean chemicals, ToIntBiFunction<Family,String> ids) {
        set(0,limits == null ? 0 : chemicals ? 2 : 1);
        for (var f : Family.values()) {
            for (var key : Field.values()) {
                long n = limits == null ? 0 : switch (key) {
                    case RATE -> limits.rate(f);
                    case BATCH -> limits.batch(f);
                    case DELIVERED -> limits.delivered(f);
                    case FLOW -> measured ? limits.flow(f,tick) : -1;
                    case FILTER -> limits.filter(f).isEmpty() ? -1 : ids.applyAsInt(f,limits.filter(f));
                };
                int value = (int)Math.min(Integer.MAX_VALUE,n);
                int index = 1+2*(f.ordinal()*FIELDS+key.ordinal());
                set(index,value&65535); set(index+1,value>>16);
            }
        }
    }
    public static int button(Family family,int operation) { return 16+family.ordinal()*8+operation; }
    public static final int RELEASE = 48;
    public static boolean validButton(int id) { return id >= 16 && id < 48 && (id-16)%8 < 7 || id == RELEASE; }
    public static Family family(int id) { return Family.values()[(id-16)/8]; }
    public static int operation(int id) { return (id-16)%8; }
}
