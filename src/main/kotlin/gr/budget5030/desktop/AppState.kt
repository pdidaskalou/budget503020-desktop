package gr.budget5030.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.budget5030.core.Budget
import gr.budget5030.core.Fmt
import gr.budget5030.core.I18n
import gr.budget5030.core.JV
import gr.budget5030.core.Json
import gr.budget5030.core.U
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/** Φάκελος δεδομένων του χρήστη σε κάθε σύστημα. */
object Paths {
    fun dataDir(): File {
        System.getProperty("budget.dataDir")?.let { return File(it).apply { mkdirs() } }
        val os = System.getProperty("os.name").lowercase()
        val home = System.getProperty("user.home")
        val d = when {
            os.contains("win") -> File(System.getenv("APPDATA") ?: "$home\\AppData\\Roaming", "Budget503020")
            os.contains("mac") -> File(home, "Library/Application Support/Budget503020")
            else -> File(System.getenv("XDG_DATA_HOME")?.ifEmpty { null } ?: "$home/.local/share", "budget503020")
        }
        d.mkdirs(); return d
    }

    /**
     * Ο φάκελος όπως φαίνεται στην Εξερεύνηση. Στην έκδοση του Microsoft Store (MSIX) τα Windows
     * μεταφέρουν το %APPDATA% της εφαρμογής μέσα στο %LOCALAPPDATA%\Packages\<πακέτο>\LocalCache\Roaming.
     */
    fun visibleDataDir(): File {
        val d = dataDir()
        val jh = System.getProperty("java.home") ?: return d
        val m = Regex("""\\WindowsApps\\([^\\_]+)_[^\\]*__([a-z0-9]+)""", RegexOption.IGNORE_CASE).find(jh) ?: return d
        val local = System.getenv("LOCALAPPDATA") ?: return d
        val v = File(local, "Packages\\${m.groupValues[1]}_${m.groupValues[2]}\\LocalCache\\Roaming\\Budget503020")
        return if (v.isDirectory) v else d
    }
}

/** Μικρές ρυθμίσεις συσκευής (PIN, θόλωμα) σε prefs.json — όπως τα SharedPreferences του Android. */
class Prefs(private val file: File) {
    private val m: JV.Obj = try { (Json.parse(file.readText()) as? JV.Obj) ?: Json.obj() } catch (e: Exception) { Json.obj() }
    fun getString(k: String, def: String?): String? = if (m.has(k)) m.str(k) else def
    fun getBoolean(k: String, def: Boolean): Boolean = if (m.has(k)) m.bool(k) else def
    fun getInt(k: String, def: Int): Int = if (m.has(k)) m.num(k).toInt() else def
    fun getLong(k: String, def: Long): Long = if (m.has(k)) m.num(k).toLong() else def
    inner class Editor {
        fun putString(k: String, v: String) = apply { m.put(k, v) }
        fun putBoolean(k: String, v: Boolean) = apply { m.put(k, v) }
        fun putInt(k: String, v: Int) = apply { m.put(k, v) }
        fun putLong(k: String, v: Long) = apply { m.put(k, v.toDouble()) }
        fun remove(k: String) = apply { m.remove(k) }
        fun apply() { synchronized(this@Prefs) { try { file.writeText(Json.stringify(m)) } catch (e: Exception) { } } }
    }
    fun edit() = Editor()
}

/** Αποθήκευση στον φάκελο δεδομένων: budget.json (+ budget.prev.json ως προηγούμενο). */
class Store(private val dir: File) {
    private val file get() = File(dir, "budget.json")
    private val prev get() = File(dir, "budget.prev.json")

    fun load(): JV.Obj? {
        for (f in listOf(file, prev)) {
            if (!f.exists()) continue
            try { return Json.parse(f.readText()) as? JV.Obj } catch (e: Exception) { /* δοκίμασε το προηγούμενο */ }
        }
        return null
    }

    @Synchronized
    fun save(text: String) {
        val tmp = File(dir, "budget.json.tmp")
        tmp.writeText(text)
        if (file.exists()) { prev.delete(); file.renameTo(prev) }
        if (!tmp.renameTo(file)) { file.writeText(text); tmp.delete() }
    }
}

