package net.sprocketgames.mainframe.manufacturing;

public enum MachineKind {
    FURNACE("induction_furnace"), EXTRACTOR("mineral_extractor"), SYNTHESISER("material_synthesiser"),
    PRESS("industrial_press"), LASER("laser_fabricator"), BIO_SYNTHESISER("bio_synthesiser");

    public final String id;
    MachineKind(String id){this.id=id;}
    boolean recovery(){return this==FURNACE || this==EXTRACTOR;}
    boolean fabrication(){return this==PRESS || this==LASER;}
    boolean synthesis(){return this==SYNTHESISER || this==BIO_SYNTHESISER;}
    boolean basic(){return !synthesis();}
    boolean hasInputs(){return recovery() || fabrication();}
    private static final java.util.Set<String> IDS=java.util.Arrays.stream(values()).map(kind->kind.id)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
    public static boolean isMachine(String id){return IDS.contains(id);}
    public static boolean isFabrication(String id){return PRESS.id.equals(id) || LASER.id.equals(id);}
}
