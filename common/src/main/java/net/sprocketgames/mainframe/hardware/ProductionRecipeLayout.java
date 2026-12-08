package net.sprocketgames.mainframe.hardware;

import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.Row;

/** Geometry shared by the two JEI render adapters. Slot positions are icon coordinates. */
record ProductionRecipeLayout(int inputs,int attachments) {
    static final int WIDTH=188, HEIGHT=72, SLOT_Y=25, ATTACHMENT_Y=1, OUTPUT_X=150, WORK_Y=45, MIN_MIPS_X=2, MIN_MIPS_Y=62;
    static final int INPUT=ManufacturingSlotColors.INPUT, CONSUMABLE=ManufacturingSlotColors.REAGENT, ATTACHMENT=0xff8d72a0, OUTPUT=ManufacturingSlotColors.OUTPUT, SIGNATURE=0xff397caf;
    private static final int FIRST_INPUT_X=2, INPUT_SPACING=20, RESERVED_INPUTS=3;
    static ProductionRecipeLayout of(Row row){
        return new ProductionRecipeLayout((row.ingredients().isEmpty()?1:row.ingredients().size())
                +(row.reagents()>0?1:0),row.attachments().size());
    }
    int inputX(int index){return FIRST_INPUT_X+INPUT_SPACING*(Math.max(0,RESERVED_INPUTS-Math.max(2,inputs))+index);}
    int inputColour(int index,boolean hasReagent){return hasReagent && index==inputs-1?CONSUMABLE:INPUT;}
    int attachmentX(int index){return 170-19*(attachments-1-index);}
    int barStart(){return FIRST_INPUT_X+INPUT_SPACING*(RESERVED_INPUTS-1)+23;}
    int barEnd(){return OUTPUT_X-7;}
    int barCenter(){return (barStart()+barEnd())/2;}
    int segmentCount(){return (barEnd()-barStart()+2)/6;}
    int segmentX(int index){return barCenter()-(segmentCount()*6-2)/2+6*index;}
}
