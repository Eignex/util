package bench;

import com.eignex.util.collections.LongHashSet;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

/** Reset and refill a table after a larger batch has established its retained capacity. */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class LongSetReuseBench {
    @Param({"8", "4096"}) public int peak;
    @Param({"0", "1", "4", "16", "128", "4096"}) public int live;
    private LongHashSet set;
    private long[] keys;
    private int start;

    @Setup
    public void setup() {
        set = new LongHashSet(8);
        keys = new SplittableRandom(42).longs(8192).toArray();
        for (int i = 0; i < peak; i++) set.add(keys[i]);
    }

    @Benchmark
    public int reuse() {
        set.clear();
        start = (start + 17) & 4095;
        int added = 0;
        for (int i = 0; i < live; i++) {
            if (set.add(keys[start + i])) added++;
        }
        return added;
    }
}
