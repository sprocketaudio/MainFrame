package net.sprocketgames.basecontrol.core;

import java.util.Arrays;

/** A directional gate's filter, per-tick ceiling, and finite delivery allowance. */
public final class PortLimits {
    public enum Family { ITEM, FLUID, ENERGY, CHEMICAL }
    private static final int[] SIZES = {0,1,4,8,16,32,64,256,1000,4000,16000,64000,1000000};
    public static final int MAX_LIMIT = SIZES[SIZES.length-1];
    private static final int WINDOW = 20;
    private static final int FAMILIES = Family.values().length;
    private final String[] filter = new String[FAMILIES];
    private final int[] rate = new int[FAMILIES], batch = new int[FAMILIES];
    private final long[] delivered = new long[FAMILIES];
    private final long[][] times = new long[FAMILIES][WINDOW], amounts = new long[FAMILIES][WINDOW];
    private TransferProfile command = TransferProfile.OPEN;
    public TransferProfile command(){return command;}
    public void command(TransferProfile profile) { command = profile == null ? TransferProfile.OPEN : profile; }
    private boolean invalid;
    public PortLimits() { Arrays.fill(filter,""); }

    public String filter(Family family) { return filter[family.ordinal()]; }
    public int rate(Family family) { return rate[family.ordinal()]; }
    public int batch(Family family) { return batch[family.ordinal()]; }
    public long delivered(Family family) { return delivered[family.ordinal()]; }
    public boolean matches(Family family, String id) {
        String allowed = filter(family);
        return !invalid && (family != Family.ITEM || command.permits(id)) && (allowed.isEmpty() || allowed.equals(id));
    }

    /** pending is reserved by the native transaction, and does not include a committed transfer. */
    public int allow(Family family, String id, long tick, long pending, int offered) {
        if (offered <= 0 || tick < 0 || pending < 0 || !matches(family,id)) return 0;
        int i = family.ordinal(), slot = (int)(tick % WINDOW);
        long permitted = offered;
        if (rate[i] != 0) {
            long used = times[i][slot] == tick ? amounts[i][slot] : 0;
            permitted = Math.min(permitted, rate(family) - used - pending);
        }
        if (batch[i] != 0) permitted = Math.min(permitted, batch(family) - delivered[i] - pending);
        return (int)Math.max(0, permitted);
    }

    /** Returns true only when persistent allowance state changed. */
    public boolean commit(Family family,long tick,long quantity) {
        if (quantity <= 0 || tick < 0) return false;
        int i = family.ordinal(), slot = (int)(tick % WINDOW);
        long before = times[i][slot] == tick ? amounts[i][slot] : 0;
        amounts[i][slot] = Math.min(Long.MAX_VALUE - quantity, before) + quantity;
        times[i][slot] = tick;
        if (batch[i] == 0) return false;
        delivered[i] = Math.min(batch(family), delivered[i] + Math.min(quantity, Integer.MAX_VALUE));
        return true;
    }

    public long flow(Family family, long now) {
        long total = 0;
        int i = family.ordinal();
        for (int slot = 0; slot < WINDOW; slot++) {
            long age = now - times[i][slot];
            if (age >= 0 && age < WINDOW) total += Math.min(Long.MAX_VALUE-total, amounts[i][slot]);
        }
        return total;
    }

    public boolean edit(Family family, int operation, String heldResource) {
        if (invalid) return false;
        int i = family.ordinal();
        switch (operation) {
            case 0 -> {
                if (family == Family.ENERGY || !validId(heldResource)) return false;
                filter[i] = heldResource;
            }
            case 1 -> filter[i] = "";
            case 2 -> rate[i] = step(rate[i],false);
            case 3 -> rate[i] = step(rate[i],true);
            case 4 -> batch[i] = step(batch[i],false);
            case 5 -> batch[i] = step(batch[i],true);
            case 6 -> delivered[i] = 0;
            default -> { return false; }
        }
        if (batch[i] == 0) delivered[i] = 0;
        return true;
    }

    public boolean setLimit(Family family,boolean batchLimit,int value) {
        if(invalid || value<0 || value>MAX_LIMIT)return false;
        int i=family.ordinal();
        if(batchLimit){
            batch[i]=value;
            if(value==0)delivered[i]=0;
        }else rate[i]=value;
        return true;
    }

    private static int step(int current,boolean up) {
        int index=Arrays.binarySearch(SIZES,current);
        int next=index>=0?index+(up?1:-1):(-index-1)-(up?0:1);
        return SIZES[Math.clamp(next,0,SIZES.length-1)];
    }

    public void clear() {
        invalid = false;
        command = TransferProfile.OPEN;
        Arrays.fill(filter,""); Arrays.fill(rate,0); Arrays.fill(batch,0); Arrays.fill(delivered,0);
    }
    public String encode() {
        if (invalid) return "invalid";
        var out = new StringBuilder("3");
        for (var f : Family.values()) {
            int i = f.ordinal();
            out.append('|').append(filter[i]).append(',').append(rate[i]).append(',')
                    .append(batch[i]).append(',').append(delivered[i]);
        }
        return out.toString();
    }
    public void restore(String encoded) {
        clear();
        if (encoded.isEmpty()) return;
        var sections = encoded.length() <= 1200 ? encoded.split("\\|",-1) : new String[0];
        invalid = true;
        boolean legacy=sections.length==4 && sections[0].equals("1");
        boolean presets=legacy || sections.length==FAMILIES+1 && sections[0].equals("2");
        if (!presets && (sections.length!=FAMILIES+1 || !sections[0].equals("3"))) return;
        try {
            for (var family : Family.values()) {
                int i = family.ordinal();
                if (legacy && family==Family.CHEMICAL) break;
                var fields = sections[i+1].split(",",-1);
                if (fields.length != 4 || !fields[0].isEmpty() && (family == Family.ENERGY || !validId(fields[0]))) return;
                int r = Integer.parseInt(fields[1]), b = Integer.parseInt(fields[2]);
                long sent = Long.parseLong(fields[3]);
                int maximum=presets?SIZES.length-1:MAX_LIMIT;
                if (r < 0 || r > maximum || b < 0 || b > maximum || sent < 0 || sent > MAX_LIMIT) return;
                filter[i] = fields[0]; rate[i] = presets?SIZES[r]:r; batch[i] = presets?SIZES[b]:b; delivered[i] = sent;
            }
            invalid = false;
        } catch (NumberFormatException malformed) {
            invalid = true;
        }
    }
    private static boolean validId(String id) {
        return id != null && id.length() <= 256 && id.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+");
    }
}
