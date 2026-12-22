package bench;

import com.eignex.util.collections.BitSet;
import com.eignex.util.collections.Bits;
import com.eignex.util.collections.DynamicBits;
import com.eignex.util.collections.IntArrayList;
import com.eignex.util.collections.LongArrayList;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class BulkCollectionsBench {
    @State(Scope.Thread)
    public static class Flags {
        @Param({"65", "65537"}) public int size;
        private BitSet target, source;

        @Setup public void setup() {
            var dynamic = new DynamicBits(size * 2);
            dynamic.resize(size);
            target = dynamic;
            source = new Bits(size);
            var random = new SplittableRandom(42);
            for (int i = 0; i < size; i++) {
                if (random.nextBoolean()) source.set(i);
            }
            target.copyFrom(source);
        }
    }

    @Benchmark public BitSet copyBits(Flags state) {
        state.target.copyFrom(state.source);
        return state.target;
    }

    @Benchmark public boolean containsAll(Flags state) {
        return state.target.containsAll(state.source);
    }

    @Benchmark public BitSet union(Flags state) {
        state.target.orInPlace(state.source);
        return state.target;
    }

    @State(Scope.Thread)
    public static class Lists {
        @Param({"8", "1024", "65536"}) public int size;
        private IntArrayList ints;
        private LongArrayList longs;

        @Setup public void setup() {
            ints = new IntArrayList(size + 1);
            longs = new LongArrayList(size + 1);
            for (int i = 0; i < size; i++) {
                ints.add(i);
                longs.add(i);
            }
        }
    }

    @Benchmark public IntArrayList insertInt(Lists state) {
        state.ints.insertAt(state.size / 2, 42);
        state.ints.truncateTo(state.size);
        return state.ints;
    }

    @Benchmark public LongArrayList insertLong(Lists state) {
        state.longs.insertAt(state.size / 2, 42L);
        state.longs.truncateTo(state.size);
        return state.longs;
    }
}
