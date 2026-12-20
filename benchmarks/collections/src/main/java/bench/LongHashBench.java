package bench;

import com.eignex.util.collections.LongHashSet;
import com.eignex.util.collections.MutableLongIntMap;
import com.eignex.util.collections.cooperative.BoundedLongHashSetKt;
import java.util.HashSet;
import java.util.Locale;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import kotlin.Unit;
import org.openjdk.jmh.annotations.*;

/** Whole-map batches including packed literal pairs and high-bit key controls. */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class LongHashBench {
    @State(Scope.Thread)
    public static class Data {
        @Param({"32", "1024", "8192"}) public int size;
        @Param({"random", "sequential", "pairs", "clauses", "upper32", "upper48"}) public String shape;
        long[] keys;
        long[] queries;
        MutableLongIntMap map;
        long expected;

        void generateKeys() {
            keys = new long[size];
            var random = new SplittableRandom(42);
            var seen = new HashSet<Long>();
            queries = new long[2 * size];
            for (int i = 0; i < queries.length; i++) {
                long key = switch (shape) {
                    case "random" -> random.nextLong();
                    case "sequential" -> i;
                    case "pairs" -> ((long) (2 * i) << 32) | (2L * i + 3);
                    // Klause SharedClause.contentKey for the sorted literals [4i, 4i + 2].
                    case "clauses" -> (1_125_899_906_842_597L * 31 + 4L * i) * 31 + 4L * i + 2;
                    case "upper32" -> (long) i << 32;
                    // Above 32K entries the misses exhaust the 16-bit range. Tag wrapped
                    // misses so the original hit-only workload still supports 64K keys.
                    case "upper48" -> ((long) i << 48) | (i >= size && i >= 65536 ? 1L : 0L);
                    default -> throw new IllegalArgumentException(shape);
                };
                while (!seen.add(key)) {
                    if (!shape.equals("random")) throw new IllegalArgumentException("repeated strided key");
                    key = random.nextLong();
                }
                queries[i] = key;
                if (i < size) keys[i] = key;
            }
            for (int i = queries.length - 1; i > 0; i--) {
                int j = random.nextInt(i + 1);
                long tmp = queries[i];
                queries[i] = queries[j];
                queries[j] = tmp;
            }
        }

        @Setup(Level.Trial)
        public void setup() {
            generateKeys();
            expected = (long) size * (size + 1) / 2;
            var bench = new LongHashBench();
            map = bench.build(this);
            verifyMap(map);
            if (bench.lookup(this) != expected) throw new AssertionError("lookup checksum");
            if (bench.mixedLookup(this) != expected) throw new AssertionError("mixed lookup checksum");
            if (bench.removeRestore(this) != expected) throw new AssertionError("remove checksum");
            verify();
        }

        void verifyMap(MutableLongIntMap value) {
            if (value.getSize() != size) throw new AssertionError("size");
            for (int i = 0; i < size; i++) {
                if (value.getOrDefault(keys[i], -1) != i + 1) throw new AssertionError("entry " + i);
            }
        }

        @TearDown(Level.Trial)
        public void verify() {
            verifyMap(map);
            verifyMap(new LongHashBench().build(this));
            if (new LongHashBench().lookup(this) != expected) throw new AssertionError("lookup checksum");
        }
    }

    /** Count real slot visits separately so the counters never enter timed code. */
    public static void main(String[] args) {
        var state = new Data();
        state.size = Integer.parseInt(args[0]);
        for (int i = 1; i < args.length; i++) {
            state.shape = args[i];
            state.generateKeys();
            var set = new LongHashSet(state.size);
            for (long key : state.keys) set.add(key);
            long[] visits = {0};
            for (long key : state.keys) {
                boolean found = BoundedLongHashSetKt.containsBounded(set, key, Long.MAX_VALUE,
                        () -> false, () -> { visits[0]++; return Unit.INSTANCE; });
                if (!found) throw new AssertionError("missing key");
            }
            System.out.printf(Locale.ROOT, "%s %d %.3f probes/hit%n",
                    state.shape, state.size, (double) visits[0] / state.size);
        }
    }

    @Benchmark
    public MutableLongIntMap build(Data state) {
        var map = new MutableLongIntMap(state.size);
        for (int i = 0; i < state.size; i++) map.put(state.keys[i], i + 1);
        return map;
    }

    @Benchmark
    public long lookup(Data state) {
        long sum = 0;
        for (long key : state.keys) sum += state.map.getOrDefault(key, -1);
        return sum;
    }

    /** Two queries per stored key, half present and half absent, in shuffled order. */
    @Benchmark
    public long mixedLookup(Data state) {
        long sum = 0;
        for (long key : state.queries) sum += state.map.getOrDefault(key, 0);
        return sum;
    }

    @Benchmark
    public long removeRestore(Data state) {
        long sum = 0;
        for (int i = 0; i < state.size; i++) {
            sum += state.map.removeAndGet(state.keys[i], -1);
            state.map.put(state.keys[i], i + 1);
        }
        return sum;
    }
}
