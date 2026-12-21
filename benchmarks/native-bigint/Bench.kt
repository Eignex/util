@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import com.eignex.util.numbers.*
import kotlinx.cinterop.alloc
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import platform.posix.CLOCK_PROCESS_CPUTIME_ID
import platform.posix.clock_gettime
import platform.posix.timespec
import kotlin.random.Random
import kotlin.time.TimeSource

private const val SIZE = 128
private val results = arrayOfNulls<Any>(SIZE)
private val clock = nativeHeap.alloc<timespec>()

// Include CPU spent by the Native runtime and its GC threads.
private fun cpu(): Long {
    check(clock_gettime(CLOCK_PROCESS_CPUTIME_ID, clock.ptr) == 0)
    return clock.tv_sec * 1_000_000_000L + clock.tv_nsec
}

private inline fun measure(name: String, milliseconds: Int, operation: (Int) -> Any) {
    if (milliseconds == 0) {
        for (i in results.indices) println("$name\t$i\t${operation(i)}")
        return
    }
    for (duration in intArrayOf(milliseconds / 3, milliseconds)) {
        var count = 0L
        val wall = TimeSource.Monotonic.markNow()
        val start = cpu()
        var elapsed: Long
        do {
            for (i in results.indices) results[i] = operation(i)
            count += SIZE
            elapsed = cpu() - start
        } while (elapsed < duration * 1_000_000L)
        val wallNs = wall.elapsedNow().inWholeNanoseconds
        if (duration == milliseconds) {
            val check = results.fold(0) { hash, value -> hash * 31 + value.toString().hashCode() }
            println("$name\t$count\t$elapsed\t$wallNs\t$check")
        }
    }
}

private fun Random.odd(width: Int): BigInt {
    var value = BIG_ONE
    var remaining = width - 1
    while (remaining > 0) {
        val n = minOf(remaining, 31)
        value = (value shl n) + bigIntOf(nextBits(n))
        remaining -= n
    }
    return if (value.remainderOf(BIG_TWO).isZero()) value + BIG_ONE else value
}

fun main(args: Array<String>) {
    val ms = args[0].toInt()
    val random = Random(19838)
    val small = Array(SIZE) { BigFraction.of(bigIntOf(2 * it + 1), bigIntOf(1024)) }
    val other = Array(SIZE) { BigFraction.of(bigIntOf(it + 7), bigIntOf(1031)) }
    val nearLimit = Array(SIZE) { BigFraction.ofLong(Long.MAX_VALUE - 2 * it) }
    measure("compact-add", ms) { small[it] + other[it] }
    measure("promote-mul", ms) { nearLimit[it] * other[it] }

    for (bits in listOf(48, 96, 256, 512)) {
        val a = Array(SIZE) { random.odd(bits).let { x -> if (it % 2 == 0) x else -x } }
        val b = Array(SIZE) { random.odd(bits) }
        val dividend = Array(SIZE) { a[it] * b[it] + BIG_TWO }
        val decimal = Array(SIZE) { a[it].toString() }
        measure("add-$bits", ms) { a[it] + b[it] }
        measure("mul-$bits", ms) { a[it] * b[it] }
        measure("div-$bits", ms) { dividend[it] / b[it] }
        measure("divrem-$bits", ms) { floorDiv(dividend[it], b[it]) }
        measure("gcd-$bits", ms) { a[it].gcd(b[it]) }
        if (bits > 64) {
            val short = Array(SIZE) { bigIntOf(ULong.MAX_VALUE - 2uL * it.toULong()) }
            val multiple = Array(SIZE) { a[it] * bigIntOf(45) }
            measure("gcd-mixed-$bits", ms) { a[it].gcd(short[it]) }
            measure("gcd-multiple-$bits", ms) { a[it].gcd(multiple[it]) }
            measure("gcd-equal-$bits", ms) { a[it].gcd(a[it]) }
            measure("rem-64-$bits", ms) { a[it].remainderOf(short[it]) }
        }
        measure("parse-$bits", ms) { parseBigInt(decimal[it]) }
        measure("format-$bits", ms) { a[it].toString() }
        if (bits == 512) continue
        val x = Array(SIZE) { BigFraction.of(a[it], b[it]) }
        val y = Array(SIZE) { x[(it + 1) % SIZE] }
        measure("fraction-of-$bits", ms) { BigFraction.of(a[it], b[it]) }
        measure("fraction-add-$bits", ms) { x[it] + y[it] }
        measure("fraction-mul-$bits", ms) { x[it] * y[it] }
        measure("fraction-compare-$bits", ms) { x[it].compareTo(x[(it + 2) % SIZE]) }
        measure("fraction-double-$bits", ms) { x[it].toDouble().toBits() }
    }
}
