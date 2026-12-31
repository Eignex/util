package com.eignex.util.numbers

/**
 * Raise [base] to a non-negative integer [exponent] using binary exponentiation with identity
 * [one] and associative operation [multiply]. Invokes [step] once per exponent bit and avoids
 * forming an unused final square.
 */
inline fun <T> powerBySquaring(
    base: T,
    one: T,
    exponent: Int,
    step: () -> Unit = {},
    multiply: (T, T) -> T,
): T {
    require(exponent >= 0) { "Exponent must be non-negative: $exponent" }
    var result = one
    var square = base
    var remaining = exponent
    while (remaining != 0) {
        step()
        if (remaining and 1 != 0) result = multiply(result, square)
        remaining = remaining ushr 1
        if (remaining != 0) square = multiply(square, square)
    }
    return result
}
