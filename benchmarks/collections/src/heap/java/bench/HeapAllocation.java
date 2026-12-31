package bench;

import com.eignex.util.collections.HeapCandidate.Variant;
import java.lang.management.ManagementFactory;
import java.util.Arrays;

import static bench.IndexedMaxHeapBench.CONFLICTS;

/** Cumulative bytes allocated on the replay thread, independent of wall-clock speed. */
public final class HeapAllocation {
    private static final com.sun.management.ThreadMXBean COUNTER =
            ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
    private static volatile int checksum;

    private static long measure(IndexedMaxHeapBench.Trace trace, int events) {
        long before = COUNTER.getCurrentThreadAllocatedBytes();
        trace.restart();
        for (int left = events; left > 0; left -= CONFLICTS) {
            checksum += trace.replay(true, Math.min(left, CONFLICTS));
        }
        return COUNTER.getCurrentThreadAllocatedBytes() - before;
    }

    public static void main(String[] args) {
        if (COUNTER == null || !COUNTER.isThreadAllocatedMemoryEnabled()) {
            throw new IllegalStateException("Requires JVM thread allocation counters");
        }
        System.out.println("ids zero_factory events allocated_bytes");
        for (int size : new int[]{1024, 42000, 65536, 65537, 1048576}) {
            for (boolean zeroFactory : new boolean[]{false, true}) {
                var trace = new IndexedMaxHeapBench.Trace();
                trace.variant = Variant.stock;
                trace.size = size;
                trace.paged = zeroFactory;
                trace.setup();
                for (int events : new int[]{0, 1, 16, 64, 256, 1024, 4096, 16384}) {
                    long[] bytes = new long[3];
                    for (int i = 0; i < bytes.length; i++) bytes[i] = measure(trace, events);
                    Arrays.sort(bytes);
                    System.out.printf("%d %s %d %d%n", size, zeroFactory, events, bytes[1]);
                }
            }
        }
    }
}
