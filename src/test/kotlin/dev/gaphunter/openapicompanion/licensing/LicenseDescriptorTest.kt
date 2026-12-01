package dev.gaphunter.openapicompanion.licensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * The descriptor in plugin.xml and the license check have to agree, or a bought license never unlocks anything. This
 * plugin is fully paid, so the descriptor must not be optional.
 */
class LicenseDescriptorTest {

    private val pluginXml: String =
        javaClass.getResourceAsStream("/META-INF/plugin.xml")!!.bufferedReader().readText()

    private fun attribute(name: String): String? =
        Regex("""<product-descriptor\b[^>]*\b$name="([^"]*)"""").find(pluginXml)?.groupValues?.get(1)

    /** A `const val` is inlined into callers, so the value is read from the compiled field. */
    private fun compiledProductCode(): String =
        CheckLicense::class.java.getDeclaredField("PRODUCT_CODE").apply { isAccessible = true }.get(null) as String

    @Test
    fun theDescriptorCodeAndTheLicenseCheckCodeAreTheSame() {
        val code = attribute("code")
        assertTrue("no product-descriptor code", !code.isNullOrBlank())
        assertEquals(compiledProductCode(), code)
    }

    @Test
    fun theDescriptorIsNotOptionalForAPaidPlugin() {
        assertNotEquals("optional=true would make every feature free", "true", attribute("optional"))
    }

    @Test
    fun theReleaseVersionFollowsThePluginVersionAndTheDateIsReal() {
        val version = File("gradle.properties").readLines().first { it.startsWith("version") }.substringAfter("=").trim()
        val (year, minor) = version.split(".")
        assertEquals("release-version = year + minor of $version", year + minor, attribute("release-version"))
        val date = LocalDate.parse(attribute("release-date"), DateTimeFormatter.BASIC_ISO_DATE)
        assertTrue("release-date in the future: $date", !date.isAfter(LocalDate.now()))
        assertTrue("release-date before the plugin went paid: $date", date.year >= 2026)
    }
}
