package gr.budget5030.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import gr.budget5030.core.Budget
import gr.budget5030.core.ExcelIO
import gr.budget5030.core.JV
import gr.budget5030.core.Pin
import gr.budget5030.core.Sheets
import gr.budget5030.core.U
import kotlinx.coroutines.launch
import java.awt.FileDialog
import java.awt.Frame
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import java.io.File
import java.net.URI

const val DONATE_PAYPAL = "https://paypal.me/PeriklisDidaskalou"
const val DONATE_REVOLUT = "https://revolut.me/pdidaskalou"

/** Ό,τι χρειάζεται από το σύστημα (αρχεία, browser). Στα τεστ αντικαθίσταται. */
interface Host {
    fun saveFile(title: String, suggested: String, bytes: ByteArray): String?
    fun openFile(title: String, exts: List<String>): Pair<String, ByteArray>?
    fun browse(url: String): Boolean
    fun openFolder(dir: File): Boolean
}

/** Υλοποίηση με τα παράθυρα αρχείων του συστήματος. */
class AwtHost(private val frame: () -> Frame?) : Host {
    private var lastDir: String? = null
    override fun saveFile(title: String, suggested: String, bytes: ByteArray): String? {
        val fd = FileDialog(frame(), title, FileDialog.SAVE)
        fd.file = suggested
        lastDir?.let { fd.directory = it } ?: run { fd.directory = File(System.getProperty("user.home"), "Documents").takeIf { it.isDirectory }?.path ?: System.getProperty("user.home") }
        fd.isVisible = true
        val name = fd.file ?: return null
        lastDir = fd.directory
        val ext = suggested.substringAfterLast('.', "")
        val f = File(fd.directory, if (ext.isNotEmpty() && !name.lowercase().endsWith(".$ext")) "$name.$ext" else name)
        f.writeBytes(bytes)
        return f.name
    }
    override fun openFile(title: String, exts: List<String>): Pair<String, ByteArray>? {
        val fd = FileDialog(frame(), title, FileDialog.LOAD)
        lastDir?.let { fd.directory = it }
        fd.setFilenameFilter { _, n -> exts.any { n.lowercase().endsWith(".$it") } }
        if (System.getProperty("os.name").lowercase().contains("win")) fd.file = exts.joinToString(";") { "*.$it" }
        fd.isVisible = true
        val name = fd.file ?: return null
        lastDir = fd.directory
        val f = File(fd.directory, name)
        return f.name to f.readBytes()
    }
    override fun browse(url: String): Boolean = openUri { java.awt.Desktop.getDesktop().browse(URI(url)) }.also { ok -> if (!ok) xdg(url) }
    override fun openFolder(dir: File): Boolean = openUri { java.awt.Desktop.getDesktop().open(dir) } || xdg(dir.path)
    private fun openUri(f: () -> Unit): Boolean = try {
        if (java.awt.Desktop.isDesktopSupported()) { f(); true } else false
    } catch (e: Exception) { false }
    private fun xdg(arg: String): Boolean = try { ProcessBuilder("xdg-open", arg).start(); true } catch (e: Exception) { false }
}

fun main() = application {
    val app = remember { AppState() }
    val state = rememberWindowState(size = DpSize(1240.dp, 860.dp), position = WindowPosition(Alignment.Center))
    Window(
        onCloseRequest = { app.flush(); exitApplication() },
        state = state,
        title = I18n_title(app),
        icon = painterResource("icon.png"),
        onPreviewKeyEvent = { e ->
            val mod = e.isCtrlPressed || e.isMetaPressed
            if (e.type == KeyEventType.KeyDown && mod && e.key == Key.N && !app.locked && app.dialog == null) { app.open { EntryForm(app, null) }; true } else false
        },
    ) {
        window.minimumSize = java.awt.Dimension(900, 640)
        val host = remember { AwtHost { window } }
        // Κλείδωμα όταν επιστρέφεις μετά από 1 λεπτό σε άλλο παράθυρο
        LaunchedEffect(Unit) {
            var lostAt = 0L
            window.addWindowFocusListener(object : WindowFocusListener {
                override fun windowLostFocus(e: WindowEvent?) { lostAt = System.currentTimeMillis() }
                override fun windowGainedFocus(e: WindowEvent?) {
                    if (app.pinHash != null && lostAt > 0 && System.currentTimeMillis() - lostAt > 60_000) app.locked = true
                    lostAt = 0
                }
            })
        }
        BudgetTheme { Root(app, host) }
    }
}

