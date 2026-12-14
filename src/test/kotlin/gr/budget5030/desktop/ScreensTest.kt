package gr.budget5030.desktop

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.geometry.Offset
import gr.budget5030.core.Budget
import gr.budget5030.core.I18n
import gr.budget5030.core.JV
import gr.budget5030.core.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import java.awt.image.BufferedImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performScrollTo

/** Ψεύτικο «σύστημα»: κρατά ό,τι θα έγραφε σε αρχεία και δίνει έτοιμα αρχεία για εισαγωγή. */
class FakeHost : Host {
    val saved = mutableMapOf<String, ByteArray>()
    var toOpen: Pair<String, ByteArray>? = null
    val urls = mutableListOf<String>()
    override fun saveFile(title: String, suggested: String, bytes: ByteArray): String { saved[suggested] = bytes; return suggested }
    override fun openFile(title: String, exts: List<String>) = toOpen
    override fun browse(url: String): Boolean { urls += url; return true }
    override fun openFolder(dir: File) = true
}

@OptIn(ExperimentalTestApi::class)
class ScreensTest {
    private fun t(k: String) = I18n.t("el", k)
    private fun res(n: String) = javaClass.classLoader!!.getResource(n)!!.readBytes()
    private val shotsDir = File(System.getProperty("screens.dir") ?: "build/screens").apply { mkdirs() }

    private fun newDir(): File {
        val d = Files.createTempDirectory("budget").toFile()
        val data = Budget.fromImport(String(res("demo.json"), Charsets.UTF_8))!!
        File(d, "budget.json").writeText(Json.stringify(data))
        return d
    }

