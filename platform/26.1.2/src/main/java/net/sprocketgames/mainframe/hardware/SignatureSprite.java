package net.sprocketgames.mainframe.hardware;

public final class SignatureSprite {
    private SignatureSprite(){}
    public static boolean exists(String path){
        return net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(MiningPlatform.id(path)).isPresent();
    }
}