private fun I18n_title(app: AppState) = if (app.lang == "en") "Budget 50/30/20" else "Προϋπολογισμός 50/30/20"

@Composable
fun Root(app: AppState, host: Host) {
    if (app.locked && app.pinHash != null) { LockScreen(app); return }
    MainScreen(app, host)
}

private val NAV = listOf(
    "dashboard" to "📊", "entries" to "🧾", "accounts" to "🏦", "cars" to "⛽",
    "year" to "📅", "goals" to "🎯", "settings" to "⚙️", "help" to "❓", "donate" to "💙",
)

@Composable
fun MainScreen(app: AppState, host: Host) {
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(app.toast) { app.toast?.let { msg -> app.toast = null; scope.launch { snack.showSnackbar(msg) } } }
    var pendingImport by remember { mutableStateOf<JV.Obj?>(null) }

    fun saved(name: String?) { if (name != null) app.show(app.t("exportedTo", mapOf("name" to name))) }
    fun exportJson() = try { saved(host.saveFile(app.t("exportJson"), "budget-" + U.today() + ".json", app.exportJsonText().toByteArray())) } catch (e: Exception) { app.show(app.t("saveFailed")) }
    fun importJson() {
        val f = try { host.openFile(app.t("importJson"), listOf("json")) } catch (e: Exception) { app.show(app.t("fileReadFailed")); return } ?: return
        val d = Budget.fromImport(f.second.toString(Charsets.UTF_8))
        if (d == null) app.show(app.t("importBad")) else pendingImport = d
    }
    fun exportX(target: String) {
        val r = ExcelIO(app.b).export(target)
        if (r == null) { app.show(app.t("noAccounts")); return }
        try { saved(host.saveFile(app.t("exportXlsx"), r.second, r.first)) } catch (e: Exception) { app.show(app.t("saveFailed")) }
    }
    fun importX(target: String) {
        if (target == "moves" && app.b.list("accounts").isEmpty()) { app.show(app.t("imp_noAcc")); return }
        try {
            val f = host.openFile(app.t("importXlsx"), listOf("xlsx", "csv", "txt")) ?: return
            val sheets = Sheets.read(f.second)
            if (sheets.isEmpty()) { app.show(app.t("imp_badFile")); return }
            val io = ExcelIO(app.b)
            val st = io.open(target, sheets, f.first, app.accId)
            app.open { ImportDialog(app, io, st) }
        } catch (e: Exception) { app.show(app.t("imp_badFile")) }
    }

    val scroll = rememberScrollState()
    LaunchedEffect(app.view) { scroll.scrollTo(0) }

    Row(Modifier.fillMaxSize().background(C.bg)) {
        // ---- αριστερό μενού
        Column(Modifier.width(232.dp).fillMaxHeight().background(C.navy).padding(vertical = 14.dp, horizontal = 10.dp)) {
            Text(if (app.lang == "en") "Budget" else "Προϋπολογισμός", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
            Text(app.t("appSubLocal"), color = Color.White.copy(alpha = .7f), fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp, bottom = 14.dp))
            NAV.forEach { (k, ic) ->
                val sel = app.view == k
                Row(Modifier.fillMaxWidth().testTag("nav_$k").clip(RoundedCornerShape(12.dp))
                    .background(if (sel) Color.White.copy(alpha = .16f) else Color.Transparent)
                    .clickable { app.view = k }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(ic, fontSize = 17.sp); HSpace(12)
                    Text(if (k == "donate") app.t("openDonate") else app.t("nav_$k"), color = Color.White, fontSize = 15.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                }
            }
            Box(Modifier.weight(1f))
            if (app.pinHash != null) {
                Row(Modifier.fillMaxWidth().testTag("lock_now").clip(RoundedCornerShape(12.dp)).clickable { app.flush(); app.locked = true }
                    .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🔒", fontSize = 16.sp); HSpace(12); Text(app.t("lockNow"), color = Color.White, fontSize = 14.sp)
                }
            }
            Text(app.t("versionLbl") + " " + APP_VERSION, color = Color.White.copy(alpha = .55f), fontSize = 11.sp, modifier = Modifier.padding(start = 12.dp, top = 6.dp))
        }

        // ---- περιεχόμενο
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.fillMaxSize().testTag("content").verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 980.dp).fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp).padding(bottom = 90.dp)) {
                    when (app.view) {
                        "dashboard" -> DashboardScreen(app)
                        "entries" -> EntriesScreen(app, { exportX("entries") }, { importX("entries") })
                        "accounts" -> AccountsScreen(app, { exportX("accounts") }, { importX("moves") })
                        "cars" -> CarsScreen(app, { exportX("cars") }, { importX("fuel") })
                        "year" -> YearScreen(app)
                        "goals" -> GoalsScreen(app)
                        "settings" -> SettingsScreen(app, ::exportJson, ::importJson) { if (!host.openFolder(Paths.visibleDataDir())) app.show(Paths.visibleDataDir().absolutePath) }
                        "help" -> HelpScreen(app)
                        "donate" -> DonateScreen(app, host)
                    }
                    Footer(app)
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            val b = app.b
            val action: (() -> Unit)? = when (app.view) {
                "dashboard", "entries" -> ({ app.open { EntryForm(app, null) } })
                "accounts" -> ({ if (b.list("accounts").isEmpty()) app.open { AccountForm(app, null) } else app.open { MoveForm(app, null) } })
                "cars" -> ({ if (b.list("cars").isEmpty()) app.open { CarForm(app, null) } else app.open { FuelForm(app, null) } })
                "goals" -> ({ app.open { GoalForm(app, null) } })
                else -> null
            }
            if (action != null) FloatingActionButton(onClick = action, modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp).testTag("fab"),
                containerColor = C.navy, contentColor = Color.White, shape = RoundedCornerShape(18.dp)) { Text("+", fontSize = 28.sp) }
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(16.dp))
        }
    }

    app.dialog?.invoke()
    pendingImport?.let { d ->
        ConfirmDialog(app, app.t("importConfirm"), onYes = { app.replaceData(d); pendingImport = null; app.show(app.t("importOk")) }, onNo = { pendingImport = null })
    }
}

