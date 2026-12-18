package net.sprocketgames.mainframe.manufacturing;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.hardware.MaterialRouteView;

/** Shared route descriptions for the desktop and JEI. */
public final class MaterialRouteText {
    private MaterialRouteText(){}

    public static Component text(String key,Object... args){
        return Component.translatable("mainframe.routes."+key,args);
    }

    public static Component item(String id){
        var stack=ProductionCatalogue.stack(id,1);
        return stack.isEmpty()?Component.translatable("mainframe.resource.unavailable"):stack.getHoverName();
    }

    public static Component family(String id){
        return MaterialRouteSync.view().families().stream().filter(entry->entry.id().equals(id))
                .findFirst().<Component>map(entry->Component.literal(entry.name())).orElseGet(()->Component.translatable("mainframe.resource.unavailable"));
    }

    public static Component name(MaterialRouteView.Route route){return item(route.output());}
    public static Component calibration(String key){return text("calibration."+key);}
    public static String calibrationItem(String key){return key.equals("nether")?"minecraft:nether_star":"minecraft:dragon_breath";}
    private static String number(long n){return java.text.NumberFormat.getIntegerInstance().format(n);}

    public static Component requirement(MaterialRouteView.Requirement requirement){
        if(requirement.type().equals("concealed"))return text("undiscovered");
        if(!requirement.text().isEmpty() && net.minecraft.locale.Language.getInstance().has(requirement.text()))
            return Component.translatable(requirement.text());
        if(requirement.type().equals("processing")){
            var machines=join(requirement.machines().stream().map(MaterialRouteText::item).toList());
            var inputs=join(requirement.inputs().stream().map(id->id.startsWith("#")
                    ?text("tag",id.substring(1)):item(id)).toList());
            return text("process",number(requirement.required()),inputs,machines);
        }
        if(requirement.type().equals("item_acquisition")){
            if(requirement.inputs().size()==1){
                String key=switch(requirement.inputs().getFirst()){
                    case "minecraft:amethyst_shard" -> "obtain_amethyst";
                    case "minecraft:prismarine_shard" -> "obtain_prismarine_shard";
                    case "minecraft:prismarine_crystals" -> "obtain_prismarine_crystals";
                    default -> "";
                };
                if(!key.isEmpty())return text(key);
            }
            return text("obtain_item",join(requirement.inputs().stream().map(id->id.startsWith("#")
                    ?text("tag",id.substring(1)):item(id)).toList()));
        }
        if(requirement.type().equals("advancement"))return switch(requirement.advancement()){
            case "minecraft:nether/root" -> text("enter_nether");
            case "minecraft:end/root" -> text("enter_end");
            case "minecraft:nether/obtain_ancient_debris" -> text("ancient_debris");
            case "minecraft:nether/obtain_crying_obsidian" -> text("crying_obsidian");
            default -> text("complete_advancement",requirement.advancement());
        };
        return Component.empty();
    }

    private static Component join(List<Component> values){
        var line=Component.empty();
        for(var value:values){
            if(!line.getSiblings().isEmpty())line.append(", ");
            line.append(value);
        }
        return line;
    }

    private static Component heading(String key,int accent){
        return text(key).copy().withStyle(style->style.withColor(accent));
    }

    public static List<Component> tooltip(MaterialRouteView.Route route,Component family){
        return tooltip(route,family,0x8bcbbb);
    }

    public static List<Component> mystery(String hint){
        var title=text("undiscovered");
        if(hint.isBlank())return List.of(title);
        // An untranslated key can itself contain the name of the material.
        if(hint.matches("[a-z0-9_:-]+[.][a-z0-9_.:/-]+"))
            return net.minecraft.locale.Language.getInstance().has(hint)?List.of(title,Component.translatable(hint)):List.of(title);
        return List.of(title,Component.literal(hint));
    }

    public static List<Component> tooltip(MaterialRouteView.Route route,Component family,int accent){
        if(route.mystery())return mystery(route.hint());
        var lines=new ArrayList<Component>();
        lines.add(name(route).copy().withStyle(ChatFormatting.BOLD));
        var familyLine=family.copy().withStyle(ChatFormatting.GRAY);
        lines.add(familyLine);
        if(!route.unlocked()){
            familyLine.append(" · ").append(text("locked").copy().withStyle(ChatFormatting.GOLD));
            lines.add(Component.empty());
            lines.add(heading("unlock_requirement",accent));
            lines.add(requirement(route.requirement()).copy().withStyle(ChatFormatting.GOLD));
            if(route.requirement().type().equals("processing")){
                int required=route.requirement().required();
                lines.add(text("processed",number(route.processed()),number(required)).copy().withStyle(ChatFormatting.GRAY));
                int filled=(int)(10L*Math.min(required,route.processed())/required);
                lines.add(Component.literal("━".repeat(filled)).withStyle(ChatFormatting.GOLD)
                        .append(Component.literal("━".repeat(10-filled)).withStyle(ChatFormatting.DARK_GRAY)));
            }
        }
        lines.add(Component.empty());
        lines.add(heading("synthesis_heading",accent));
        lines.add(familyCost(route.signatures(),family));
        lines.add(text("work",number(route.totalCpuWork()),number(route.gpuWork())));
        if(route.minMips()>0)lines.add(text("min_mips",number(route.minMips())));
        lines.add(produces(route.yield()));
        if(!route.setup().attachments().isEmpty()){
            lines.add(Component.empty());
            lines.addAll(setup(route.setup(),accent));
        }
        return List.copyOf(lines);
    }

    public static Component familyCost(int quantity,Component family){
        return text(quantity==1?"cost_one":"family_cost",number(quantity),family);
    }

    public static List<Component> setup(MaterialRouteView.Setup setup,int accent){
        if(setup.attachments().isEmpty())return List.of(heading("no_attachments",accent));
        var lines=new ArrayList<Component>();
        lines.add(heading("attachments",accent));
        for(String id:setup.attachments())lines.add(item("mainframe:"+id));
        boolean field=setup.attachments().contains("field_modulator");
        String dimension=setup.calibration();
        if(field || !dimension.equals("none")){
            lines.add(Component.empty());
            lines.add(heading("operating",accent));
            if(field)lines.add(text("field_power"));
            if(!dimension.equals("none")){
                lines.add(text("retained",item(calibrationItem(dimension))));
            }
        }
        return List.copyOf(lines);
    }

    public static Component produces(int amount){
        return text("physical_yield",number(amount));
    }
}
