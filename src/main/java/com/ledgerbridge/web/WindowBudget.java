package com.ledgerbridge.web;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;

/** Bounded, process-wide sliding window. No client-controlled key or unbounded map. */
public final class WindowBudget {
    private final Clock clock;
    private final long windowMillis;
    private final int limit;
    private final ArrayDeque<Long> accepted=new ArrayDeque<>();
    public WindowBudget(Clock clock,Duration window,int limit) {
        if(window.isNegative()||window.isZero()||limit<1) throw new IllegalArgumentException("Invalid rate budget");
        this.clock=clock;this.windowMillis=window.toMillis();this.limit=limit;
    }
    public synchronized boolean take() {
        long now=clock.millis();
        while(!accepted.isEmpty()&&accepted.peekFirst()<=now-windowMillis) accepted.removeFirst();
        if(accepted.size()>=limit) return false;
        accepted.addLast(now);return true;
    }
}
