package com.ledgerbridge.web;

import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class WindowBudgetTest {
    static final class MutableClock extends Clock {
        Instant now=Instant.EPOCH;
        @Override public ZoneId getZone(){return ZoneOffset.UTC;}
        @Override public Clock withZone(ZoneId zone){return this;}
        @Override public Instant instant(){return now;}
    }
    @Test void boundedWindowRecoversAfterExpiry(){
        var clock=new MutableClock();var budget=new WindowBudget(clock,Duration.ofSeconds(60),2);
        assertThat(budget.take()).isTrue();assertThat(budget.take()).isTrue();
        assertThat(budget.take()).isFalse();
        clock.now=clock.now.plusSeconds(59);assertThat(budget.take()).isFalse();
        clock.now=clock.now.plusSeconds(1);assertThat(budget.take()).isTrue();
    }
    @Test void concurrentBudgetDoesNotOverAdmit() throws Exception {
        var budget=new WindowBudget(Clock.systemUTC(),Duration.ofMinutes(1),7);
        var count=new AtomicInteger();
        try(var pool=Executors.newFixedThreadPool(12)){
            var tasks=new java.util.ArrayList<Future<?>>();
            for(int i=0;i<50;i++)tasks.add(pool.submit(()->{if(budget.take())count.incrementAndGet();}));
            for(var task:tasks)task.get(10,TimeUnit.SECONDS);
        }
        assertThat(count.get()).isEqualTo(7);
    }
}
