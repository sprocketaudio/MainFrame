package net.sprocketgames.mainframe.hardware;

import net.sprocketgames.mainframe.client.AttachmentBacking;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.Row;

/** Geometry shared by the two JEI render adapters. Slot positions are icon coordinates. */
record ProductionRecipeLayout(int inputs,int attachments) {
    static final int WIDTH=188, HEIGHT=72, SLOT_Y=25, ATTACHMENT_Y=1, OUTPUT_X=150, WORK_Y=45, MIN_MIPS_X=2, MIN_MIPS_Y=62;
    static final int INPUT=ManufacturingSlotColors.INPUT, CONSUMABLE=ManufacturingSlotColors.REAGENT,
            ATTACHMENT=ManufacturingSlotColors.CALIBRATION, OUTPUT=ManufacturingSlotColors.OUTPUT;
    // Darker than the output slot teal for text on the light JEI card.
    static final int TITLE=0xff295451, TEXT=0xff333333, HEADER_X=2, HEADER_Y=5;
    private static final int FIRST_INPUT_X=2, INPUT_SPACING=20, RESERVED_INPUTS=3;
    static ProductionRecipeLayout of(Row row){
        return new ProductionRecipeLayout((row.ingredients().isEmpty()?1:row.ingredients().size())
                +(row.reagents()>0?1:0),row.attachments().size());
    }
    int inputX(int index){return inputXForColumn(Math.max(0,RESERVED_INPUTS-Math.max(2,inputs))+index);}
    static int inputXForColumn(int column){return FIRST_INPUT_X+INPUT_SPACING*column;}
    int inputColour(int index,boolean hasReagent){return hasReagent && index==inputs-1?CONSUMABLE:INPUT;}
    static int attachmentX(int index,int count){return 170-19*(count-1-index);}
    int attachmentX(int index){return attachmentX(index,attachments);}
    int barStart(){return FIRST_INPUT_X+INPUT_SPACING*(RESERVED_INPUTS-1)+23;}
    int barEnd(){return OUTPUT_X-7;}
    ProgressBar bar(){return new ProgressBar(barStart(),barEnd());}

    record ProgressBar(int start,int end){
        int center(){return (start+end)/2;}
        int segmentCount(){return (end-start+2)/6;}
        int segmentX(int index){return center()-(segmentCount()*6-2)/2+6*index;}
        void draw(AttachmentBacking.Fill fill){draw(fill,SLOT_Y+8);}
        void draw(AttachmentBacking.Fill fill,int centerY){
            int segments=segmentCount();
            int filled=(int)(System.nanoTime()/75_000_000L%(segments+1));
            for(int i=0;i<segments;i++){
                int x=segmentX(i);
                fill.fill(x,centerY-4,x+4,centerY+4,i<filled?0xff648b85:0xffb3b8b3);
            }
        }
    }

    static void attachmentAccent(AttachmentBacking.Fill fill,int x){
        fill.fill(x+6,18,x+10,19,ATTACHMENT);
    }

    static void slotFrame(AttachmentBacking.Fill fill,int x,int y,int colour){
        outlinedBox(fill,x-1,y-1,18,18,colour);
    }

    static void outlinedBox(AttachmentBacking.Fill fill,int x,int y,int width,int height,int colour){
        fill.fill(x,y,x+width,y+height,colour);
        fill.fill(x+1,y+1,x+width-1,y+height-1,0xffdeded9);
    }
}
