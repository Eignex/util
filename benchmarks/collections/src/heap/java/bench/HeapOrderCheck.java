package bench;

import com.eignex.util.collections.HeapCandidate;
import com.eignex.util.collections.HeapCandidate.Variant;
import com.eignex.util.collections.IndexedMaxHeap;
import java.util.Arrays;

import static bench.IndexedMaxHeapBench.CONFLICTS;

/** Run outside JMH. Check every extraction against live scores, then compare exact ids. */
public final class HeapOrderCheck extends HeapCandidate {
    private static final int SIZE = 521; // Two page boundaries and a short last page.
    private static final int BATCHES = 5; // Cross the VSIDS rescale threshold.
    private final HeapCandidate heap;
    private final boolean[] absent = new boolean[SIZE];
    private final double[] scores = new double[SIZE];
    private final int[] ids = new int[BATCHES * CONFLICTS * 8 + SIZE];
    private int count;

    private HeapOrderCheck(HeapCandidate heap) { this.heap = heap; }

    public int extractMax() {
        int id = heap.extractMax();
        if (id < 0 || absent[id]) throw new AssertionError("Invalid extraction " + id);
        for (int i = 0; i < SIZE; i++) {
            if (!absent[i] && scores[i] > scores[id]) throw new AssertionError("Missed maximum");
        }
        absent[id] = true;
        ids[count++] = id;
        return id;
    }

    public void restore(int id) {
        heap.restore(id);
        absent[id] = false;
    }

    public void bump(int id, double delta) {
        heap.bump(id, delta);
        scores[id] += delta;
        if (heap.keyOf(id) != scores[id]) throw new AssertionError("Wrong cached key");
    }

    public void scale(double factor) {
        heap.scale(factor);
        for (int i = 0; i < SIZE; i++) scores[i] *= factor;
    }

    public double keyOf(int id) { return heap.keyOf(id); }
    public int peekMax() { return heap.peekMax(); }

    private static int[] run(Variant variant, boolean paged, boolean delayed) {
        var trace = new IndexedMaxHeapBench.Trace();
        trace.size = SIZE;
        trace.paged = paged;
        trace.variant = variant;
        trace.setup();
        var check = new HeapOrderCheck(trace.heap);
        trace.heap = check;
        for (int i = 0; i < BATCHES; i++) trace.replay(delayed, CONFLICTS);
        for (int i = 0; i < SIZE; i++) check.extractMax();
        if (check.heap.extractMax() != -1) throw new AssertionError("Expected empty heap");
        return Arrays.copyOf(check.ids, check.count);
    }

    private static void requireSame(int[] expected, int[] actual) {
        int index = Arrays.mismatch(expected, actual);
        if (index >= 0) throw new AssertionError("Extraction mismatch at " + index);
    }

    public static void main(String[] args) {
        for (boolean delayed : new boolean[]{true, false}) {
            int[] reference = run(Variant.stock, false, delayed);
            for (Variant variant : Variant.values()) {
                int[] order = run(variant, false, delayed);
                requireSame(order, run(variant, true, delayed));
                int index = Arrays.mismatch(reference, order);
                if (variant != Variant.four && variant != Variant.eight) requireSame(reference, order);
                System.out.printf("%s %-8s %,d extractions, first difference from stock: %d%n",
                        delayed ? "vsids" : "skip ", variant, order.length, index);
            }
        }

        for (Variant variant : Variant.values()) {
            var h = variant.create(4, false);
            h.bump(3, 1);
            int[] order = {h.extractMax(), h.extractMax(), h.extractMax(), h.extractMax()};
            boolean wide = variant == Variant.four || variant == Variant.eight;
            requireSame(wide ? new int[]{3, 0, 2, 1} : new int[]{3, 1, 2, 0}, order);
        }

        double[] weights = {0, 0, 1, 1};
        var inserted = new IndexedMaxHeap(4);
        for (int i = 0; i < 4; i++) inserted.insert(i, weights[i]);
        var bulk = HeapCandidate.bulk(4, weights);
        if (inserted.extractMax() != 2 || bulk.extractMax() != 3) throw new AssertionError("Weighted tie");
    }
}
