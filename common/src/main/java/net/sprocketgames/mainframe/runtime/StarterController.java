package net.sprocketgames.mainframe.runtime;

import java.util.List;
import java.util.UUID;
import net.sprocketgames.mainframe.core.StarterRule;

public final class StarterController {
    public static final int MAX_CONTROL_VALUE=32767;
    public static final int READING_BUTTON=64;
    public static boolean readingButton(int button){
        return button>=READING_BUTTON && button<READING_BUTTON+StarterRule.Input.values().length;
    }
    public enum Action { EMIT_REDSTONE }
    public static final int TURN_OFF_BUTTON=10, KEEP_STATE_BUTTON=11;
    public static boolean outputButton(int button){return button==TURN_OFF_BUTTON || button==KEEP_STATE_BUTTON;}

    public int signalStrength=15;
    public boolean keepState;
    private int lastSignal;

    public int signal(StarterRule.Result result,ControlEndpoint target){
        if(result==StarterRule.Result.ON && target instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity)return 15;
        return signal(result);
    }
    public int signal(StarterRule.Result result){
        return switch(result){
            case ON -> signalStrength;
            case OFF -> keepState ? lastSignal : 0;
            case UNAVAILABLE -> 0;
        };
    }
    public void delivered(int strength){lastSignal=strength;}
    public void releaseSignal(){lastSignal=0;}

    public UUID sensor;
    public UUID actuator;
    public StarterRule.Settings settings = new StarterRule.Settings(StarterRule.Input.PLAYER_NEARBY,
            StarterRule.Comparison.AT_LEAST, 1, 0);
    public boolean enabled;
    public int reading = -1;
    public int status;

    public boolean configured(){
        return signalStrength!=15 || keepState || enabled || sensor!=null || actuator!=null || settings.input()!=StarterRule.Input.PLAYER_NEARBY
                || settings.comparison()!=StarterRule.Comparison.AT_LEAST || settings.threshold()!=1 || settings.hysteresis()!=0;
    }

    public boolean editNumbers(int threshold,int margin,boolean enable,List<UUID> sensors,List<UUID> outputs,
                               java.util.Set<StarterRule.Input> supported){
        return editNumbers(threshold,margin,signalStrength,enable,sensors,outputs,supported);
    }

    public boolean editNumbers(int threshold,int margin,int strength,boolean enable,List<UUID> sensors,List<UUID> outputs,
                               java.util.Set<StarterRule.Input> supported){
        if(strength<0 || strength>15)return false;
        if(threshold<0 || threshold>MAX_CONTROL_VALUE || margin<0 || margin>MAX_CONTROL_VALUE)return false;
        if(enable && (enabled || sensor==null || actuator==null || !sensors.contains(sensor)
                || !outputs.contains(actuator) || !supported.contains(settings.input())))return false;
        if(threshold==settings.threshold() && margin==settings.hysteresis() && !enable){
            if(signalStrength==strength)return false;
            signalStrength=strength;
            return true;
        }
        signalStrength=strength;
        settings=new StarterRule.Settings(settings.input(),settings.comparison(),threshold,margin);
        enabled=enable;
        fault(enabled?3:0);
        return true;
    }

    public boolean select(boolean input,UUID device,List<UUID> choices){
        if(!choices.contains(device) || device.equals(input?sensor:actuator))return false;
        if(input)sensor=device;else actuator=device;
        enabled=false;
        fault(0);
        return true;
    }

    public boolean selectSource(UUID device,List<UUID> choices,java.util.Set<StarterRule.Input> supported){
        if(supported.stream().noneMatch(input->!input.percentage()) || !select(true,device,choices))return false;
        if(!supported.contains(settings.input())){
            var input=supported.stream().filter(value->!value.percentage())
                    .min(java.util.Comparator.comparingInt(Enum::ordinal)).orElseThrow();
            settings=new StarterRule.Settings(input,settings.comparison(),settings.threshold(),settings.hysteresis());
        }
        return true;
    }

    public void fault(int code) {
        reading = -1;
        status = code;
    }

    public StarterRule.Result evaluate(StarterRule.Reading sample, long now) {
        if (!enabled) {
            fault(0);
            return StarterRule.Result.OFF;
        }
        var result = StarterRule.evaluate(settings, sample, now, 20, status == 1);
        reading = result == StarterRule.Result.UNAVAILABLE ? -1 : Math.clamp(sample.value(),Integer.MIN_VALUE,Integer.MAX_VALUE);
        status = switch (result) {
            case ON -> 1;
            case OFF -> 2;
            case UNAVAILABLE -> 3;
        };
        return result;
    }

    public boolean edit(int button, List<UUID> sensors, List<UUID> actuators, boolean hasInventory) {
        return edit(button,sensors,actuators,hasInventory,false);
    }

    public boolean edit(int button, List<UUID> sensors, List<UUID> actuators, boolean hasInventory, boolean hasAeMonitor) {
        var supported=java.util.EnumSet.of(StarterRule.Input.PLAYER_NEARBY,StarterRule.Input.REDSTONE_INPUT);
        if (hasInventory) supported.add(StarterRule.Input.ITEM_COUNT);
        if (hasAeMonitor) supported.add(StarterRule.Input.AE2_MONITOR_ITEMS);
        return edit(button,sensors,actuators,supported);
    }
    public boolean edit(int button,List<UUID> sensors,List<UUID> actuators,java.util.Set<StarterRule.Input> supported) {
        if(outputButton(button)){
            boolean keep=button==KEEP_STATE_BUTTON;
            if(keepState==keep)return false;
            keepState=keep;
            return true;
        }
        var input = settings.input();
        var comparison = settings.comparison();
        int threshold = settings.threshold();
        int band = settings.hysteresis();
        switch (button) {
            case 0 -> sensor = next(sensors, sensor);
            case 1 -> actuator = next(actuators, actuator);
            case 2 -> {
                if (supported.stream().allMatch(StarterRule.Input::percentage)) return false;
                var inputs = StarterRule.Input.values();
                do {
                    input = inputs[(input.ordinal()+1) % inputs.length];
                } while (!supported.contains(input) || input.percentage());
            }
            case 3 -> comparison = comparison == StarterRule.Comparison.AT_LEAST
                    ? StarterRule.Comparison.AT_MOST : StarterRule.Comparison.AT_LEAST;
            case 4 -> threshold = Math.max(0, threshold - 1);
            case 5 -> threshold = Math.min(MAX_CONTROL_VALUE, threshold + 1);
            case 6 -> {
                if (!enabled && (sensor == null || actuator == null || !supported.contains(input) || !sensors.contains(sensor)
                        || !actuators.contains(actuator))) return false;
                enabled = !enabled;
                fault(enabled ? 3 : 0);
                return true;
            }
            case 7 -> band = Math.max(0, band - 1);
            case 8 -> band = Math.min(MAX_CONTROL_VALUE, band + 1);
            default -> {
                if(!readingButton(button))return false;
                var chosen=StarterRule.Input.values()[button-READING_BUTTON];
                if(chosen==input || chosen.percentage() || !supported.contains(chosen))return false;
                input=chosen;
            }
        }
        settings = new StarterRule.Settings(input, comparison, threshold, band);
        enabled = false;
        fault(0);
        return true;
    }

    private static UUID next(List<UUID> ids, UUID id) {
        if (ids.isEmpty()) return null;
        int index = id == null ? -1 : ids.indexOf(id);
        return ids.get((index + 1) % ids.size());
    }
}
