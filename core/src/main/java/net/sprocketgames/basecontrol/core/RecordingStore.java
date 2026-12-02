package net.sprocketgames.basecontrol.core;

import java.util.List;
import java.util.Map;
import net.sprocketgames.basecontrol.core.HistoryLog.Channel;
import net.sprocketgames.basecontrol.core.HistoryLog.Point;

/** Recording operations shared by a single archive and a connected pool. */
public interface RecordingStore {
    int count();
    Map<Channel,Integer> schedules();
    int interval(Channel channel);
    boolean configure(Channel channel,int ticks);
    Channel next(long now,int capacity);
    void record(Channel channel,StarterRule.Reading reading,long now,int capacity);
    List<Point> recent(Channel channel,int limit,int capacity);
    StarterRule.Reading trend(Channel channel,int ticks,long now,int capacity);
}
