package net.sprocketgames.mainframe.platform;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.sprocketgames.mainframe.terminal.ConfigurationFloppy;

final class ComputerScreen extends AbstractContainerScreen<ComputerMenu> {
    private final Button[] controls = new Button[9];
    private Button saveRule;
    private net.sprocketgames.mainframe.client.PortPanel port;

    ComputerScreen(ComputerMenu menu, Inventory inv, Component title) { super(menu,inv,title,248,166); }
    private static Component label(String key) { return Component.translatable("gui.mainframe."+key); }

    @Override protected void init() {
        super.init();
        saveRule=addRenderableWidget(Button.builder(Component.translatable("gui.mainframe.save_rule"),
                b->minecraft.gameMode.handleInventoryButtonClick(menu.containerId,9)).bounds(leftPos+imageWidth-138,topPos+3,65,16).build());
        saveRule.visible=false;
        control(0,8,38,112);
        control(2,8,60,112);
        control(1,128,38,112);
        control(3,8,104,85);
        control(4,98,104,21);
        control(5,120,104,21);
        control(7,169,104,21);
        control(8,191,104,21);
        control(6,166,137,74);
        port = new net.sprocketgames.mainframe.client.PortPanel(menu.portData,leftPos,topPos,imageWidth,
                this::addRenderableWidget,id -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id));
        labels();
    }
    private void control(int action,int x,int y,int w) {
        controls[action] = addRenderableWidget(Button.builder(Component.empty(),button -> {
            if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,action);
        }).bounds(leftPos+x,topPos+y,w,19).build());
    }
    private Component endpoint(String name,int index,int count) {
        return label(name).copy().append(" ").append(index == 0 ? label("choose") : Component.literal(index+"/"+count));
    }
    private void labels() {
        port.update();
        for (var control : controls) control.visible=!port.open();
        var disk=ConfigurationFloppy.held(minecraft.player);
        saveRule.visible=!port.open() && !disk.isEmpty();
        saveRule.active=saveRule.visible && !ConfigurationFloppy.occupied(disk);
        controls[0].setMessage(endpoint("sensor",menu.data.get(0),menu.data.get(9)));
        controls[1].setMessage(endpoint("actuator",menu.data.get(1),menu.data.get(10)));
        controls[2].setMessage(label("input."+menu.data.get(2)));
        controls[3].setMessage(label("comparison."+menu.data.get(3)));
        controls[4].setMessage(Component.literal("-"));
        controls[5].setMessage(Component.literal("+"));
        controls[6].setMessage(label(menu.data.get(6)==1 ? "enabled":"disabled"));
        controls[7].setMessage(Component.literal("-"));
        controls[8].setMessage(Component.literal("+"));
        controls[6].active = menu.data.get(6)==1 || menu.data.get(0)>0 && menu.data.get(1)>0;
    }
    @Override protected void containerTick() { super.containerTick(); labels(); }
    @Override public void extractContents(GuiGraphicsExtractor g,int mx,int my,float tick) {
        int x=leftPos,y=topPos;
        g.fill(x,y,x+imageWidth,y+imageHeight,0xff182323);
        g.fill(x+1,y+1,x+imageWidth-1,y+23,0xff294342);
        if(port.open()) { super.extractContents(g,mx,my,tick); return; }
        g.fill(x+5,y+33,x+123,y+81,0xff304544);
        g.fill(x+125,y+33,x+243,y+81,0xff304544);
        g.fill(x+119,y+46,x+130,y+48,0xffa4dbcc);
        g.fill(x+5,y+83,x+243,y+128,0xff2b393b);
        super.extractContents(g,mx,my,tick);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g,int mx,int my) {
        g.text(font,title,8,8,0xffeff5ec,false);
        if (port.open()) { port.labels((label,x,y) -> g.text(font,label,x,y,0xffeff5ec,false)); return; }
        g.text(font,label("editor"),8,25,0xffafcebf,false);
        g.text(font,Component.translatable("gui.mainframe.charge",menu.data.get(11)&65535),129,25,0xffafcebf,false);
        g.text(font,label("reading").copy().append(" ").append(menu.data.get(7)<0 ? label("unavailable") : Component.literal(""+menu.data.get(7))),129,65,0xffeff5ec,false);
        g.text(font,label("threshold").copy().append(" "+menu.data.get(4)),8,91,0xffeff5ec,false);
        g.text(font,label("hysteresis").copy().append(" "+menu.data.get(5)),148,91,0xffeff5ec,false);
        g.text(font,label("status."+menu.data.get(8)),8,142,0xfff0d4a4,false);
    }
}
