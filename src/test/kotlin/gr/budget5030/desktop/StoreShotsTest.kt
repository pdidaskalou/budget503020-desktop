package gr.budget5030.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import gr.budget5030.core.Budget
import gr.budget5030.core.Json
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO

/** Εικόνες για τη σελίδα του Microsoft Store: 1920×1080, ελληνικά και αγγλικά. */
@OptIn(ExperimentalTestApi::class)
class StoreShotsTest {
    private val out = File(System.getProperty("screens.dir") ?: "build/screens").apply { mkdirs() }

    @Test fun storeScreenshots() {
        for (lang in listOf("el", "en")) runDesktopComposeUiTest(1920, 1080) {
            val d = Files.createTempDirectory("store").toFile()
            val data = Budget.fromImport(String(javaClass.classLoader!!.getResource("demo.json")!!.readBytes(), Charsets.UTF_8))!!
            File(d, "budget.json").writeText(Json.stringify(data))
            val app = AppState(d)
            app.setLang(lang)
            setContent { CompositionLocalProvider(LocalDensity provides Density(1.5f)) { BudgetTheme { Root(app, FakeHost()) } } }
            listOf("dashboard", "entries", "accounts", "cars", "year").forEachIndexed { i, v ->
                onNodeWithTag("nav_$v").performClick(); waitForIdle(); Thread.sleep(200); waitForIdle()
                ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(out, "store-$lang-${i + 1}-$v.png"))
            }
        }
    }
}
