package net.sprocketgames.mainframe.hardware;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.client.AttachmentBacking;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteText;

/** Shared geometry for the two native JEI adapters. */
final class SynthesisRecipeCard {
    static final int WIDTH=ProductionRecipeLayout.WIDTH, HEIGHT=82;
    static final int REQUIREMENT_Y=ProductionRecipeLayout.SLOT_Y;
    static final int SIGNATURE_X=ProductionRecipeLayout.inputXForColumn(1);
    static final int OUTPUT_X=ProductionRecipeLayout.OUTPUT_X, OUTPUT_Y=REQUIREMENT_Y;
    static final int CPU_Y=ProductionRecipeLayout.WORK_Y, GPU_Y=CPU_Y+18;
    private static final int WORK_LABEL_OFFSET=19;

    record Text(Component label,int x,int y,int width,int colour) {}
    record Reading(int x,int y,Text text) {
        boolean contains(double px,double py){
            return px>=x && px<text.x()+text.width() && py>=y && py<y+16;
        }
    }
    record Content(MaterialRouteView.Route route,Component family,List<RouteRequirements.Item> requirements) {
        Text heading(){
            int count=MaterialJeiRows.attachments(route).size();
            int right=count==0?WIDTH-2:ProductionRecipeLayout.attachmentX(0,count)-4;
            return new Text(family,ProductionRecipeLayout.HEADER_X,ProductionRecipeLayout.HEADER_Y,
                    right-ProductionRecipeLayout.HEADER_X,ProductionRecipeLayout.TITLE);
        }
        Component signatureTooltip(){return MaterialRouteText.familyCost(route.signatures(),family);}
        ProductionRecipeLayout.ProgressBar bar(){return new ProductionRecipeLayout(1,0).bar();}
        Reading work(Font font,boolean gpu){
            var label=Component.translatable("mainframe.jei.production.work",format(gpu?route.gpuWork():route.totalCpuWork()));
            int y=gpu?GPU_Y:CPU_Y;
            int center=bar().center();
            int width=Math.min(font.width(label),2*Math.min(center-2,WIDTH-center-2)-WORK_LABEL_OFFSET);
            int x=center-(WORK_LABEL_OFFSET+width)/2;
            return new Reading(x,y,new Text(label,x+WORK_LABEL_OFFSET,y+4,width,ProductionRecipeLayout.TEXT));
        }
    }

    private SynthesisRecipeCard(){}

    static Content of(MaterialRouteView.Route route){
        return new Content(route,MaterialJeiRows.family(route),RouteRequirements.items(route.setup()));
    }

    static int requirementX(RouteRequirements.Item item){
        return ProductionRecipeLayout.inputXForColumn(2);
    }

    static void draw(AttachmentBacking.Fill fill,Content content){
        ProductionRecipeLayout.slotFrame(fill,SIGNATURE_X,REQUIREMENT_Y,ProductionRecipeLayout.INPUT);
        for(var item:content.requirements()){
            ProductionRecipeLayout.slotFrame(fill,requirementX(item),REQUIREMENT_Y,ProductionRecipeLayout.ATTACHMENT);
        }
        ProductionRecipeLayout.slotFrame(fill,OUTPUT_X,OUTPUT_Y,ProductionRecipeLayout.OUTPUT);
        int attachments=MaterialJeiRows.attachments(content.route()).size();
        for(int i=0;i<attachments;i++)ProductionRecipeLayout.attachmentAccent(fill,ProductionRecipeLayout.attachmentX(i,attachments));
        content.bar().draw(fill);
    }

    static Component requirementTooltip(RouteRequirements.Item item){
        return MaterialRouteText.text("retained",MaterialRouteText.item(item.id()));
    }

    private static String format(long value){return NumberFormat.getIntegerInstance(Locale.ROOT).format(value);}
}
