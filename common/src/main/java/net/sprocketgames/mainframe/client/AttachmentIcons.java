package net.sprocketgames.mainframe.client;

import java.util.Collection;
import java.util.List;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

/** Left-to-right order shared by the machine, OS and recipe viewer. */
public final class AttachmentIcons {
    private static final List<Kind> FURNACE=List.of(Kind.CONNECTOR,Kind.THERMAL,Kind.REAGENT);
    private static final List<Kind> EXTRACTOR=List.of(Kind.CONNECTOR,Kind.RESONANCE,Kind.REAGENT);
    private static final List<Kind> SYNTHESIS=List.of(Kind.CONNECTOR,Kind.THERMAL,Kind.RESONANCE,
            Kind.COMPRESSION,Kind.FIELD,Kind.DIMENSIONAL);
    private static final List<Kind> BIO=List.of(Kind.CONNECTOR,Kind.COMPRESSION,Kind.FIELD);

    private AttachmentIcons(){}

    public static List<Kind> supported(String machine){
        return switch(machine){
            case "induction_furnace" -> FURNACE;
            case "mineral_extractor" -> EXTRACTOR;
            case "material_synthesiser" -> SYNTHESIS;
            case "bio_synthesiser" -> BIO;
            default -> List.of();
        };
    }

    // One module fits the rear socket directly. A connector is only required for multiple modules.
    public static List<String> required(String machine,Collection<String> modules){
        var order=supported(machine);
        boolean connector=modules.size()>1;
        return order.stream().filter(kind->kind==Kind.CONNECTOR?connector:modules.contains(kind.id))
                .map(kind->kind.id).toList();
    }
}
