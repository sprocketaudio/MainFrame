package net.sprocketgames.mainframe.watch;

import java.util.Locale;
import net.neoforged.neoforge.common.ModConfigSpec;

public enum Ability {
    BLINK("Blink",80,6,160,4,64),
    RECALL("Recall",64,8,1600,120,0),
    DISCHARGE("Discharge",40,6,400,8,32),
    RECOVERY("Recovery",32,4,240,30,0),
    TEMPORAL_ACCELERATION("Temporal Acceleration",48,8,80,45,0),
    EXTENDED_REACH("Extended Reach",24,4,12,0,12);

    private final String title;
    private final int capacity,demand,fe,seconds,blocks;
    private ModConfigSpec.IntValue minimum,work,cost,delay,distance;
    private ModConfigSpec.BooleanValue allowed;
    static ModConfigSpec.BooleanValue enabled,dimensions,combat,pvp,pvpLockdown;
    static ModConfigSpec.IntValue length,step;
    static ModConfigSpec.DoubleValue multiplier,damage,health,movement,mining,attack;

    Ability(String title,int capacity,int demand,int fe,int seconds,int blocks){
        this.title=title;this.capacity=capacity;this.demand=demand;this.fe=fe;this.seconds=seconds;this.blocks=blocks;
    }
    public String title(){return title;}
    public String id(){return name().toLowerCase(Locale.ROOT);}
    public boolean sustained(){return this==TEMPORAL_ACCELERATION || this==EXTENDED_REACH;}
    public boolean allowed(){return enabled.get() && allowed.get();}
    public int minimumMips(){return minimum.get();}
    public int workload(){return work.get();}
    public int cooldown(){return delay.get();}
    public int duration(){return this==TEMPORAL_ACCELERATION?length.get():0;}
    public int energy(){return (int)Math.ceil(cost.get()*multiplier.get());}
    public int range(){return distance==null?0:distance.get();}
    public int perBlock(){return this==BLINK?(int)Math.ceil(step.get()*multiplier.get()):0;}

    public static void configure(ModConfigSpec.Builder b){
        b.comment("Abilities use the paired Modular Computer. Monitoring remains available independently.").push("framebit");
        enabled=b.define("enabled",true);
        multiplier=b.comment("Scales all activation, distance and running costs.").defineInRange("energyMultiplier",1.0,.05,20.0);
        for(var a:values()){
            b.push(a.id());
            a.allowed=b.define("enabled",true);
            a.minimum=b.comment("Minimum installed CPU rating in MIPS. The workload setting controls how much free capacity activation needs.").defineInRange("mips",a.capacity,2,4096);
            a.work=b.comment(a.sustained()?"CPU units charged each active tick, in addition to the OS.":"CPU units charged once on activation, in addition to the OS.").defineInRange("workloadMips",a.demand,1,4096);
            a.cost=b.comment(a.sustained()?"Total FE each active tick.":"Total FE per activation.").defineInRange(a.sustained()?"fePerTick":"energy",a.fe,1,100000);
            a.delay=b.comment("Seconds from activation. Manual switch-off is always available.").defineInRange("cooldownSeconds",a.seconds,0,86400);
            if(a.blocks>0)a.distance=b.comment("Maximum distance in blocks.").defineInRange("range",a.blocks,a==EXTENDED_REACH?5:1,a==EXTENDED_REACH?32:128);
            switch(a){
                case BLINK->step=b.comment("Additional FE per block travelled.").defineInRange("fePerBlock",6,0,1000);
                case RECALL->{
                    dimensions=b.comment("Requires Quantum Antenna coverage.").define("crossDimension",true);
                    combat=b.comment("Allow extraction in combat.").define("inCombat",true);
                }
                case DISCHARGE->{
                    damage=b.comment("Damage before armour.").defineInRange("damage",12.0,1.0,100.0);
                    pvp=b.comment("Server PvP and team restrictions still apply.").define("pvp",true);
                    pvpLockdown=b.comment("Also immobilise players after an allowed Discharge hit.").define("pvpLockdown",false);
                }
                case RECOVERY->health=b.comment("Health points restored.").defineInRange("health",8.0,1.0,100.0);
                case TEMPORAL_ACCELERATION->{
                    length=b.defineInRange("durationSeconds",12,1,300);
                    movement=b.comment("Relative bonus, 0.4 adds 40 percent.").defineInRange("movementBonus",.4,0.0,2.0);
                    mining=b.comment("Relative block breaking speed bonus.").defineInRange("miningBonus",.75,0.0,5.0);
                    attack=b.comment("Relative attack speed bonus.").defineInRange("attackBonus",.3,0.0,2.0);
                }
                default->{}
            }
            b.pop();
        }
        b.pop();
    }
}
