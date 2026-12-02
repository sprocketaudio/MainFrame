package net.sprocketgames.basecontrol.terminal;

import java.util.List;
import net.sprocketgames.basecontrol.core.LogicProgram.Kind;
import static net.sprocketgames.basecontrol.core.LogicProgram.Kind.*;

/** Sources are indices into the same read-only example, in signal order. */
record HelpCircuit(Kind kind,String detail,int... sources) {
    private static HelpCircuit n(Kind kind,String detail,int... inputs){return new HelpCircuit(kind,detail,inputs);}
    static List<HelpCircuit> forArticle(String article){
        return switch(article){
            case "example.light","node.delay" -> List.of(n(SENSOR,"players"),n(THRESHOLD,"occupied",0),n(DELAY,"off15",1),n(ACTION,"lamp",2));
            case "example.stock","node.sensor","node.threshold" -> List.of(n(SENSOR,"logs"),n(THRESHOLD,"under500",0),n(ACTION,"farm",1));
            case "example.generator","node.and" -> List.of(n(SENSOR,"charge"),n(SENSOR,"coal"),n(THRESHOLD,"low",0),n(THRESHOLD,"hasfuel",1),n(AND,"both",2,3),n(ACTION,"generator",4));
            case "example.filter","node.action" -> List.of(n(SENSOR,"gold"),n(THRESHOLD,"lowgold",0),n(ACTION,"filter",1));
            case "example.cycle","node.clock" -> List.of(n(CLOCK,"cycle"),n(ACTION,"piston",0));
            case "example.fall","node.trend" -> List.of(n(TREND,"loss"),n(THRESHOLD,"losslimit",0),n(ACTION,"lamp",1));
            case "node.or" -> List.of(n(SENSOR,"water"),n(SENSOR,"charge"),n(THRESHOLD,"low",0),n(THRESHOLD,"low",1),n(OR,"either",2,3),n(ACTION,"lamp",4));
            case "node.not" -> List.of(n(SENSOR,"energy_flow"),n(THRESHOLD,"receiving_power",0),n(NOT,"no_power_flow",1),n(ACTION,"lamp",2));
            default -> List.of();
        };
    }
}
