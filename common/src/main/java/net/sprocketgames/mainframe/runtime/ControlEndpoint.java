package net.sprocketgames.mainframe.runtime;

import java.util.Set;
import java.util.UUID;
import net.sprocketgames.mainframe.core.StarterRule;

public interface ControlEndpoint {
    UUID deviceId();
    UUID ownerId();
    default DeviceName peripheralName(){return null;}
    default StarterRule.Input monitoredInput(){return null;}
    default void monitoredInput(StarterRule.Input input){}
    default boolean inspectionVisible(UUID actor){return true;}
    default int inspectionSignal(){return -1;}
    Set<StarterRule.Input> measurements(UUID actor);
    StarterRule.Reading readMeasurement(UUID actor, StarterRule.Input input);
    default StarterRule.Reading readMeasurement(UUID actor, StarterRule.Input input,String resource) {
        return resource.isEmpty()?readMeasurement(actor,input):StarterRule.Reading.missing();
    }
    /** 0 for redstone, 1 for a gate, 2 for a gate with an item destination. */
    default int profileSupport(UUID actor) { return 0; }
    default boolean canAct(UUID actor) { return true; }
    default boolean controlProfile(UUID actor,UUID computer,boolean signal,net.sprocketgames.mainframe.core.TransferProfile profile) {
        if(profile!=null) { releaseOutput(computer); return false; }
        return controlOutput(actor,computer,signal);
    }
    default boolean manualOutput(UUID actor,UUID computer,boolean active){
        return controlOutput(actor,computer,active);
    }
    boolean controlOutput(UUID actor, UUID computer, boolean active);
    default boolean controlSignal(UUID actor, UUID computer, int strength){
        return controlOutput(actor,computer,strength>0);
    }
    void releaseOutput(UUID computer);
}
