package net.sprocketgames.mainframe.hardware;

public interface EnergyInput {
    boolean online();
    int stored();
    int capacity();
    int receive(int amount,boolean simulate);
}
