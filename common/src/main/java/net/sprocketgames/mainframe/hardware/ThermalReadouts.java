package net.sprocketgames.mainframe.hardware;

import java.util.List;
import java.util.Locale;

/** Common values and units for the BIOS and Hardware temperature readouts. */
public final class ThermalReadouts {
    private ThermalReadouts() {}

    public record Field(String key, String value, boolean thermalSeverity) {}

    public static List<Field> assembly(double average, double hottest, long throttling, double generated, double passive) {
        return List.of(
                new Field("average",temperature(average),false),
                new Field("hottest",temperature(hottest),true),
                new Field("throttling",throttling+"%",true),
                new Field("generated",heat(generated),false),
                new Field("passive",heat(passive),false));
    }

    public static String temperature(double value) { return measure(value,"°C"); }
    public static String heat(double value) { return measure(value,"HU/t"); }

    private static String measure(double value,String unit) {
        return Double.isFinite(value)?String.format(Locale.ROOT,"%.1f %s",value,unit):"·";
    }
}
