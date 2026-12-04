package net.sprocketgames.mainframe;

import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.sprocketgames.mainframe.terminal.ConfigurationFloppy;

final class ComputerScreen extends AbstractContainerScreen<ComputerMenu> {
    private static final int INK = 0xffeef3ec, MUTED = 0xffadbdb8, TEAL = 0xff71d8b6;
    private final Button[] controls = new Button[9];
    private Button saveRule;
    private net.sprocketgames.mainframe.client.PortPanel port;
    ComputerScreen(ComputerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 292;
        imageHeight = 170;
    }
    private Component key(String sub) { return Component.translatable("gui.mainframe." + sub); }
    private int value(int index) { return menu.data.get(index); }

    private Component endpoint(int index) {
        if (value(index) == 0) return key("choose");
        return Component.literal(String.format("%+d  %+d  %+d", value(index+1), value(index+2), value(index+3)));
    }
    private void button(int id, int x, int y, int width, Supplier<Component> label) {
        var button = Button.builder(label.get(), b -> {
            if (minecraft != null && minecraft.gameMode != null)
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }).bounds(leftPos+x, topPos+y, width, 18).build();
        controls[id] = addRenderableWidget(button);
    }
    @Override protected void init() {
        super.init();
        saveRule=addRenderableWidget(Button.builder(Component.translatable("gui.mainframe.save_rule"),
                b->minecraft.gameMode.handleInventoryButtonClick(menu.containerId,9)).bounds(leftPos+imageWidth-138,topPos+3,65,16).build());
        saveRule.visible=false;
        button(0, 10, 46, 85, () -> endpoint(8));
        button(2, 10, 67, 85, () -> key("input."+value(0)));
        button(3, 106, 46, 81, () -> key("comparison."+value(1)));
        button(4, 106, 67, 20, () -> Component.literal("-"));
        button(5, 167, 67, 20, () -> Component.literal("+"));
        button(7, 106, 103, 20, () -> Component.literal("-"));
        button(8, 167, 103, 20, () -> Component.literal("+"));
        button(1, 198, 46, 84, () -> endpoint(12));
        button(6, 198, 103, 84, () -> key(value(4) == 1 ? "enabled" : "disabled"));
        port = new net.sprocketgames.mainframe.client.PortPanel(menu.portData,leftPos,topPos,imageWidth,
                this::addRenderableWidget,id -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id),MachineMeasurements::chemicalName);
    }

    @Override protected void containerTick() {
        super.containerTick();
        port.update();
        for (var control : controls) control.visible=!port.open();
        var disk=ConfigurationFloppy.held(minecraft.player);
        saveRule.visible=!port.open() && !disk.isEmpty();
        saveRule.active=saveRule.visible && !ConfigurationFloppy.occupied(disk);
        controls[0].setMessage(endpoint(8)); controls[1].setMessage(endpoint(12));
        controls[2].setMessage(key("input."+value(0)));
        controls[3].setMessage(key("comparison."+value(1)));
        controls[6].setMessage(key(value(4) == 1 ? "enabled" : "disabled"));
        controls[0].active = value(16) > 0; controls[1].active = value(17) > 0;
        controls[6].active = value(4) == 1 || value(8) != 0 && value(12) != 0;
    }
    @Override protected void renderBg(GuiGraphics g, float delta, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x+292, y+170, 0xff858d87);
        g.fill(x+2, y+2, x+290, y+168, 0xff17231f);
        g.fill(x+2, y+2, x+290, y+24, 0xff293e35);
        if (port.open()) return;
        g.fill(x+6, y+29, x+99, y+127, 0xff25332f);
        g.fill(x+102, y+29, x+191, y+127, 0xff25332f);
        g.fill(x+194, y+29, x+286, y+127, 0xff25332f);
        g.fill(x+95,y+54,x+106,y+56,TEAL);
        g.fill(x+187,y+54,x+198,y+56,TEAL);
    }
    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font,title,9,8,INK,false);
        if (port.open()) { port.labels((label,x,y) -> g.drawString(font,label,x,y,INK,false)); return; }
        if (!menu.portData.available()) g.drawString(font,key("editor"),imageWidth-9-font.width(key("editor")),8,TEAL,false);
        g.drawString(font,key("sensor"),11,33,MUTED,false);
        g.drawString(font,key("comparison"),106,33,MUTED,false);
        g.drawString(font,key("actuator"),198,33,MUTED,false);
        g.drawCenteredString(font,String.valueOf(value(2)),146,72,INK);
        g.drawString(font,key("band"),106,91,MUTED,false);
        g.drawCenteredString(font,String.valueOf(value(3)),146,108,INK);
        int live = (value(7) << 16) | (value(6) & 65535);
        g.drawString(font,key("live"),11,94,MUTED,false);
        g.drawString(font,live < 0 ? key("unavailable") : Component.literal(Integer.toString(live)),11,108,INK,false);
        g.drawString(font,key("status."+value(5)),11,143,value(5) == 1 ? TEAL : INK,false);
        var energy=Component.translatable("gui.mainframe.charge",value(18)&65535);
        g.drawString(font,energy,imageWidth-10-font.width(energy),143,MUTED,false);
    }
}