/** Όλη η κατάσταση της εφαρμογής (αντίστοιχο του S της web). */
class AppState(dir: File = Paths.dataDir()) {
    private val store = Store(dir)
    private val prefs = Prefs(File(dir, "prefs.json"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var saveJob: Job? = null

    /** Μετρητής αλλαγών: όποια οθόνη τον διαβάζει ξανασχεδιάζεται σε κάθε αλλαγή. */
    var rev by mutableIntStateOf(0)
        private set

    private val budget: Budget

    init {
        val sysLang = if (Locale.getDefault().language == "el") "el" else "en"
        val loaded = store.load()
        val data = loaded ?: Budget.defaultData(sysLang)
        budget = Budget(data, data.obj("settings")?.str("lang")?.ifEmpty { null } ?: sysLang).normalize()
        budget.lang = budget.settings.str("lang").ifEmpty { sysLang }
        if (loaded == null) store.save(Json.stringify(budget.d))
    }

    /** Τα δεδομένα· η ανάγνωση εγγράφει την οθόνη για ανανέωση. */
    val b: Budget get() { rev; return budget }
    val lang: String get() = b.lang
    val fmt: Fmt get() = b.fmt()
    fun t(key: String, vars: Map<String, Any?> = emptyMap()) = I18n.t(lang, key, vars)

    // ---- προβολή (όπως S.view, S.month κ.λπ.)
    var view by mutableStateOf("dashboard")
    var month by mutableStateOf(U.thisMonth())
    var periodYear by mutableStateOf(false)
    var year by mutableStateOf(U.thisMonth().take(4).toInt())
    var entryFilter by mutableStateOf("all")
    var qEntries by mutableStateOf("")
    var qAccounts by mutableStateOf("")
    var searchEntries by mutableStateOf(false)
    var searchAccounts by mutableStateOf(false)
    var accId by mutableStateOf<String?>(null)
    var carId by mutableStateOf<String?>(null)
    var carPeriod by mutableStateOf("all")
    var blurNums by mutableStateOf(prefs.getBoolean("blur", false))
    var saving by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)

    /** Ανοιχτό παράθυρο (φόρμα/επιβεβαίωση). */
    var dialog by mutableStateOf<(@androidx.compose.runtime.Composable () -> Unit)?>(null)
    fun open(d: @androidx.compose.runtime.Composable () -> Unit) { dialog = d }
    fun close() { dialog = null }

    fun toggleBlur() { blurNums = !blurNums; prefs.edit().putBoolean("blur", blurNums).apply() }

    fun periodMonths(): List<String> = budget.periodMonths(month, periodYear)
    fun inPeriod(d: String?): Boolean = !d.isNullOrEmpty() && (if (periodYear) d.take(4) == month.take(4) else d.take(7) == month)
    fun periodLabel(): String = if (periodYear) month.take(4) else monthLabel(month)
    fun monthLabel(m: String): String = monthName(m.substring(5, 7).toInt(), false) + " " + m.take(4)
    fun monthName(i: Int, short: Boolean): String {
        val el = if (short) listOf("Ιαν", "Φεβ", "Μαρ", "Απρ", "Μάι", "Ιουν", "Ιουλ", "Αυγ", "Σεπ", "Οκτ", "Νοε", "Δεκ")
        else listOf("Ιανουάριος", "Φεβρουάριος", "Μάρτιος", "Απρίλιος", "Μάιος", "Ιούνιος", "Ιούλιος", "Αύγουστος", "Σεπτέμβριος", "Οκτώβριος", "Νοέμβριος", "Δεκέμβριος")
        val en = if (short) listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        else listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        return (if (lang == "el") el else en)[i - 1]
    }

    /** Μετά από κάθε αλλαγή: ανανέωση οθόνης και αποθήκευση (με μικρή καθυστέρηση). */
    fun commit() {
        rev++
        saving = true
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(250)
            val text = Json.stringify(budget.d)
            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) { store.save(text) }
            } catch (e: Exception) {
                toast = t("saveFailed")
            }
            saving = false
        }
    }

    /** Αποθήκευση αμέσως (στο κλείσιμο του παραθύρου). */
    fun flush() { saveJob?.cancel(); try { store.save(Json.stringify(budget.d)) } catch (e: Exception) { } ; saving = false }

    /** Αλλαγή χωρίς άμεση ανανέωση (π.χ. όνομα κατηγορίας όσο πληκτρολογείς). */
    fun queueSave() { rev++; commit() }

    fun setLang(l: String) { budget.lang = l; budget.settings.put("lang", l); commit() }

    /** Αντικατάσταση όλων των δεδομένων (Εισαγωγή JSON). */
    fun replaceData(d: JV.Obj) {
        budget.d = d
        budget.normalize()
        budget.lang = budget.settings.str("lang").ifEmpty { budget.lang }
        accId = null; carId = null
        commit()
    }

    fun exportJsonText(): String = Budget.exportText(budget.d)

    fun show(msg: String) { toast = msg }

    // ---- PIN
    val pinHash: String? get() = prefs.getString("pin", null)
    fun setPin(hash: String?) { prefs.edit().apply { if (hash == null) remove("pin") else putString("pin", hash) }.apply(); rev++ }
    var pinFails: Int
        get() = prefs.getInt("pinFails", 0)
        set(v) { prefs.edit().putInt("pinFails", v).putLong("pinFailAt", System.currentTimeMillis()).apply() }
    val pinFailAt: Long get() = prefs.getLong("pinFailAt", 0)
    var locked by mutableStateOf(prefs.getString("pin", null) != null)
}
