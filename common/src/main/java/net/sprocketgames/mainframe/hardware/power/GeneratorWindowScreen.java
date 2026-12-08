package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import net.sprocketgames.mainframe.client.ScreenFrame;
import java.util.Locale;

public abstract class GeneratorWindowScreen extends Screen {
    public interface Surface extends ScreenFrame.Surface,DesktopChrome.Surface {void sprite(String id,int x,int y,int w,int h);void item(int x,int y);void clip(int x,int y,int w,int h);void unclip();}
    protected GeneratorWindow.View data;
    private int left,top;
    private boolean openingHelp;
    private Button close,helpButton;
    protected GeneratorWindowScreen(GeneratorWindow.View data){super(Component.translatable("block.mainframe.thermoelectric_generator"));this.data=data;}
    public static void receive(GeneratorWindow.View view){
        var mc=Minecraft.getInstance(); if(mc.level==null)return;
        if(view.action()==0)mc.setScreen(new NativeGeneratorWindowScreen(view));
        else {
            var current=mc.screen instanceof GeneratorWindowScreen?mc.screen:net.sprocketgames.mainframe.terminal.StationClient.contextHelpParent();
            if(current instanceof GeneratorWindowScreen screen && screen.data.pos().equals(view.pos())){
                if(view.action()==2){if(mc.screen==screen)screen.onClose();else mc.setScreen(null);}
                else screen.data=view;
            }
        }
    }
    @Override protected void init(){left=(width-250)/2;top=(height-180)/2;
        helpButton=addWidget(Button.builder(Component.translatable("mainframe.station.help"),b->openHelp()).bounds(left+250-DesktopChrome.HELP_FROM_RIGHT,top+DesktopChrome.TITLE_CONTROL_Y,DesktopChrome.TITLE_CONTROL_WIDTH,DesktopChrome.TITLE_CONTROL_HEIGHT).build());
        close=addWidget(Button.builder(Component.translatable("gui.mainframe.peripheral.close"),b->onClose())
                .bounds(left+250-DesktopChrome.CLOSE_FROM_RIGHT,top+DesktopChrome.TITLE_CONTROL_Y,
                        DesktopChrome.TITLE_CONTROL_WIDTH,DesktopChrome.TITLE_CONTROL_HEIGHT).build());
    }
    @Override public boolean isPauseScreen(){return false;}
    private void openHelp(){
        openingHelp=true;
        try {
            net.sprocketgames.mainframe.terminal.StationClient.openContextHelp(this,"power_generation");
        } finally {
            openingHelp=false;
        }
    }
    @Override public void removed(){if(!openingHelp)unsubscribe();super.removed();}
    protected abstract void unsubscribe();
    private static String dec(double d){return String.format(Locale.ROOT,"%.1f",d);}
    private void line(Surface s,String key,String value,int y,int color){s.text(Component.translatable("mainframe.generator.window."+key).getString(),left+9,top+y,ScreenFrame.TEXT);s.text(value,left+241-font.width(value),top+y,color);}
    protected void draw(Surface s,int mx,int my){
        DesktopChrome.window(s,left,top,250,180,ScreenFrame.PANEL,ScreenFrame.TITLE,ScreenFrame.ACCENT);
        s.item(left+4,top+2);
        s.text(title.getString(),left+24,top+6,ScreenFrame.TEXT);
        for(Button b:new Button[]{helpButton,close}){
            boolean hot=b.isMouseOver(mx,my) || b.isFocused();
            DesktopChrome.iconButton(s,b==close?"close":"help_button",b.getX(),b.getY(),b.getWidth(),b.getHeight(),hot,b.isMouseOver(mx,my) && Minecraft.getInstance().mouseHandler.isLeftPressed(),0xff34474a,ScreenFrame.TITLE);
        }
        s.text(GeneratorDiagnostics.status(data.status()).getVisualOrderText(),left+9,top+26,ScreenFrame.MUTED);
        s.text(Component.translatable("mainframe.generator.window.power").getString(),left+9,top+41,ScreenFrame.ACCENT);
        line(s,"capacity",dec(data.capacity())+" FE/t",53,ScreenFrame.TEXT);line(s,"generation",data.generation()+" FE/t",65,ScreenFrame.TEXT);line(s,"output",data.output()+" FE/t",77,ScreenFrame.TEXT);
        line(s,"reserve",data.reserve()+" / "+data.maximum()+" FE",91,ScreenFrame.TEXT);DesktopChrome.progress(s,left+9,top+103,232,5,data.reserve()/(double)Math.max(1,data.maximum()),ScreenFrame.ACCENT);
        s.rect(left+9,top+114,232,1,ScreenFrame.LINE);s.text(Component.translatable("mainframe.generator.window.thermal").getString(),left+9,top+120,ScreenFrame.ACCENT);
        line(s,"hot",dec(data.hot())+" °C",133,0xffd8ac88);line(s,"cold",dec(data.cold())+" °C",145,0xffa5cbc9);line(s,"difference",dec(data.hot()-data.cold())+" °C",157,ScreenFrame.TEXT);
    }
}
