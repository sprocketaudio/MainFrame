package net.sprocketgames.mainframe.manufacturing;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.function.Predicate;

/** An insertion into one existing buffer or into a newly configured row. */
record FurnaceIntake(int slot,String output,int space) {
    record Buffer(int slot,String output,int space,boolean enabled) {}

    int accepted(int amount){return Math.clamp(amount,0,space);}

    static FurnaceIntake choose(List<Buffer> buffers,Collection<String> outputs,Predicate<String> matches,
                               int vacantSlot,int stackLimit,int rowLimit,boolean automated){
        var configured=new HashSet<String>();
        boolean matchingRow=false;
        for(var buffer:buffers){
            configured.add(buffer.output);
            if(!matches.test(buffer.output))continue;
            matchingRow=true;
            if(buffer.space>0 && (!automated || buffer.enabled))
                return new FurnaceIntake(buffer.slot,buffer.output,buffer.space);
        }
        if(matchingRow || vacantSlot<0 || configured.size()>=rowLimit)return null;
        for(String output:outputs)
            if(!configured.contains(output) && matches.test(output))return new FurnaceIntake(vacantSlot,output,stackLimit);
        return null;
    }
}
