package net.sprocketgames.mainframe.hardware;

import java.util.List;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteText;

/** Physical requirements shown separately from installed machine attachments. */
public final class RouteRequirements {
    private RouteRequirements(){}

    public record Item(String id) {}

    public static List<Item> items(MaterialRouteView.Setup setup){
        return setup.calibration().equals("none")?List.of():
                List.of(new Item(MaterialRouteText.calibrationItem(setup.calibration())));
    }
}
