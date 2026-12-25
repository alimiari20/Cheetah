package model;

import java.util.List;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static model.PlayerQueue.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class PlayerQueueTest {
    private final PlayerQueue queue = new PlayerQueue();

    @ParameterizedTest @NullAndEmptySource
    @ValueSource(strings={"  ","\t","\u200b","\u00a0","1234567890123456789012345","Ann\nBob"})
    void invalid(String name){
        assertEquals(INVALID,queue.add(name,List.of()));
        assertTrue(queue.snapshot().isEmpty());
    }

    @Test void boundariesAndDuplicateNames(){
        assertEquals(ADDED,queue.add("1".repeat(24),List.of()));
        assertEquals(ADDED,queue.add(" נועה ",List.of()));
        assertEquals(DUPLICATE,queue.add("נועה",List.of()));
        assertEquals(DUPLICATE,queue.add(" lana ",List.of("Lana")));
        assertThrows(UnsupportedOperationException.class,()->queue.snapshot().clear());
    }

    @Test void cancellationReorderAndCommit(){
        for(var name:List.of("Lana","Dana","Noa")) assertEquals(ADDED,queue.add(name,List.of()));
        assertFalse(queue.move("Lana",-1));
        assertFalse(queue.move("Noa",1));
        assertFalse(queue.move("Lana",2));
        assertFalse(queue.move("Unknown",1));
        assertTrue(queue.move("Noa",-1));
        assertEquals(List.of("Lana","Noa","Dana"),queue.snapshot());
        var proposed = List.of("NOA","Lana");
        assertEquals(List.of("Lana","Noa"),queue.joining(proposed));
        assertEquals(3,queue.snapshot().size());
        queue.started(proposed);
        queue.started(proposed);
        assertEquals(List.of("Dana"),queue.snapshot());
        assertTrue(queue.remove("Dana"));
        assertFalse(queue.remove("Dana"));
    }

    @Test void concurrentRegistration() throws Exception {
        var threads=Executors.newFixedThreadPool(4);
        try {
            var start=new CountDownLatch(1);
            var jobs=new java.util.ArrayList<Future<PlayerQueue.Result>>();
            for(int i=0;i<12;i++)jobs.add(threads.submit(()->{
                start.await();
                return queue.add("Lana",List.of());
            }));
            start.countDown();
            int added=0;
            for(var job:jobs)if(job.get(3,TimeUnit.SECONDS)==ADDED)added++;
            assertEquals(1,added);
            assertEquals(List.of("Lana"),queue.snapshot());
        } finally {threads.shutdownNow();}
    }
}
