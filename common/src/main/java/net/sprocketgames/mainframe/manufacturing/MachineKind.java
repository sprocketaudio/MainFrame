package net.sprocketgames.mainframe.manufacturing;

public enum MachineKind {
    FURNACE("induction_furnace"), EXTRACTOR("mineral_extractor"), SYNTHESISER("material_synthesiser"),
    PRESS("industrial_press"), LASER("laser_fabricator");

    public final String id;
    MachineKind(String id){this.id=id;}
    boolean recovery(){return this==FURNACE || this==EXTRACTOR;}
    boolean fabrication(){return this==PRESS || this==LASER;}
    boolean basic(){return this!=SYNTHESISER;}
    public static boolean isFabrication(String id){return PRESS.id.equals(id) || LASER.id.equals(id);}
}