/** Κάτω μέρος κάθε σελίδας: φράση δωρεάς και έκδοση (όπως στη web). */
@Composable
fun Footer(app: AppState) {
    Column(Modifier.fillMaxWidth().padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Divider()
        VSpace(12)
        Text(buildAnnotatedString {
            append(app.t("donateLine") + " ")
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = C.navy)) { append(app.t("donateLink") + " 💙") }
            append(".")
        }, fontSize = 13.sp, color = C.ink2, textAlign = TextAlign.Center, modifier = Modifier.testTag("footer_donate").clickable { app.view = "donate" }.padding(horizontal = 8.dp))
        VSpace(6)
        Muted(app.t("versionLbl") + " " + APP_VERSION, size = 11)
    }
}

@Composable
fun DonateScreen(app: AppState, host: Host) {
    CardBox {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("💙", fontSize = 40.sp)
            Text(app.t("donateTitle"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.navy)
            Text(app.t("donateIntro"), textAlign = TextAlign.Center, fontSize = 15.sp, modifier = Modifier.widthIn(max = 560.dp))
            DonateBtn("P", app.t("donatePaypal"), Color(0xFF003087), "donate_paypal") { if (!host.browse(DONATE_PAYPAL)) app.show(app.t("noBrowser")) }
            DonateBtn("R", app.t("donateRevolut"), Color(0xFF191C1F), "donate_revolut") { if (!host.browse(DONATE_REVOLUT)) app.show(app.t("noBrowser")) }
            Muted(app.t("donateHow"), align = TextAlign.Center, size = 12)
            Text(app.t("donateThanks"), fontWeight = FontWeight.Bold, color = C.navy)
            SmallBtn(app.t("back"), onClick = { app.view = "dashboard" })
        }
    }
}

