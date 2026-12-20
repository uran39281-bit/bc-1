package com.blackice.bc1;

import java.util.ArrayDeque;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TracePressurePolicyTest {
    private static final class Item implements TracePressurePolicy.Item {
        final long sequence;final boolean sample;final int count;
        Item(long sequence,boolean sample){this(sequence,sample,1);}
        Item(long sequence,boolean sample,int count){this.sequence=sequence;this.sample=sample;this.count=count;}
        public boolean optionalSample(){return sample;}
        public long traceSequence(){return sequence;}
    }

    @Test public void pressureCompactsOnlyOptionalRunsAndPreservesCommandOrder(){
        ArrayDeque<Item> queue=new ArrayDeque<>();
        for(int i=1;i<=600;i++)queue.addLast(new Item(i,true));
        queue.addLast(new Item(601,false));
        for(int i=602;i<=1201;i++)queue.addLast(new Item(i,true));
        int removed=TracePressurePolicy.compactForCommand(queue,(first,last,count)->new Item(first,false,count));
        assertEquals(1200,removed);assertEquals(3,queue.size());
        Item first=queue.removeFirst(),command=queue.removeFirst(),last=queue.removeFirst();
        assertEquals(1,first.sequence);assertEquals(600,first.count);
        assertEquals(601,command.sequence);assertEquals(1,command.count);
        assertEquals(602,last.sequence);assertEquals(600,last.count);
    }

    @Test public void ordinaryBacklogIsRetainedWithoutInventingAGap(){
        ArrayDeque<Item> queue=new ArrayDeque<>();
        for(int i=1;i<=TracePressurePolicy.COMMAND_BACKLOG;i++)queue.addLast(new Item(i,true));
        assertEquals(0,TracePressurePolicy.compactForCommand(queue,(first,last,count)->new Item(first,false,count)));
        assertEquals(TracePressurePolicy.COMMAND_BACKLOG,queue.size());
    }
}
