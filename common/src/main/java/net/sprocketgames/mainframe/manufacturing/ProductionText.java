package net.sprocketgames.mainframe.manufacturing;

import java.util.Locale;
import net.minecraft.network.chat.Component;

/** Display text for the production states carried by desktop and inspection snapshots. */
public final class ProductionText {
    private ProductionText() {}

    public static String state(String state) {
        if (state.startsWith("Requires ") && state.endsWith(" MIPS"))
            return MaterialRouteText.text("requires_mips", state.substring(9,state.length()-5)).getString();
        if (state.equals("No recipes"))
            return Component.translatable("mainframe.station.production.machine_status.no_recipes").getString();
        if (state.equals("Waiting"))
            return Component.translatable("mainframe.station.production.waiting").getString();
        String key = "mainframe.work." + state.toLowerCase(Locale.ROOT).replace(' ', '_');
        return Component.translatableWithFallback(key, state).getString();
    }

    public static String synthesisStatusLabel(String status){
        if(status.startsWith("Requires ") && status.endsWith(" MIPS"))
            return state(status);
        String key=switch(status){
            case "cpu_power","gpu_power" -> "no_power";
            case "output_full" -> "output_full";
            case "batch_complete" -> "complete";
            case "reagent" -> "no_reagent";
            case "access" -> "no_access";
            case "setup","invalid_setup","attachments" -> "setup";
            case "calibration" -> "calibration";
            case "no_host" -> "no_host";
            case "ram" -> "no_ram";
            case "cpu" -> "cpu_busy";
            case "blocked","gpu_blocked" -> "blocked";
            case "no_storage" -> "no_platter";
            case "gpu_turn","gpu_granted" -> "gpu_busy";
            case "gpu_card" -> "no_card";
            case "gpu_processor" -> "no_processor";
            case "gpu_thermal" -> "cooling";
            default -> status;
        };
        return Component.translatableWithFallback("mainframe.station.production.short."+key,Component.translatable("mainframe.station.production.synthesis."+status).getString()).getString();
    }
    public static String miningState(String state, String memory) {
        if (state.endsWith(" of free VRAM on one card"))
            return Component.translatable("mainframe.work.free_vram", memory).getString();
        if (state.endsWith(" VRAM on one card"))
            return Component.translatable("mainframe.work.card_vram", memory).getString();
        return state(state);
    }

    public static Component host(String host) {
        return switch (host) {
            case "MainFrame" -> Component.translatable("itemGroup.mainframe");
            case "Basic Computer" -> Component.translatable("block.mainframe.basic_computer");
            case "Disconnected" -> Component.translatable("mainframe.work.disconnected");
            default -> Component.literal(host);
        };
    }

    public static void inspection(String host,int jobs,int working,boolean full,java.util.function.Consumer<Component> line){
        if(full)line.accept(Component.translatable("mainframe.jade.full").withColor(0xffc774));
        line.accept(host(host));
        if(!full && !host.equals("Disconnected"))line.accept(working>0?Component.translatable("mainframe.jade.active_jobs",working)
                :Component.translatable(jobs==0?"mainframe.work.no_recipes":"mainframe.work.idle"));
    }
}
