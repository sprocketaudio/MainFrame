package net.sprocketgames.mainframe.core;

/** Thermal and electrical balance for the standalone generator. */
public final class Thermoelectric {
    public static final int MAX_OUTPUT = 64, CAPACITY = MAX_OUTPUT * 20;
    public static final double AIR = 20, LAVA = 1000;
    public static final double HOT_CONTACT = .25, COLD_CONTACT = .15, CONDUCTOR = .085;
    public static final double INTERNAL = .045, AIR_FACE = .0011;
    public static final double FIN_FACE = ThermalBalance.DEFAULT.fin();
    public static final double ICE_FACE = .005, PACKED_FACE = .010, BLUE_FACE = .0165;
    public static final double NODE_MASS = 8;
    private Thermoelectric() {}

    public static double generation(double hot, double cold, boolean heated) {
        return heated ? Math.clamp((hot-cold)*95/(LAVA-AIR),0,MAX_OUTPUT) : 0;
    }
}