    private fun ComposeUiTest.snap(name: String) {
        waitForIdle(); Thread.sleep(150); waitForIdle()
        // Με ανοιχτό παράθυρο διαλόγου υπάρχουν δύο «ρίζες»: τις ζωγραφίζουμε τη μία πάνω στην άλλη
        val roots = onAllNodes(isRoot()).fetchSemanticsNodes().indices.map { onAllNodes(isRoot())[it].captureToImage().toAwtImage() }
        val out = BufferedImage(roots[0].width, roots[0].height, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        roots.forEachIndexed { i, im ->
            if (i > 0) { g.color = java.awt.Color(0, 0, 0, 90); g.fillRect(0, 0, out.width, out.height) }
            g.drawImage(im, 0, 0, null)
        }
        g.dispose()
        ImageIO.write(out, "png", File(shotsDir, "$name.png"))
    }
    private fun ComposeUiTest.scroll(name: String, times: Int) {
        repeat(times) { i -> onNodeWithTag("content").performTouchInput { swipeUp(startY = bottom * 0.9f, endY = bottom * 0.2f) }; snap("$name-${i + 2}") }
    }
    private fun ComposeUiTest.nav(k: String) { onNodeWithTag("nav_$k").performClick(); waitForIdle() }

    @Test fun walkAllScreens() = runDesktopComposeUiTest(1280, 860) {
        val app = AppState(newDir()); val host = FakeHost()
        setContent { BudgetTheme { Root(app, host) } }
        snap("01-dashboard"); scroll("01-dashboard", 2)
        onNodeWithTag("fab").performClick(); snap("02-entry-form"); app.close()
        nav("entries"); snap("03-entries"); scroll("03-entries", 1)
        nav("accounts"); snap("04-accounts"); scroll("04-accounts", 1)
        onNodeWithTag("fab").performClick(); snap("05-move-form"); app.close()
        nav("cars"); snap("06-cars")
        onNodeWithTag("fab").performClick(); snap("07-fuel-form"); app.close()
        nav("year"); snap("08-year"); scroll("08-year", 2)
        nav("goals"); snap("09-goals")
        nav("settings"); snap("10-settings"); scroll("10-settings", 4)
        nav("help"); snap("11-help")
        nav("donate"); snap("12-donate")
        onNodeWithTag("donate_paypal").performClick(); onNodeWithTag("donate_revolut").performClick()
        assertEquals(listOf(DONATE_PAYPAL, DONATE_REVOLUT), host.urls)
        // αγγλικά
        app.setLang("en"); nav("dashboard"); snap("13-dashboard-en"); app.setLang("el")
    }

    @Test fun jsonExportImportAndExcel() = runDesktopComposeUiTest(1280, 860) {
        val app = AppState(newDir()); val host = FakeHost()
        setContent { BudgetTheme { Root(app, host) } }
        // Εξαγωγή JSON από τις Ρυθμίσεις
        nav("settings")
        onNodeWithText("📤 " + t("exportJson")).performScrollTo().performClick(); waitForIdle()
        val json = host.saved.entries.first { it.key.endsWith(".json") }.value.toString(Charsets.UTF_8)
        val back = Budget.fromImport(json)!!
        assertEquals(Json.stringify(app.b.d), Json.stringify(back))
        // Εισαγωγή του αρχείου της web: αντικαθιστά τα πάντα
        host.toOpen = "web-export.json" to res("web-export.json")
        onNodeWithText("📥 " + t("importJson")).performScrollTo().performClick(); waitForIdle()
        snap("20-import-confirm")
        onAllNodesWithText(t("ok")).onFirst().performClick(); waitForIdle()
        val web = Budget.fromImport(String(res("web-export.json"), Charsets.UTF_8))!!
        assertEquals(web.arr("transactions")!!.items.size, app.b.list("transactions").size)
        // Excel: εξαγωγή καταχωρίσεων
        nav("entries")
        onNodeWithText("📤 " + t("exportXlsx")).performScrollTo().performClick(); waitForIdle()
        val x = host.saved.entries.first { it.key.endsWith(".xlsx") }.value
        assertTrue("xlsx = zip", x.size > 100 && x[0] == 'P'.code.toByte() && x[1] == 'K'.code.toByte())
        // ... και εισαγωγή του ίδιου: 0 νέα (χωρίς διπλά)
        host.toOpen = "entries.xlsx" to x
        onNodeWithText("📥 " + t("importXlsx")).performScrollTo().performClick(); waitForIdle()
        snap("21-excel-import")
        val before = app.b.list("transactions").size
        onNodeWithTag("dlg_submit").performClick(); waitForIdle()
        assertEquals(before, app.b.list("transactions").size)
    }

    @Test fun pinLockAndUnlock() {
        val dir = newDir()
        runDesktopComposeUiTest(1280, 860) {
            val app = AppState(dir)
            assertFalse(app.locked)
            setContent { BudgetTheme { Root(app, FakeHost()) } }
            nav("settings")
            onNodeWithText(t("lockSet")).performScrollTo().performClick(); waitForIdle()
            onNodeWithText(t("pinNew")).performTextInput("2468")
            onNodeWithText(t("pinRepeat")).performTextInput("2468")
            snap("30-pin-set")
            onNodeWithTag("dlg_submit").performClick(); waitForIdle()
            assertNotNull(app.pinHash)
            // Κλείδωμα τώρα
            onNodeWithTag("lock_now").performClick(); waitForIdle()
            snap("31-locked")
            app.flush()
        }
        // «Επανεκκίνηση»: νέα κατάσταση από τον ίδιο φάκελο → κλειδωμένη
        runDesktopComposeUiTest(1280, 860) {
            val app = AppState(dir)
            assertTrue(app.locked)
            setContent { BudgetTheme { Root(app, FakeHost()) } }
            repeat(4) { onNodeWithTag("key_1").performClick() }
            onNodeWithTag("unlock").performClick(); waitForIdle()
            snap("32-wrong-pin")
            assertTrue(app.locked)
            for (d in listOf("2", "4", "6", "8")) onNodeWithTag("key_$d").performClick()
            waitForIdle()
            assertFalse(app.locked)
            onNodeWithTag("nav_dashboard").assertExists()
            snap("33-unlocked")
        }
    }
}