@Composable
private fun DonateBtn(logo: String, label: String, bg: Color, tag: String, onClick: () -> Unit) {
    Row(Modifier.widthIn(min = 260.dp).testTag(tag).clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Text(logo, color = bg, fontWeight = FontWeight.Black) }
        HSpace(10); Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
fun HelpScreen(app: AppState) {
    TopBar(app, app.t("nav_help"))
    CardBox {
        (if (app.lang == "en") HelpData.en else HelpData.el).forEach { (t, x) ->
            val txt = buildAnnotatedString {
                if (t == "li") append("•  ")
                x.split("**").forEachIndexed { i, part -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part) }
            }
            when (t) {
                "h3" -> Text(txt, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = C.navy, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
                "h4" -> Text(txt, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.green, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
                "li" -> Text(txt, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp, top = 3.dp))
                else -> Text(txt, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

// ================================================================== κλείδωμα
@Composable
fun LockScreen(app: AppState) {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { try { focus.requestFocus() } catch (e: Exception) { } }
    fun tryPin(p: String) {
        val wait = Pin.lockoutSeconds(app.pinFails) - ((System.currentTimeMillis() - app.pinFailAt) / 1000).toInt()
        if (wait > 0) { err = app.t("pinWait", mapOf("s" to wait)); pin = ""; return }
        if (Pin.verify(p, app.pinHash)) { app.pinFails = 0; app.locked = false }
        else { app.pinFails = app.pinFails + 1; err = app.t("pinWrong"); pin = "" }
    }
    fun type(k: String) {
        when (k) {
            "⌫" -> pin = pin.dropLast(1)
            "OK" -> if (pin.length >= 4) tryPin(pin) else err = app.t("pinShort")
            else -> if (pin.length < 8) { pin += k; err = ""; if (pin.length >= 4 && Pin.verify(pin, app.pinHash)) tryPin(pin) }
        }
    }
    Column(Modifier.fillMaxSize().background(C.navy).focusRequester(focus).focusable().onKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
        val d = when (e.key) {
            Key.Zero, Key.NumPad0 -> "0"; Key.One, Key.NumPad1 -> "1"; Key.Two, Key.NumPad2 -> "2"; Key.Three, Key.NumPad3 -> "3"
            Key.Four, Key.NumPad4 -> "4"; Key.Five, Key.NumPad5 -> "5"; Key.Six, Key.NumPad6 -> "6"; Key.Seven, Key.NumPad7 -> "7"
            Key.Eight, Key.NumPad8 -> "8"; Key.Nine, Key.NumPad9 -> "9"; Key.Backspace -> "⌫"; Key.Enter, Key.NumPadEnter -> "OK"
            else -> null
        }
        if (d != null) { type(d); true } else false
    }.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("🔒", fontSize = 40.sp)
        Text(if (app.lang == "en") "Budget" else "Προϋπολογισμός", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(app.t("pinEnter"), color = Color.White.copy(alpha = .85f), modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(maxOf(4, pin.length)) { i -> Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < pin.length) Color.White else Color.White.copy(alpha = .3f))) }
        }
        Text(err, color = Color(0xFFFFD2D2), modifier = Modifier.padding(top = 10.dp), textAlign = TextAlign.Center)
        VSpace(12)
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫")
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            keys.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    row.forEach { k ->
                        Box(Modifier.size(64.dp).testTag("key_$k").clip(CircleShape).background(if (k.isEmpty()) Color.Transparent else Color.White.copy(alpha = .12f))
                            .clickable(enabled = k.isNotEmpty()) { type(k) }, contentAlignment = Alignment.Center) { Text(k, color = Color.White, fontSize = 24.sp) }
                    }
                }
            }
        }
        VSpace(14)
        Box(Modifier.testTag("unlock").clip(RoundedCornerShape(50)).background(Color.White).clickable { type("OK") }.padding(horizontal = 28.dp, vertical = 10.dp)) {
            Text(app.t("unlock"), color = C.navy, fontWeight = FontWeight.Bold)
        }
        Muted(app.t("pinKeyboardHint"), size = 12)
    }
}
