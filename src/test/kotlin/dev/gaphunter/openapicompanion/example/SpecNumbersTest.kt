package dev.gaphunter.openapicompanion.example

import dev.gaphunter.openapicompanion.example.YamlScalarTyping.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class SpecNumbersTest {

    private fun parsed(text: String) = SpecNumbers.parse(text)

    @Test
    fun ordinaryNumbersAreTakenAsTheyAre() {
        for (text in listOf("0", "42", "-7", "9.99", "-0.5", "3000000000", "1e5", "1E-5", "2.5e+3", "-0.0")) {
            assertEquals(text, 0, BigDecimal(text).compareTo(parsed(text)))
        }
    }

    @Test
    fun theExponentIsBoundedInBothDirections() {
        assertEquals(0, BigDecimal("1e1000").compareTo(parsed("1e1000")))
        assertNull(parsed("1e1001"))
        assertEquals(0, BigDecimal("1e-1000").compareTo(parsed("1e-1000")))
        assertNull(parsed("1e-1001"))
        assertEquals(0, BigDecimal("-1e1000").compareTo(parsed("-1e1000")))
        assertNull(parsed("-1e1001"))
        assertNull(parsed("1e2147483647"))
        assertNull(parsed("-1e2147483647"))
        assertNull(parsed("1e-2147483647"))
        assertNull(parsed("1e2147483648"))
    }

    @Test
    fun theBoundIsOnThePowerOfTheLeadingDigitNotOnTheWrittenExponent() {
        // 12.5e999 is 1.25e1000, and 0.0012e1003 is 1.2e1000: both on the bound.
        assertEquals(0, BigDecimal("12.5e999").compareTo(parsed("12.5e999")))
        assertNull(parsed("12.5e1000"))
        assertEquals(0, BigDecimal("0.0012e1003").compareTo(parsed("0.0012e1003")))
        assertNull(parsed("0.0012e1004"))
        assertEquals(0, BigDecimal("1000e-1003").compareTo(parsed("1000e-1003")))
        assertNull(parsed("1000e-1004"))
    }

    @Test
    fun zeroWithAHugeExponentIsBoundedToo() {
        assertEquals(0, BigDecimal.ZERO.compareTo(parsed("0e1000")))
        assertNull(parsed("0e1001"))
        assertEquals(0, BigDecimal.ZERO.compareTo(parsed("0e-1000")))
        assertNull(parsed("0e-1001"))
        assertNull(parsed("0e2147483647"))
        assertEquals(0, BigDecimal.ZERO.compareTo(parsed("0.000")))
    }

    @Test
    fun theLiteralLengthIsBounded() {
        assertEquals(0, BigDecimal("9".repeat(100)).compareTo(parsed("9".repeat(100))))
        assertNull(parsed("9".repeat(101)))
        assertEquals(0, BigDecimal("-" + "9".repeat(99)).compareTo(parsed("-" + "9".repeat(99))))
        assertNull(parsed("-" + "9".repeat(100)))
        assertNull(parsed("9".repeat(100_000)))
    }

    @Test
    fun anythingThatIsNotADecimalNumberIsRejected() {
        for (text in listOf("", " ", " 1", "1 ", "abc", "1e", "e5", "--1", "1_000", "0x10", "NaN", "Infinity", "1.2.3", ".", "-")) {
            assertNull("'$text'", parsed(text))
        }
    }

    @Test
    fun yamlNumbersGoThroughTheSameBound() {
        assertEquals(Kind.NumberValue(BigDecimal("9".repeat(100))), YamlScalarTyping.classifyPlain("9".repeat(100)))
        assertEquals(Kind.Ambiguous, YamlScalarTyping.classifyPlain("9".repeat(101)))
        assertEquals(Kind.Ambiguous, YamlScalarTyping.classifyPlain("0." + "1".repeat(99)))
        assertEquals(Kind.NumberValue(BigDecimal("0." + "1".repeat(98))), YamlScalarTyping.classifyPlain("0." + "1".repeat(98)))
    }

    @Test
    fun numbersAreQuotedPlainWhenShortAndInScientificNotationWhenFarFromOne() {
        assertEquals("0", SpecNumbers.quote(BigDecimal("0.000")))
        assertEquals("0", SpecNumbers.quote(BigDecimal("-0.0")))
        assertEquals("3000000000", SpecNumbers.quote(BigDecimal("3000000000")))
        assertEquals("1.5", SpecNumbers.quote(BigDecimal("1.50")))
        assertEquals("-2", SpecNumbers.quote(BigDecimal("-2.0")))
        assertEquals("1" + "0".repeat(30), SpecNumbers.quote(BigDecimal("1e30")))
        assertEquals("1E+31", SpecNumbers.quote(BigDecimal("1e31")))
        assertEquals("0." + "0".repeat(29) + "1", SpecNumbers.quote(BigDecimal("1e-30")))
        assertEquals("1E-31", SpecNumbers.quote(BigDecimal("1e-31")))
        assertEquals("1E+1000", SpecNumbers.quote(BigDecimal("1e1000")))
        assertEquals("9".repeat(100), SpecNumbers.quote(BigDecimal("9".repeat(100))))
    }

    @Test
    fun rawTextIsCutAtFortyCharacters() {
        assertEquals("", SpecNumbers.quoteRaw(""))
        assertEquals("x".repeat(40), SpecNumbers.quoteRaw("x".repeat(40)))
        assertEquals("x".repeat(40) + "...", SpecNumbers.quoteRaw("x".repeat(41)))
        assertEquals("x".repeat(40) + "...", SpecNumbers.quoteRaw("x".repeat(1_000_000)))
    }
}
