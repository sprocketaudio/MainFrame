package net.sprocketgames.mainframe.watch;

/** Sent only while the wrist is raised. Active timers use the existing ability state stream. */
public record WatchReading(String status,String name,int rating,int free,long stored,long capacity,
                           int deliverable,boolean throttled,int signal,Diagnostics diagnostics){
    public static WatchReading offline(String status){
        return new WatchReading(status,"",0,0,0,0,0,false,0,new Diagnostics(0,0,0));
    }
    enum Check {
        READY, RATING, BUSY, ENERGY, POWER, DISABLED, HEALTH, TARGET, LANDING, COMBAT, RANGE, DENIED, OFFLINE;
        static Check of(String state){
            return switch(state){
                case "Ready" -> READY;
                case "Low MIPS" -> RATING;
                case "CPU busy" -> BUSY;
                case "Low energy" -> ENERGY;
                case "No power" -> POWER;
                case "Disabled" -> DISABLED;
                case "Full health" -> HEALTH;
                case "No target" -> TARGET;
                case "No safe landing" -> LANDING;
                case "In combat" -> COMBAT;
                case "Out of range" -> RANGE;
                case "No access" -> DENIED;
                default -> OFFLINE;
            };
        }
    }
    // Low four bits identify the reason. Only send a value when the display needs one.
    public record Diagnostics(int first,int second,int third){
        private int at(int slot){return slot==0?first:slot==1?second:third;}
        int amount(int slot){return at(slot)>>>4;}
        Check check(int slot){
            int code=at(slot)&15;
            return code<Check.values().length?Check.values()[code]:Check.OFFLINE;
        }
    }
}
