package bench;

import com.eignex.util.collections.HeapCandidate;
import com.eignex.util.collections.HeapCandidate.Variant;
import com.eignex.util.collections.IndexedMaxHeap;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class IndexedMaxHeapBench {
    public enum Init { insert, insertOne, denseZero, denseOne, bulk, paged, weightedInsert, heapify }

    @State(Scope.Thread)
    public static class Build {
        @Param({"1024", "65536", "1048576"}) public int size;
        @Param public Init init;
        double[] priorities;

        @Setup public void setup() {
            if (init == Init.weightedInsert || init == Init.heapify) {
                priorities = new double[size];
                var random = new SplittableRandom(42);
                for (int i = 0; i < size; i++) priorities[i] = random.nextInt(16);
            }
        }
    }

    @Benchmark public Object initialize(Build b) {
        return switch (b.init) {
            case paged -> IndexedMaxHeap.Companion.fullWithZeroKeys(b.size);
            case denseZero -> IndexedMaxHeap.Companion.fullWithUniformKey(b.size, 0.0);
            case denseOne -> IndexedMaxHeap.Companion.fullWithUniformKey(b.size, 1.0);
            case insertOne -> {
                var h = new IndexedMaxHeap(b.size);
                for (int i = 0; i < b.size; i++) h.insert(i, 1.0);
                yield h;
            }
            case bulk, heapify -> HeapCandidate.bulk(b.size, b.priorities);
            case insert, weightedInsert -> {
                var h = new IndexedMaxHeap(b.size);
                for (int i = 0; i < b.size; i++) h.insert(i, b.priorities == null ? 0 : b.priorities[i]);
                yield h;
            }
        };
    }

    static final int CONFLICTS = 1024;
    static final int REASONS = 8;
    static final int BATCHES = 32;

    @State(Scope.Thread)
    public static class Trace {
        @Param({"1024", "65536", "1048576"}) public int size;
        // For stock, true selects fullWithZeroKeys, which chooses its storage by size.
        // The Java prototypes still force the requested storage at every size.
        @Param({"false", "true"}) public boolean paged;
        @Param public Variant variant;
        final int[] reasons = new int[BATCHES * CONFLICTS * REASONS];
        final int[] depth = new int[CONFLICTS];
        final int[] removed = new int[8];
        HeapCandidate heap;
        double increment;
        int batch;

        @Setup public void setup() {
            if (size < removed.length) throw new IllegalArgumentException("Need at least eight ids");
            var random = new SplittableRandom(42);
            for (int i = 0; i < depth.length; i++) depth[i] = 1 + random.nextInt(8);
            for (int i = 0; i < reasons.length; i++) {
                int limit = i % 4 == 0 ? size : Math.min(size, 256);
                reasons[i] = random.nextInt(limit);
            }
            restart();
        }

        void restart() {
            heap = variant.create(size, paged);
            increment = 1;
            batch = 0;
        }

        int nextOffset() {
            int offset = batch * CONFLICTS * REASONS;
            batch = (batch + 1) % BATCHES;
            return offset;
        }

        void decay() {
            increment /= 0.95;
            if (increment > 1e100) {
                heap.scale(1e-100);
                increment *= 1e-100;
            }
        }

        // VSIDS-style delayed unassign, including a bump while the failed decision is absent.
        // The skip case models the complete heap restored in pop order by the domain selectors.
        int replay(boolean delayed, int count) {
            int checksum = 0;
            int offset = nextOffset();
            for (int c = 0; c < count; c++) {
                int n = depth[c];
                for (int j = 0; j < n; j++) {
                    int id = heap.extractMax();
                    removed[j] = id;
                    checksum = 31 * checksum + id;
                }
                if (!delayed) for (int j = 0; j < n; j++) heap.restore(removed[j]);
                for (int j = 0; j < REASONS; j++) heap.bump(reasons[offset + c * REASONS + j], increment);
                if (delayed) {
                    heap.bump(removed[n - 1], increment);
                    for (int j = n - 1; j >= 0; j--) heap.restore(removed[j]);
                    decay();
                }
            }
            return checksum;
        }
    }

    @Benchmark @OperationsPerInvocation(CONFLICTS)
    public int vsids(Trace trace) { return trace.replay(true, CONFLICTS); }

    @Benchmark @OperationsPerInvocation(CONFLICTS)
    public int skipRestore(Trace trace) { return trace.replay(false, CONFLICTS); }

    /** Positive updates only, with the same changing activities as the conflict replay. */
    @Benchmark @OperationsPerInvocation(CONFLICTS * REASONS)
    public int bumps(Trace trace) {
        int offset = trace.nextOffset();
        for (int c = 0; c < CONFLICTS; c++) {
            for (int j = 0; j < REASONS; j++) trace.heap.bump(trace.reasons[offset++], trace.increment);
            trace.decay();
        }
        return trace.heap.peekMax();
    }

    /** Includes construction and page allocation. One score per short solve. */
    @Benchmark public int shortSolve(Trace trace) {
        trace.restart();
        return trace.replay(true, 64);
    }
}
