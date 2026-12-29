package com.example.demo.provider;

import com.example.demo.enums.Channel;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;

@Component
public class ChannelRateLimiter {

    private static final int MAX_REQUESTS = 100;

    private static final long WINDOW_NANOS =
            60_000_000_000L;

    private final Map<Channel, Deque<Long>> requests =
            new EnumMap<>(Channel.class);

    public ChannelRateLimiter() {

        for (Channel channel : Channel.values()) {
            requests.put(channel, new ArrayDeque<>());
        }
    }

    public synchronized boolean tryAcquire(Channel channel) {

        long now = System.nanoTime();

        Deque<Long> timestamps = requests.get(channel);

        while (!timestamps.isEmpty()
                && now - timestamps.peekFirst()
                        >= WINDOW_NANOS) {

            timestamps.removeFirst();
        }

        if (timestamps.size() >= MAX_REQUESTS) {
            return false;
        }

        timestamps.addLast(now);

        return true;
    }
}
