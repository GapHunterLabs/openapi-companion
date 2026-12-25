package dev.gaphunter.openapicompanion.example

import java.math.BigDecimal
import kotlin.math.abs

/**
 * The one way a number literal of a spec becomes an exact value for the example check.
 *
 * A literal such as `1e2147483647` is cheap to parse but has two billion digits in plain notation, and
 * reducing or printing it can take gigabytes. A literal longer than [MAX_LITERAL_LENGTH] characters,
 * or whose decimal exponent is beyond plus or minus [MAX_ABS_EXPONENT], is therefore not taken as a
 * number: [parse] returns null, the value stays unknown, and the check says nothing about it rather
 * than guess. Every value that does pass has at most [MAX_LITERAL_LENGTH] significant digits and an
 * exponent within the bound, so nothing downstream can expand it.
 */
object SpecNumbers {
    const val MAX_LITERAL_LENGTH = 100
    const val MAX_ABS_EXPONENT = 1000

    /** Beyond this many digits away from the decimal point a number is quoted in scientific notation. */
    private const val MAX_PLAIN_SCALE = 30

    fun parse(text: String): BigDecimal? {
        if (text.isEmpty() || text.length > MAX_LITERAL_LENGTH) return null
        val number = try {
            BigDecimal(text)
        } catch (e: NumberFormatException) {
            return null
        }
        // For zero the exponent is just the scale (0e5 has scale -5); otherwise it is the power of ten of the
        // leading digit (precision - scale - 1), so 1e1000 and 0.0012e1003 both have exponent 1000.
        val exponent = if (number.signum() == 0) -number.scale().toLong()
        else number.precision().toLong() - number.scale().toLong() - 1
        return if (abs(exponent) > MAX_ABS_EXPONENT) null else number
    }

    /** How a number is quoted in a message: plain when it is short, `1E+40` style when it is far from 1. */
    fun quote(number: BigDecimal): String {
        if (number.signum() == 0) return "0"
        val stripped = number.stripTrailingZeros()
        return if (abs(stripped.scale()) > MAX_PLAIN_SCALE) stripped.toString() else stripped.toPlainString()
    }

    /** Raw literal text in a message, cut so that a huge literal can't make a huge message. */
    fun quoteRaw(text: String, max: Int = 40): String = if (text.length <= max) text else text.take(max) + "..."
}
