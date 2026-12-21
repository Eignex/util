package bench;

import com.eignex.util.collections.IntArrayList;
import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class SmallIntStudy {
    private static final int COUNT = 4096;
    @Param({"0", "1", "2", "3", "8", "32", "mix"}) public String shape;
    private final int[] sizes = new int[COUNT];
    private final IntArrayList[] regular = new IntArrayList[COUNT];
    private final InlinePair[] inline = new InlinePair[COUNT];

    // Prototype for unreserved lists only. Keep the array after a spill, even on clear.
    private static final class InlinePair {
        private int size, first, second;
        private int[] data;

        void add(int v) {
            int i = size;
            if (data == null) {
                if (i == 0) first = v;
                else if (i == 1) second = v;
                else {
                    data = new int[8];
                    data[0] = first;
                    data[1] = second;
                    data[i] = v;
                }
            } else {
                if (i == data.length) data = Arrays.copyOf(data, i * 2);
                data[i] = v;
            }
            size = i + 1;
        }

        int get(int i) {
            if (i < 0 || i >= size) throw new IndexOutOfBoundsException();
            if (data != null) return data[i];
            return i == 0 ? first : second;
        }

        void clear() { size = 0; }
    }

    @Setup public void setup() {
        if (shape.equals("mix")) sampleSizes();
        else Arrays.fill(sizes, Integer.parseInt(shape));
        createRegular();
        createInline();
        verify();
        if (reuseRegular() != reuseInline()) throw new AssertionError("different sums after refill");
        verify();
    }

    private void sampleSizes() {
        var random = new SplittableRandom(20261220);
        // Klause peak sizes for unreserved lists. Use the lower endpoint of each wide bin.
        int[] counts = {666462, 1876201, 454274, 254535, 197395, 352729, 163376, 94758, 31131, 19205, 1617};
        int[] bins = {0, 1, 2, 3, 4, 5, 9, 17, 33, 65, 257};
        int total = Arrays.stream(counts).sum();
        for (int i = 0; i < COUNT; i++) {
            int draw = random.nextInt(total);
            int bin = 0;
            while (draw >= counts[bin]) draw -= counts[bin++];
            sizes[i] = bins[bin];
        }
    }

    private void verify() {
        for (int i = 0; i < COUNT; i++) {
            if (inline[i].size != sizes[i] || regular[i].getSize() != sizes[i]) {
                throw new AssertionError("wrong size at list " + i);
            }
            for (int j = 0; j < sizes[i]; j++) {
                if (inline[i].get(j) != regular[i].get(j)) {
                    throw new AssertionError("different value at list " + i + ", index " + j);
                }
            }
        }
    }

    @Benchmark @OperationsPerInvocation(COUNT)
    public Object createRegular() {
        for (int i = 0; i < COUNT; i++) {
            var a = new IntArrayList();
            for (int j = 0; j < sizes[i]; j++) a.add(i ^ j);
            regular[i] = a;
        }
        return regular;
    }

    @Benchmark @OperationsPerInvocation(COUNT)
    public Object createInline() {
        for (int i = 0; i < COUNT; i++) {
            var a = new InlinePair();
            for (int j = 0; j < sizes[i]; j++) a.add(i ^ j);
            inline[i] = a;
        }
        return inline;
    }

    @Benchmark @OperationsPerInvocation(COUNT)
    public int reuseRegular() {
        int result = 0;
        for (int i = 0; i < COUNT; i++) {
            var a = regular[i];
            a.clear();
            for (int j = 0; j < sizes[i]; j++) a.add(i ^ j);
            for (int j = 0; j < a.getSize(); j++) result += a.get(j);
        }
        return result;
    }

    @Benchmark @OperationsPerInvocation(COUNT)
    public int reuseInline() {
        int result = 0;
        for (int i = 0; i < COUNT; i++) {
            var a = inline[i];
            a.clear();
            for (int j = 0; j < sizes[i]; j++) a.add(i ^ j);
            for (int j = 0; j < a.size; j++) result += a.get(j);
        }
        return result;
    }
}
