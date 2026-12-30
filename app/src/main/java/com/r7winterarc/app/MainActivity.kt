package com.r7winterarc.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * R7 Winter Arc v2.13 — identification faciale du téléphone (BiometricPrompt WEAK) en plus empreinte/mot de passe, tap seulement. Base v2.11 3 écrans d'entrée indigo (splash 0,9 s, bienvenue, déverrouillage photo).
 * Base v2.10 clavier mot de passe selon type, v2.9 marges système (edge-to-edge targetSdk 35) : en-tête dégagé sous la barre de statut, navigation au-dessus des gestes ; icônes de navigation lisibles. Base v2.8 thème dans les Paramètres, v2.7 anti-crash, v2.6 barres système synchronisées
 * au thème actif et position de défilement conservée au re-rendu du même écran.
 * Base v2.5 conservée (4 dispositions Aujourd'hui, modules masqués).
 * Design « Minimalisme Précis » v2.2 conservé.
 * Navigation 4 onglets (Aujourd'hui / Plan / Tâches / Bilan), barre basse en
 * compact (<600dp), rail vertical dès 600dp, grille 2 colonnes dès 840dp.
 * Fonctions, données, sécurité, export/import et rappels inchangés depuis 2.1.
 */
class MainActivity : Activity() {
    lateinit var store: Store
    var tab = "today"          // today | plan | tasks | bilan | settings
    var planSub = "week"       // week | goals
    var bilanSub = "dashboard" // dashboard | sleep
    var selectedDate: LocalDate = LocalDate.now()
    var weekStart: LocalDate = Logic.mondayOf(LocalDate.now())
    var taskDate: LocalDate = LocalDate.now()
    var sleepDate: LocalDate = LocalDate.now()
    var unlocked = false
    var suppressRelock = false
    var lockAttempts = 0
    var aiExpanded = false
    var prevTab = "today"       // onglet avant l'ouverture des Paramètres (bouton Retour)
    var settingsPage = "main"   // main|profile|appearance|habits|reminders|prefs|security|data|about
    // v2.6 : conservation du défilement au re-rendu du même écran
    private var lastScrollView: ScrollView? = null
    private var lastScrollKey: String = ""
    private var lastScrollY: Int = 0
    private var inFallback = false
    // v2.11 splash : une seule fois au vrai démarrage, jamais après rotation
    private var splashShown = false
    private val splashHandler = Handler(Looper.getMainLooper())
    private var splashRunnable: Runnable? = null
    private var lastError = ""

    // brouillon onboarding (tunnel 4 étapes, conservé entre étapes et langues)
    var obStep = 0
    var obFirst = ""; var obLast = ""; var obPw = ""; var obPw2 = ""
    var obFingerprint = false; var obFace = false; var obCustom = false
    var obObjectiveIdx = 1; var obLevelIdx = 1; var obStartIdx = 0
    var obListHabits: List<String>? = null
    var obCustomHabits: List<String> = List(7) { "" }
    var obWake = "06:00"; var obBed = "22:00"; var obMorning = "06:05"; var obEvening = "21:15"
    var obModT = true; var obModS = true; var obModG = true
    var obError = ""
    // références des champs affichés (capture avant changement d'étape)
    var curFirst: EditText? = null; var curLast: EditText? = null
    var curPw: EditText? = null; var curPw2: EditText? = null
    var curHabits: List<EditText> = emptyList()

    val ar get() = store.ar
    val lang get() = store.lang
    fun t(k: String) = I18n.t(lang, k)
    fun locale(): Locale = when (lang) { "ar" -> Locale("ar"); "en" -> Locale.ENGLISH; else -> Locale.FRENCH }
    /** Initiales des jours lun..dim selon la langue (EN : M T W T F S S). */
    fun dayInitials(): List<String> = when (lang) {
        "ar" -> listOf("ن", "ث", "ر", "خ", "ج", "س", "ح")
        "en" -> listOf("M", "T", "W", "T", "F", "S", "S")
        else -> listOf("L", "M", "M", "J", "V", "S", "D")
    }
    val pal get() = AppTheme.palette(store.pInt("theme", 1))
    // v2.11 direction indigo des écrans d'entrée, adaptée au thème actif :
    // sombre = violet/émeraude maquette ; clair = variantes foncées lisibles.
    val entryViolet get() = Color.parseColor(if (pal.dark) "#8B5CF6" else "#6D28D9")
    val entryEmerald get() = Color.parseColor(if (pal.dark) "#2EE6A6" else "#047857")
    val entryEmeraldFill get() = Color.parseColor("#2EE6A6")
    fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    val widthDp: Int get() = resources.configuration.screenWidthDp
    val compact: Boolean get() = widthDp < 600
    val wide: Boolean get() = widthDp >= 840
    fun fmtTime(hhmm: String): String = Logic.formatTime(hhmm, store.pBool("time24h", true))
    fun weekStartOf(date: LocalDate): LocalDate = Logic.weekStartOf(date, store.pInt("weekStartDay", 1))
    fun haptic(v: View) {
        if (store.pBool("hapticsOn", true))
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
    fun openSettings(page: String = "main") {
        if (tab != "settings") prevTab = tab
        tab = "settings"; settingsPage = page; show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { startApp(savedInstanceState != null) } catch (e: Throwable) { showFallback(e) }
    }
    override fun onDestroy() {
        splashRunnable?.let { splashHandler.removeCallbacks(it) }
        super.onDestroy()
    }
    private fun startApp(hasSavedState: Boolean) {
        store = Store(this)
        obFirst = store.pStr("firstName"); obLast = store.pStr("lastName")
        obObjectiveIdx = Templates.objectives.indexOf(store.pStr("objective", "discipline")).coerceAtLeast(0)
        obLevelIdx = Templates.levels.indexOf(store.pStr("level", "normal")).coerceAtLeast(0)
        obWake = store.pStr("wake", "06:00"); obBed = store.pStr("bed", "22:00")
        obMorning = store.pStr("morningReminder", "06:05"); obEvening = store.pStr("eveningReminder", "21:15")
        try {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
            }
        } catch (e: Throwable) { /* permission refusée/indisponible : l'app doit s'ouvrir */ }
        weekStart = Logic.weekStartOf(LocalDate.now(), Logic.normalizeWeekStartDay(store.pInt("weekStartDay", 1)))
        try { Scheduler.scheduleAll(this) } catch (e: Throwable) { /* rappels jamais bloquants */ }
        // v2.11 : splash 0,9 s max au vrai démarrage seulement (pas après rotation),
        // puis routage existant onboarding / création mot de passe / verrouillage / app.
        if (Logic.shouldShowSplash(hasSavedState, splashShown)) {
            splashShown = true
            syncSystemBars()
            window.decorView.layoutDirection = if (ar) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setContentWithInsets(splashScreen())
            val r = Runnable { splashRunnable = null; show() }
            splashRunnable = r
            splashHandler.postDelayed(r, Logic.splashDurationMs(900))
        } else show()
    }
    /** 1 · Lancement (splash) : emblème double arc, titre, mention locale en bas. */
    fun splashScreen(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(pal.bg); setPadding(dp(24), dp(24), dp(24), dp(28))
            if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(SplashEmblemView(this, entryViolet, entryEmeraldFill, pal.text).apply {
            layoutParams = LinearLayout.LayoutParams(dp(190), dp(190))
                .apply { gravity = Gravity.CENTER_HORIZONTAL }
        })
        root.addView(tv(t("app"), 32f, pal.text, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(22), 0, dp(4))
        })
        root.addView(tv(t("splashSub"), 16f, pal.muted).apply { gravity = Gravity.CENTER_HORIZONTAL })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1.15f))
        val local = row(); local.gravity = Gravity.CENTER
        local.addView(icon("lock", 16, entryEmerald))
        local.addView(tv("  " + t("localOffline"), 14f, entryEmerald, true))
        root.addView(local)
        return root
    }
    /**
     * Écran de secours v2.7 : construit SANS Store/palette/thème (couleurs en dur),
     * donc affichable même si le premier rendu échoue. Aucune donnée effacée.
     * Le type d'erreur est affiché pour diagnostic par capture d'écran.
     */

    /**
     * v2.9 : marges système sur TOUS les écrans. targetSdk 35+ = edge-to-edge
     * forcé sur Android 15+ (capture S26 : titre coupé sous l'heure) ;
     * v2.14 targetSdk 36 : même traitement, plus le clavier (IME) en bas
     * pour qu'il ne couvre ni le champ mot de passe ni la navigation.
     * Padding racine = padding d'origine + insets barres système/encoche,
     * donc aucun double padding et aucun contenu sous les gestes en bas.
     */
    fun setContentWithInsets(root: View) {
        val baseL = root.paddingLeft; val baseT = root.paddingTop
        val baseR = root.paddingRight; val baseB = root.paddingBottom
        root.setOnApplyWindowInsetsListener { v, insets ->
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    val imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom
                    v.setPadding(baseL + bars.left, baseT + bars.top,
                        baseR + bars.right, baseB + maxOf(bars.bottom, imeBottom))
                } else {
                    @Suppress("DEPRECATION")
                    v.setPadding(baseL + insets.systemWindowInsetLeft,
                        baseT + insets.systemWindowInsetTop,
                        baseR + insets.systemWindowInsetRight,
                        baseB + insets.systemWindowInsetBottom)
                }
            } catch (e: Throwable) { /* insets jamais bloquants */ }
            WindowInsets.CONSUMED
        }
        setContentView(root)
        root.requestApplyInsets()
    }
    fun showFallback(e: Throwable) {
        if (inFallback) return
        inFallback = true
        lastError = e.javaClass.simpleName + (e.message?.let { " : " + it.take(160) } ?: "")
        try {
            val root = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#111214"))
                setPadding(dp(24), dp(48), dp(24), dp(24))
            }
            fun plain(text: String, size: Float, color: String, bold: Boolean = false) =
                TextView(this).apply {
                    this.text = text; textSize = size
                    setTextColor(Color.parseColor(color))
                    if (bold) setTypeface(typeface, Typeface.BOLD)
                    setPadding(0, dp(6), 0, dp(6))
                }
            // Langue lue défensivement sans Store (écran de secours) : repli FR.
            val rescueLang = try {
                val raw = getSharedPreferences("r7_productivite", MODE_PRIVATE).getString("data", "") ?: ""
                when { raw.contains("\"lang\":\"en\"") || raw.contains("\"lang\": \"en\"") -> "en"
                       raw.contains("\"lang\":\"ar\"") || raw.contains("\"lang\": \"ar\"") -> "ar"
                       else -> "fr" }
            } catch (t: Throwable) { "fr" }
            fun rt(k: String) = I18n.t(rescueLang, k)
            if (rescueLang == "ar") root.layoutDirection = View.LAYOUT_DIRECTION_RTL
            root.addView(plain("R7 Winter Arc", 28f, "#2EE6A6", true))
            root.addView(plain(rt("rescueText"), 17f, "#F3F4F6", true))
            root.addView(plain(rt("rescueHint"), 15f, "#9CA3AF"))
            root.addView(plain(rt("rescueDetail").format(lastError), 12f, "#6B7280"))
            root.addView(Button(this).apply {
                text = rt("rescueRetry"); isAllCaps = false; textSize = 16f
                setOnClickListener { inFallback = false; try { if (!::store.isInitialized) store = Store(this@MainActivity); show() } catch (e2: Throwable) { showFallback(e2) } }
            })
            root.addView(Button(this).apply {
                text = rt("rescueReset"); isAllCaps = false; textSize = 16f
                setOnClickListener {
                    inFallback = false
                    try {
                        if (!::store.isInitialized) store = Store(this@MainActivity)
                        store.profile.put("theme", 1); store.profile.put("homeLayout", 1)
                        store.profile.put("lang", "fr"); store.save()
                        tab = "today"; settingsPage = "main"; show()
                    } catch (e2: Throwable) { showFallback(e2) }
                }
            })
            setContentWithInsets(root)
        } catch (e2: Throwable) { /* dernier recours : ne pas boucler */ }
    }

    private var refreshAfterPhoneSettings = false
    override fun onResume() {
        super.onResume()
        if (refreshAfterPhoneSettings && ::store.isInitialized) {
            refreshAfterPhoneSettings = false; show() // relire visage/empreinte enrôlés
        }
    }
    override fun onStop() {
        super.onStop()
        // Verrouillage à chaque ouverture : retour en arrière-plan = reverrouillé,
        // sauf aller-retour système (sélecteur de fichiers, partage).
        if (!suppressRelock && ::store.isInitialized && store.hasPassword() && store.lockEnabled) unlocked = false
        suppressRelock = false
    }

    // ---------- helpers UI v2.2 ----------
    fun tv(text: String, size: Float = 16f, color: Int = pal.text, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            fontFeatureSettings = "tnum"
            if (ar) textDirection = View.TEXT_DIRECTION_RTL
        }
    fun bg(color: Int, radius: Int = 16, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }
    fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = bg(pal.card, 16, pal.border)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, dp(6), 0, dp(6)) }
        if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    fun btn(text: String, primary: Boolean = false, danger: Boolean = false,
            primaryColor: Int? = null, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text; isAllCaps = false; textSize = 15f
            fontFeatureSettings = "tnum"; stateListAnimator = null
            background = when {
                primary -> bg(primaryColor ?: pal.accent, 14)
                danger -> bg(Color.TRANSPARENT, 14, pal.danger)
                else -> bg(pal.field, 14, pal.border)
            }
            setTextColor(when {
                primary && primaryColor != null -> Color.WHITE
                primary -> pal.onAccent; danger -> pal.danger; else -> pal.text })
            setPadding(dp(14), dp(8), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
            setOnClickListener { onClick() }
        }
    fun fullBtn(text: String, primary: Boolean = true, danger: Boolean = false, onClick: () -> Unit): Button =
        btn(text, primary, danger, null, onClick).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(0, dp(6), 0, dp(6)) }
        }
    /** Bouton pleine largeur couleur imposée (violet écrans d'entrée v2.11). */
    fun fullBtnColor(text: String, color: Int, onClick: () -> Unit): Button =
        btn(text, true, primaryColor = color, onClick = onClick).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(0, dp(6), 0, dp(6)) }
            setPadding(dp(14), dp(13), dp(14), dp(13))
        }
    /** Bouton texte discret (danger = texte rouge sans fond, ex. reset). */
    fun textBtn(text: String, color: Int = pal.accent, onClick: () -> Unit): TextView =
        tv(text, 15f, color, true).apply {
            setPadding(dp(10), dp(10), dp(10), dp(10)); gravity = Gravity.CENTER
            isClickable = true; isFocusable = true
            setOnClickListener { onClick() }
        }
    fun input(hint: String, value: String = "", numeric: Boolean = false): EditText = EditText(this).apply {
        this.hint = hint; setText(value); textSize = 16f; setTextColor(pal.text)
        setHintTextColor(pal.disabled); background = bg(pal.field, 12, pal.border)
        setPadding(dp(14), dp(11), dp(14), dp(11)); fontFeatureSettings = "tnum"
        if (numeric) inputType = InputType.TYPE_CLASS_NUMBER
        if (ar) textDirection = View.TEXT_DIRECTION_RTL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, dp(4), 0, dp(4)) }
    }
    /** Champ mot de passe avec œil afficher/masquer (icône filaire, jamais d'emoji). */
    /** numericKeyboard=true (mot de passe 100 % chiffres) : pavé numérique Samsung
     *  seulement. false : clavier complet chiffres + lettres. Création = toujours complet. */
    fun passwordField(hint: String, value: String = "", numericKeyboard: Boolean = false): Pair<LinearLayout, EditText> {
        val e = input(hint, value).apply {
            inputType = if (numericKeyboard)
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        var shown = false
        val eye = FrameLayout(this).apply {
            contentDescription = t("showPassword"); isClickable = true; isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(48))
        }
        fun drawEye() {
            eye.removeAllViews()
            eye.addView(IconView(this, if (shown) "eyeOff" else "eye", pal.muted),
                FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            eye.contentDescription = t(if (shown) "hidePassword" else "showPassword")
        }
        drawEye()
        eye.setOnClickListener {
            shown = !shown
            val sel = e.selectionStart
            e.inputType = if (numericKeyboard) {
                if (shown) InputType.TYPE_CLASS_NUMBER
                else InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            } else InputType.TYPE_CLASS_TEXT or
                if (shown) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                else InputType.TYPE_TEXT_VARIATION_PASSWORD
            e.setSelection(sel.coerceIn(0, e.text.length))
            drawEye()
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = bg(pal.field, 12, pal.border)
            setPadding(dp(4), 0, dp(2), 0)
            if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(0, dp(4), 0, dp(4)) }
        }
        e.background = null
        wrap.addView(e); wrap.addView(eye)
        return wrap to e
    }
    fun row(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    fun col(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    fun icon(kind: String, sizeDp: Int, color: Int): IconView = IconView(this, kind, color).apply {
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }
    /** Ligne à cocher : case arrondie dessinée, titre barré/atténué si coché. */
    fun checkRow(label: String, sub: String?, checked: Boolean, onToggle: (Boolean) -> Unit): LinearLayout {
        val r = row(); r.setPadding(dp(2), dp(8), dp(2), dp(8))
        r.isClickable = true; r.isFocusable = true
        val box = CheckView(this, checked, pal.accent, pal.border, pal.onAccent).apply {
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
                .apply { marginEnd = dp(12) }
        }
        val texts = col()
        texts.addView(tv(label, 16f, if (checked) pal.muted else pal.text).apply {
            if (checked) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        })
        if (!sub.isNullOrBlank()) texts.addView(tv(sub, 13f, pal.muted))
        r.addView(box)
        r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.setOnClickListener { haptic(r); onToggle(!checked) }
        return r
    }
    fun spinner(items: List<String>, selected: Int): Spinner = Spinner(this).apply {
        adapter = object : ArrayAdapter<String>(this@MainActivity,
            android.R.layout.simple_spinner_item, items) {
            override fun getView(pos: Int, convert: View?, parent: ViewGroup): View =
                (super.getView(pos, convert, parent) as TextView).apply {
                    setTextColor(pal.text); textSize = 16f; fontFeatureSettings = "tnum"
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    if (ar) textDirection = View.TEXT_DIRECTION_RTL
                }
            override fun getDropDownView(pos: Int, convert: View?, parent: ViewGroup): View =
                (super.getDropDownView(pos, convert, parent) as TextView).apply {
                    setTextColor(pal.text); setBackgroundColor(pal.card); textSize = 16f
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    if (ar) textDirection = View.TEXT_DIRECTION_RTL
                }
        }
        if (items.isNotEmpty()) setSelection(selected.coerceIn(0, items.size - 1))
        background = bg(pal.field, 12, pal.border)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, dp(4), 0, dp(4)) }
    }
    fun switchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val r = row(); r.setPadding(0, dp(6), 0, dp(6))
        r.addView(tv(label, 16f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(Switch(this).apply {
            isChecked = on
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(pal.onAccent, pal.muted))
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(pal.accent, pal.track))
            setOnCheckedChangeListener { _, v -> onChange(v) }
        })
        return r
    }
    /** Bandeau d'information ambre (fond translucide, contour ambre). */
    fun amberBanner(text: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = bg(Color.argb(26, Color.red(pal.accent2), Color.green(pal.accent2), Color.blue(pal.accent2)),
            12, pal.accent2)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, dp(6), 0, dp(6)) }
        addView(tv(text, 13f, pal.text), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
    fun badge(text: String, color: Int): TextView = tv(text, 13f, color, true).apply {
        background = bg(Color.argb(31, Color.red(color), Color.green(color), Color.blue(color)), 999)
        setPadding(dp(10), dp(3), dp(10), dp(3)); gravity = Gravity.CENTER
    }
    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    fun styleDialog(d: AlertDialog) {
        d.window?.setBackgroundDrawable(bg(pal.card, 16, pal.border))
        d.findViewById<TextView>(android.R.id.title)?.setTextColor(pal.text)
        d.findViewById<TextView>(android.R.id.message)?.setTextColor(pal.muted)
        d.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(pal.accent)
        d.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(pal.muted)
    }
    fun confirm(title: String, msg: String, action: () -> Unit) {
        val d = AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton(t("ok")) { _, _ -> action() }
            .setNegativeButton(t("cancel"), null).create()
        d.show(); styleDialog(d)
    }
    fun promptText(title: String, initial: String, action: (String) -> Unit) {
        val e = input(title, initial)
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0)
            addView(e)
        }
        val d = AlertDialog.Builder(this).setTitle(title).setView(wrap)
            .setPositiveButton(t("save")) { _, _ -> val v = e.text.toString().trim(); if (v.isNotEmpty()) action(v) }
            .setNegativeButton(t("cancel"), null).create()
        d.show(); styleDialog(d)
    }
    fun pickTime(current: String, action: (String) -> Unit) {
        val p = current.split(":")
        val themeRes = if (pal.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert
            else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        val d = TimePickerDialog(this, themeRes, { _, h, m -> action("%02d:%02d".format(h, m)) },
            p.getOrNull(0)?.toIntOrNull() ?: 6, p.getOrNull(1)?.toIntOrNull() ?: 0,
            store.pBool("time24h", true))
        d.show(); styleDialog(d)
    }
    fun fmtDate(d: LocalDate): String =
        d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale()))
    fun fmtDateShort(d: LocalDate): String =
        d.format(DateTimeFormatter.ofPattern("EEE d MMM", locale()))
    /** Barre de progression fine (6dp par défaut). */
    fun progressBar(pct: Int, heightDp: Int = 6, color: Int = pal.accent, trackColor: Int = pal.track): View {
        val outer = FrameLayout(this).apply {
            background = bg(trackColor, 999)
            if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp))
                .apply { setMargins(0, dp(6), 0, dp(6)) }
        }
        val inner = View(this).apply { background = bg(color, 999) }
        outer.addView(inner, FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT))
        outer.post {
            val w = (outer.width * pct.coerceIn(0, 100) / 100)
            inner.layoutParams = FrameLayout.LayoutParams(
                if (pct > 0) w.coerceAtLeast(dp(heightDp)) else 0,
                ViewGroup.LayoutParams.MATCH_PARENT)
            if (ar) inner.layoutParams = (inner.layoutParams as FrameLayout.LayoutParams)
                .apply { gravity = Gravity.END }
        }
        return outer
    }
    /**
     * Menu ⋮ stylé aux couleurs du thème (v2.4) : dialogue pal.card/pal.border,
     * texte pal.text, action Supprimer en pal.danger. Remplace le PopupMenu
     * système clair, incohérent en thème sombre. Actions inchangées.
     */
    fun dotsButton(items: List<Pair<String, () -> Unit>>): FrameLayout =
        FrameLayout(this).apply {
            contentDescription = t("options"); isClickable = true; isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            addView(icon("dots", 22, pal.muted),
                FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            setOnClickListener {
                val menuCol = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                lateinit var dialog: AlertDialog
                for ((label, action) in items) {
                    val danger = label == t("delete")
                    menuCol.addView(tv(label, 16f, if (danger) pal.danger else pal.text).apply {
                        setPadding(dp(16), dp(14), dp(16), dp(14))
                        isClickable = true; isFocusable = true; contentDescription = label
                        setOnClickListener { dialog.dismiss(); action() }
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT))
                }
                dialog = AlertDialog.Builder(this@MainActivity).setView(menuCol).create()
                dialog.show(); styleDialog(dialog)
            }
        }
    fun gearButton(): FrameLayout = FrameLayout(this).apply {
        contentDescription = t("settings"); isClickable = true; isFocusable = true
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        addView(icon("gear", 24, pal.muted), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        setOnClickListener { openSettings() }
    }
    /** En-tête d'écran : titre (+ badge optionnel) et engrenage au bout (droite FR, gauche AR) en compact. */
    fun header(parent: LinearLayout, title: String, sub: String? = null, badgeText: String? = null, showAvatar: Boolean = false) {
        val r = row()
        if (showAvatar) r.addView(avatarView(36) { openSettings("profile") }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) }
        })
        val texts = col()
        val titleRow = row()
        titleRow.addView(tv(title, 26f, pal.text, true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (badgeText != null) titleRow.addView(badge(badgeText, pal.accent).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = dp(10) }
        })
        texts.addView(titleRow)
        if (sub != null) texts.addView(tv(sub, 14f, pal.muted))
        r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (compact && tab != "settings") r.addView(gearButton())
        parent.addView(r)
    }
    /** Sous-onglets en pilules (Plan : Semaine/Objectifs ; Bilan : Bilan/Sommeil). */
    fun subTabs(parent: LinearLayout, items: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
        if (items.size <= 1) return // module masqué : écran direct, pas de sous-onglet unique
        val r = row(); r.setPadding(0, dp(10), 0, dp(2))
        for ((key, label) in items) {
            val selected = key == current
            val pill = tv(label, 15f, if (selected) pal.onAccent else pal.muted, selected).apply {
                background = if (selected) bg(pal.accent, 999) else bg(pal.field, 999, pal.border)
                setPadding(dp(16), dp(7), dp(16), dp(7)); gravity = Gravity.CENTER
                isClickable = true; isFocusable = true
                setOnClickListener { onPick(key) }
            }
            r.addView(pill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginEnd = dp(8) })
        }
        parent.addView(r)
    }

    // ---------- calculs (inchangés) ----------
    fun plannedHabits(date: LocalDate): List<JSONObject> = store.habits().filter {
        val created = try { LocalDate.parse(it.optString("created")) } catch (e: Exception) { store.startDate }
        !date.isBefore(created) && !date.isBefore(store.startDate)
    }
    fun scoreOn(date: LocalDate): Int {
        val planned = plannedHabits(date)
        val checked = store.checkedIds(date)
        return Logic.dayScore(planned.count { checked.contains(it.optInt("id")) }, planned.size)
    }
    fun successDays(from: LocalDate, to: LocalDate): Set<LocalDate> {
        val out = mutableSetOf<LocalDate>(); var d = from
        while (!d.isAfter(to)) {
            if (plannedHabits(d).isNotEmpty() && scoreOn(d) >= store.pInt("threshold", 70)) out.add(d)
            d = d.plusDays(1)
        }
        return out
    }
    fun monthDates(monthStart: LocalDate): List<LocalDate> {
        val end = monthStart.plusMonths(1).minusDays(1)
        val today = LocalDate.now()
        val last = if (end.isAfter(today)) today else end
        val out = mutableListOf<LocalDate>(); var d = monthStart
        while (!d.isAfter(last)) { out.add(d); d = d.plusDays(1) }
        return out
    }

    // ---------- coquille responsive ----------
    fun centeredColumn(maxWidthDp: Int, padH: Int = 16, subtractRail: Boolean = false): LinearLayout {
        val available = if (subtractRail && !compact) widthDp - 84 else widthDp
        val w = minOf(available, maxWidthDp)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(padH), dp(14), dp(padH), dp(20))
            if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
            layoutParams = FrameLayout.LayoutParams(dp(w), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL)
        }
    }
    /** v2.6 : barres système assorties au thème (fond + icônes sombres/claires). */
    fun syncSystemBars() {
        try { syncSystemBarsInternal() } catch (e: Throwable) { /* barres jamais bloquantes */ }
    }
    private fun syncSystemBarsInternal() {
        if (!::store.isInitialized) return
        val p = pal
        window.statusBarColor = p.bg
        window.navigationBarColor = p.bg
        if (Build.VERSION.SDK_INT >= 30) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (p.dark) 0 else mask, mask)
        } else {
            // API 26-29 : icônes sombres sur fond clair
            @Suppress("DEPRECATION")
            var flags = window.decorView.systemUiVisibility
            @Suppress("DEPRECATION")
            flags = if (!p.dark) flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    else flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            if (Build.VERSION.SDK_INT >= 26) {
                @Suppress("DEPRECATION")
                flags = if (!p.dark) flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                        else flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            }
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }
    }
    fun show() {
        try { showInternal() } catch (e: Throwable) { showFallback(e) }
    }
    private fun showInternal() {
        syncSystemBars()
        if (::store.isInitialized && store.pBool("keepScreenOn", false))
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.layoutDirection = if (ar) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        when (SecurityGate.screen(store.pBool("onboarded"), store.hasPassword(), store.lockEnabled, unlocked)) {
            SecurityGate.Screen.ONBOARDING -> { lastScrollView = null; lastScrollKey = "onboarding"; setContentWithInsets(onboardingScreen()); return }
            SecurityGate.Screen.CREATE_PASSWORD -> { lastScrollView = null; lastScrollKey = "createPassword"; setContentWithInsets(securityCreateScreen()); return }
            SecurityGate.Screen.LOCK -> { lastScrollView = null; lastScrollKey = "lock"; setContentWithInsets(lockScreen()); return }
            SecurityGate.Screen.APP -> { curFirst = null; curLast = null; curPw = null; curPw2 = null; curHabits = emptyList() }
        }
        // v2.4 : modules désactivés = navigation corrigée avant tout rendu
        tab = Logic.resolveTab(tab, store.pBool("modTasks", true))
        if (prevTab == "tasks" && !store.pBool("modTasks", true)) prevTab = "today"
        planSub = Logic.resolvePlanSub(planSub, store.pBool("modGoals", true))
        bilanSub = Logic.resolveBilanSub(bilanSub, store.pBool("modSleep", true))
        // v2.6 : même écran (thème/disposition/langue changés) = défilement conservé ;
        // écran différent = ouverture en haut. La clé exclut thème et disposition.
        val screenKey = Logic.screenKey(tab, settingsPage, planSub, bilanSub)
        val savedY = if (screenKey == lastScrollKey) (lastScrollView?.scrollY ?: lastScrollY) else 0
        // formulaires 15/16 : maxWidth 680 centré ; autres écrans plafonnés à 1100
        val content = centeredColumn(if (tab == "settings") 680 else 1100, subtractRail = true)
        when (tab) {
            "plan" -> if (planSub == "goals") goalsScreen(content) else weekScreen(content)
            "tasks" -> tasksScreen(content)
            "bilan" -> if (bilanSub == "sleep") sleepScreen(content) else dashboardScreen(content)
            "settings" -> settingsScreen(content)
            else -> todayScreen(content)
        }
        val scroll = ScrollView(this).apply { setBackgroundColor(pal.bg); isFillViewport = true }
        val frame = FrameLayout(this)
        frame.addView(content)
        scroll.addView(frame, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val root = LinearLayout(this).apply {
            orientation = if (compact) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            setBackgroundColor(pal.bg)
            if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        if (compact) {
            root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            root.addView(bottomNav())
        } else {
            // rail vertical : gauche en FR, droite en AR (layoutDirection RTL inverse l'ordre)
            root.addView(navRail(), LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.MATCH_PARENT))
            root.addView(scroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        setContentWithInsets(root)
        lastScrollView = scroll; lastScrollKey = screenKey; lastScrollY = savedY
        if (savedY > 0) scroll.post { scroll.scrollTo(0, savedY) }
    }
    fun navItems(): List<Triple<String, String, String>> {
        val all = listOf(
            Triple("today", "home", t("today")),
            Triple("plan", "plan", t("plan")),
            Triple("tasks", "tasks", t("tasks")),
            Triple("bilan", "bilan", t("dashboard")))
        val visible = Logic.visibleTabs(store.pBool("modTasks", true))
        return all.filter { it.first in visible }
    }
    fun planSubItems(): List<Pair<String, String>> =
        Logic.planSubTabs(store.pBool("modGoals", true))
            .map { it to t(if (it == "goals") "goals" else "week") }
    fun bilanSubItems(): List<Pair<String, String>> =
        Logic.bilanSubTabs(store.pBool("modSleep", true))
            .map { it to t(if (it == "sleep") "sleep" else "dashboard") }
    fun navItem(key: String, iconKind: String, label: String, vertical: Boolean): LinearLayout {
        val active = tab == key
        val color = if (active) pal.accent else pal.muted
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(2), dp(7), dp(2), dp(5))
            isClickable = true; isFocusable = true; contentDescription = label
            addView(icon(iconKind, 24, color))
            addView(tv(label, 12f, color, active).apply {
                gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            })
            // point indicateur sous l'onglet actif
            addView(View(this@MainActivity).apply {
                background = bg(if (active) pal.accent else Color.TRANSPARENT, 999)
                layoutParams = LinearLayout.LayoutParams(dp(5), dp(5)).apply { topMargin = dp(3) }
            })
            setOnClickListener { tab = key; show() }
        }
    }
    fun bottomNav(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setBackgroundColor(pal.card)
            setPadding(dp(4), dp(4), dp(4), dp(6))
            if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        for ((key, kind, label) in navItems())
            bar.addView(navItem(key, kind, label, false),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return bar
    }
    fun navRail(): View {
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(pal.card)
            setPadding(dp(6), dp(16), dp(6), dp(12))
            if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        rail.addView(tv("R7", 20f, pal.accent, true).apply { gravity = Gravity.CENTER_HORIZONTAL })
        rail.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(24)) })
        for ((key, kind, label) in navItems()) {
            rail.addView(navItem(key, kind, label, true),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { setMargins(0, dp(4), 0, dp(4)) })
        }
        rail.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        // Réglages en bas du rail
        val active = tab == "settings"
        val color = if (active) pal.accent else pal.muted
        rail.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(2), dp(7), dp(2), dp(5))
            isClickable = true; isFocusable = true; contentDescription = t("settings")
            addView(icon("gear", 24, color))
            addView(tv(t("settings"), 12f, color, active).apply {
                gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            })
            setOnClickListener { openSettings() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return rail
    }


    // ---------- photo de profil locale (avatar.jpg interne, zéro permission) ----------
    fun avatarView(sizeDp: Int, ringColor: Int? = null, onTap: (() -> Unit)? = null): FrameLayout {
        val frame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (ringColor != null) pal.card else pal.field)
                setStroke(dp(if (ringColor != null) 2 else 1), ringColor ?: pal.border)
            }
            if (ringColor != null) elevation = dp(6).toFloat() // léger halo émeraude (ombre)
            contentDescription = t("profilePhoto")
            if (onTap != null) { isClickable = true; isFocusable = true; setOnClickListener { onTap() } }
        }
        val bmp = if (store.hasAvatar()) try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeFile(store.avatarFile().absolutePath, opts)
        } catch (e: Throwable) { null } else null
        if (bmp != null) {
            val img = ImageView(this).apply {
                setImageBitmap(bmp); scaleType = ImageView.ScaleType.CENTER_CROP
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
                clipToOutline = true
            }
            val inset = if (ringColor != null) dp(3) else dp(1)
            frame.addView(img, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                setMargins(inset, inset, inset, inset) })
        } else {
            frame.addView(tv(Logic.initials(store.pStr("firstName"), store.pStr("lastName")),
                (sizeDp * 0.36f), pal.accent, true).apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        }
        return frame
    }
    fun chooseAvatarPhoto() {
        suppressRelock = true
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"
        }
        startActivityForResult(intent, 43)
    }
    fun avatarDialog() {
        val items = if (store.hasAvatar())
            arrayOf(t("choosePhoto"), t("removePhoto")) else arrayOf(t("choosePhoto"))
        val d = AlertDialog.Builder(this).setTitle(t("profilePhoto"))
            .setItems(items) { _, which ->
                if (which == 0) chooseAvatarPhoto()
                else { store.deleteAvatar(); toast(t("photoRemoved")); show() }
            }
            .setNegativeButton(t("cancel"), null).create()
        d.show(); styleDialog(d)
    }
    /** Décode (inSampleSize), corrige la rotation EXIF, recadre carré 256x256, JPEG 85 interne. */
    fun saveAvatarFrom(uri: Uri): Boolean {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 512 && bounds.outHeight / (sample * 2) >= 512) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return false
            try {
                val exif = contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
                val deg = when (exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
                if (deg != 0f) {
                    val m = Matrix().apply { postRotate(deg) }
                    bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                }
            } catch (e: Exception) { /* EXIF illisible : image gardée telle quelle */ }
            val side = minOf(bmp.width, bmp.height)
            val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
            val scaled = Bitmap.createScaledBitmap(square, 256, 256, true)
            FileOutputStream(store.avatarFile()).use {
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, it)
            }
            store.setProfile("avatarPath", "avatar.jpg")
            true
        } catch (e: Throwable) { false }
    }

    // ---------- biométrie téléphone (native Android, uniquement au tap) ----------
    // L'app n'enregistre ni empreinte ni visage : BiometricPrompt du téléphone.
    // Empreinte Samsung = STRONG ; visage Samsung = généralement WEAK.
    private fun hasFeature(feature: String): Boolean = try {
        packageManager.hasSystemFeature(feature)
    } catch (e: Throwable) { false }
    private fun canAuthenticateResult(authenticator: Int): Int? {
        if (Build.VERSION.SDK_INT < 28) return null
        return try {
            val manager = getSystemService(BiometricManager::class.java) ?: return null
            if (Build.VERSION.SDK_INT >= 30) manager.canAuthenticate(authenticator)
            else @Suppress("DEPRECATION") manager.canAuthenticate()
        } catch (e: Throwable) { null }
    }
    private fun weakAvailability(hasFeature: Boolean) = Logic.biometricAvailability(
        canAuthenticateResult(BiometricManager.Authenticators.BIOMETRIC_WEAK), hasFeature)
    private fun strongAvailability(hasFeature: Boolean) = Logic.biometricAvailability(
        canAuthenticateResult(BiometricManager.Authenticators.BIOMETRIC_STRONG), hasFeature)
    fun fingerprintAvailability(): Logic.BiometricAvailability {
        val hasFp = hasFeature(PackageManager.FEATURE_FINGERPRINT)
        if (!hasFp) return Logic.BiometricAvailability.NO_HARDWARE
        val strong = strongAvailability(true)
        if (strong == Logic.BiometricAvailability.AVAILABLE) return strong
        // Repli WEAK seulement s'il n'y a pas de visage matériel qui expliquerait
        // un succès WEAK (sinon on confondrait visage enrôlé et empreinte).
        return if (!hasFeature(PackageManager.FEATURE_FACE)) weakAvailability(true) else strong
    }
    fun faceAvailability(): Logic.BiometricAvailability =
        weakAvailability(hasFeature(PackageManager.FEATURE_FACE))
    fun biometricAvailable(): Boolean =
        fingerprintAvailability() == Logic.BiometricAvailability.AVAILABLE
    fun faceAvailable(): Boolean =
        faceAvailability() == Logic.BiometricAvailability.AVAILABLE
    fun openPhoneSecuritySettings() {
        try {
            suppressRelock = true; refreshAfterPhoneSettings = true
            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        } catch (e: Throwable) {
            try {
                suppressRelock = true; refreshAfterPhoneSettings = true
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (e2: Throwable) { toast(t("faceUnavailable")) }
        }
    }
    /** N'est appelée QUE depuis un tap Empreinte/Visage. Jamais automatiquement. */
    fun authenticateBiometric(kind: String, onSuccess: () -> Unit, onFail: () -> Unit) {
        val isFace = kind == "face"
        val available = if (isFace) faceAvailable() else biometricAvailable()
        if (!available) { onFail(); return }
        try {
            val builder = BiometricPrompt.Builder(this)
                .setTitle(t("biometricTitle"))
                .setSubtitle(t(if (isFace) "faceSubtitle" else "biometricSubtitle"))
                .setConfirmationRequired(false)
                .setNegativeButton(t("biometricNegative"), mainExecutor) { _, _ -> onFail() }
            if (Build.VERSION.SDK_INT >= 30) {
                val authenticator = if (isFace) {
                    if (Logic.faceAuthenticator(faceAvailability()) == "weak")
                        BiometricManager.Authenticators.BIOMETRIC_WEAK else null
                } else when (Logic.fingerprintAuthenticator(
                    strongAvailability(hasFeature(PackageManager.FEATURE_FINGERPRINT)),
                    weakAvailability(hasFeature(PackageManager.FEATURE_FINGERPRINT)),
                    hasFeature(PackageManager.FEATURE_FACE))) {
                    "strong" -> BiometricManager.Authenticators.BIOMETRIC_STRONG
                    "weak" -> BiometricManager.Authenticators.BIOMETRIC_WEAK
                    else -> null
                }
                if (authenticator == null) { onFail(); return }
                builder.setAllowedAuthenticators(authenticator)
            }
            builder.build().authenticate(CancellationSignal(), mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { onSuccess() }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) { onFail() }
                    override fun onAuthenticationFailed() { /* l'invite Samsung reste ouverte, nouvel essai possible */ }
                })
        } catch (e: Throwable) { onFail() }
    }
    /** Rond biométrie : contour émeraude, icône filaire, à taper, jamais automatique. */
    fun biometricButton(kind: String, label: String, ringColor: Int? = null,
                        onTap: () -> Unit): LinearLayout {
        val rc = ringColor ?: pal.accent
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(16), dp(8), dp(4))
            if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val b = FrameLayout(this).apply {
            contentDescription = label; isClickable = true; isFocusable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT)
                setStroke(dp(2), rc)
            }
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
                .apply { gravity = Gravity.CENTER_HORIZONTAL }
            addView(icon(kind, 38, rc),
                FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
            setOnClickListener { onTap() }
        }
        col.addView(b)
        col.addView(tv(label, 14f, pal.muted).apply { gravity = Gravity.CENTER_HORIZONTAL })
        return col
    }
    fun fingerprintButton(ringColor: Int? = null, onTap: () -> Unit): LinearLayout =
        biometricButton("fingerprint", t("useFingerprint"), ringColor, onTap)

    // ---------- 08 · verrouillage : centré maxWidth 420, mot de passe OU empreinte ----------
    fun lockScreen(): View {
        val scroll = ScrollView(this).apply { setBackgroundColor(pal.bg); isFillViewport = true }
        val frame = FrameLayout(this)
        val c = centeredColumn(420, 20)
        c.setPadding(dp(20), dp(48), dp(20), dp(24))
        frame.addView(c)
        scroll.addView(frame, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // 3 · Déverrouillage (maquette) : photo 96dp anneau émeraude, nom, cadenas
        val avatarWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(112), dp(112))
                .apply { gravity = Gravity.CENTER_HORIZONTAL; setMargins(0, dp(18), 0, dp(16)) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(28, 46, 230, 166)) // halo émeraude léger
            }
            addView(avatarView(96, ringColor = entryEmeraldFill),
                FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER))
        }
        c.addView(avatarWrap)
        val fullName = (store.pStr("firstName") + " " + store.pStr("lastName")).trim()
        if (fullName.isNotBlank()) c.addView(tv(fullName, 24f, pal.text, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        val lockSub = row(); lockSub.gravity = Gravity.CENTER
        lockSub.setPadding(0, dp(6), 0, dp(20))
        lockSub.addView(icon("lock", 15, pal.muted))
        lockSub.addView(tv("  " + t("lockTitle"), 15f, pal.muted))
        c.addView(lockSub)
        val card = col(); c.addView(card)
        // v2.10 : chiffres seulement -> pavé numérique ; sinon (ou inconnu) clavier complet
        val (pwWrap, pw) = passwordField(t("password"), numericKeyboard = store.passwordNumeric == true)
        card.addView(pwWrap)
        val error = tv("", 14f, pal.danger); card.addView(error)
        card.addView(fullBtnColor(t("unlock"), entryViolet) {
            if (store.verifyPassword(pw.text.toString())) {
                store.rememberPasswordType(pw.text.toString()) // prochaine ouverture : bon clavier
                lockAttempts = 0; unlocked = true; show()
            } else {
                lockAttempts++
                pw.setText("")
                error.text = t("wrongPassword") + " " + t("attempts").format(lockAttempts)
            }
        })
        val showFingerprint = Logic.showBiometricButton(store.biometricEnabled, fingerprintAvailability())
        val showFace = Logic.showBiometricButton(store.faceEnabled, faceAvailability())
        if (showFingerprint || showFace) {
            val bioRow = row(); bioRow.gravity = Gravity.CENTER
            if (showFingerprint) bioRow.addView(
                biometricButton("fingerprint", t("useFingerprint"), entryEmerald) {
                    authenticateBiometric("fingerprint",
                        onSuccess = { lockAttempts = 0; unlocked = true; show() },
                        onFail = { error.text = t("fingerprintFailed") })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (showFace) bioRow.addView(
                biometricButton("face", t("useFace"), entryEmerald) {
                    authenticateBiometric("face",
                        onSuccess = { lockAttempts = 0; unlocked = true; show() },
                        onFail = { error.text = t("faceFailed") })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(bioRow)
        }
        if (store.biometricEnabled && !showFingerprint)
            card.addView(tv(t("fingerprintUnavailable"), 13f, pal.muted))
        if (store.faceEnabled && !showFace)
            card.addView(tv(t(when (faceAvailability()) {
                Logic.BiometricAvailability.NONE_ENROLLED -> "faceNotEnrolled"
                Logic.BiometricAvailability.NO_HARDWARE -> "faceNoHardware"
                else -> "faceUnavailable"
            }), 13f, pal.muted))
        return scroll
    }

    // ---------- migration v2.0 -> sécurité : création du mot de passe, données conservées ----------
    fun securityCreateScreen(): View {
        val scroll = ScrollView(this).apply { setBackgroundColor(pal.bg); isFillViewport = true }
        val frame = FrameLayout(this)
        val c = centeredColumn(680, 18)
        frame.addView(c)
        scroll.addView(frame, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        c.addView(tv("R7 Winter Arc", 30f, pal.accent, true))
        c.addView(tv(t("securityCreateTitle"), 22f, pal.text, true))
        c.addView(tv(t("securityCreateText"), 15f, pal.muted))
        val langCard = card(); c.addView(langCard)
        langCard.addView(languagePills { show() })
        val card = card(); c.addView(card)
        val first = input(t("firstName"), store.pStr("firstName")); card.addView(first)
        val last = input(t("lastName"), store.pStr("lastName")); card.addView(last)
        card.addView(tv(t("createPassword"), 17f, pal.text, true))
        card.addView(tv(t("passwordHint"), 13f, pal.muted))
        val (pwWrap, pw) = passwordField(t("password")); card.addView(pwWrap)
        val (pw2Wrap, pw2) = passwordField(t("confirmPassword")); card.addView(pw2Wrap)
        card.addView(tv(t("passwordKeyboardHint"), 13f, pal.muted))
        val available = biometricAvailable()
        var useFingerprint = false
        if (available) {
            card.addView(switchRow(t("enableFingerprint"), false) { useFingerprint = it })
            card.addView(tv(t("fingerprintChoice"), 13f, pal.muted))
        } else {
            card.addView(tv(t("fingerprintUnavailable"), 13f, pal.muted))
        }
        val faceState = faceAvailability()
        var useFace = false
        if (faceState == Logic.BiometricAvailability.AVAILABLE) {
            card.addView(switchRow(t("enableFace"), false) { useFace = it })
            card.addView(tv(t("faceChoice"), 13f, pal.muted))
        } else if (faceState == Logic.BiometricAvailability.NONE_ENROLLED) {
            card.addView(tv(t("faceNotEnrolled"), 13f, pal.muted))
        }
        card.addView(amberBanner(t("faceSecurityNote")))
        card.addView(amberBanner(t("forgotWarning")))
        val error = tv("", 14f, pal.danger); card.addView(error)
        c.addView(fullBtn(t("saveSecurity")) {
            val fn = first.text.toString().trim(); val ln = last.text.toString().trim()
            val err = when {
                fn.isBlank() || ln.isBlank() -> t("nameRequired")
                Passwords.validate(pw.text.toString(), pw2.text.toString()) == "tooShort" -> t("passwordTooShort")
                Passwords.validate(pw.text.toString(), pw2.text.toString()) == "mismatch" -> t("passwordMismatch")
                else -> null
            }
            if (err != null) { error.text = err; return@fullBtn }
            store.profile.put("firstName", fn); store.profile.put("lastName", ln); store.save()
            store.setPassword(pw.text.toString())
            store.biometricEnabled = useFingerprint && available
            store.faceEnabled = useFace && faceAvailable()
            store.lockEnabled = true
            unlocked = true; lockAttempts = 0; show()
        })
        return scroll
    }

    /** Pilules Français / English / العربية (v2.12). */
    fun languagePills(entryStyle: Boolean = false, after: () -> Unit): LinearLayout {
        val r = row(); r.gravity = Gravity.CENTER
        for ((code, label) in listOf("fr" to "Français", "en" to "English", "ar" to "العربية")) {
            val selected = code == lang
            val pill = tv(label, 15f, when {
                selected && entryStyle -> Color.parseColor("#0B0D0F")
                selected -> pal.onAccent; else -> pal.muted }, selected).apply {
                background = if (selected) bg(if (entryStyle) entryEmeraldFill else pal.accent, 999)
                    else bg(pal.field, 999, pal.border)
                setPadding(dp(14), dp(8), dp(14), dp(8)); gravity = Gravity.CENTER
                isClickable = true; isFocusable = true
                setOnClickListener {
                    captureOnboarding()
                    store.setProfile("lang", code); after()
                }
            }
            r.addView(pill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
        }
        return r
    }

    // ---------- 01-07 · accueil premier lancement : tunnel 4 étapes ----------
    fun captureOnboarding() {
        curFirst?.let { obFirst = it.text.toString() }
        curLast?.let { obLast = it.text.toString() }
        curPw?.let { obPw = it.text.toString() }
        curPw2?.let { obPw2 = it.text.toString() }
        if (curHabits.isNotEmpty()) {
            val values = curHabits.map { it.text.toString() }
            if (obCustom) obCustomHabits = values else obListHabits = values
        }
    }
    fun onboardingScreen(): View {
        curFirst = null; curLast = null; curPw = null; curPw2 = null; curHabits = emptyList()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(pal.bg)
            if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val frame = FrameLayout(this)
        val c = centeredColumn(680, 18)
        frame.addView(c)
        scroll.addView(frame, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // marque + barre de progression fine (4 segments) ; étape 1 = maquette bienvenue
        if (obStep > 0) {
            val brand = row()
            brand.addView(badge("R7", pal.accent))
            brand.addView(tv("  " + t("app"), 15f, pal.text, true))
            c.addView(brand)
        }
        val prog = row(); prog.setPadding(0, dp(12), 0, dp(8))
        for (i in 0..3) {
            prog.addView(View(this).apply {
                background = bg(if (i <= obStep) entryEmeraldFill else pal.track, 999)
            }, LinearLayout.LayoutParams(0, dp(4), 1f).apply { marginEnd = if (i < 3) dp(6) else 0 })
        }
        c.addView(prog)
        if (obStep > 0) c.addView(tv(t("stepOf").format(obStep + 1, 4), 13f, pal.muted))

        when (obStep) {
            0 -> obWelcome(c)
            1 -> obIdentity(c)
            2 -> obRoutine(c)
            else -> obTimes(c)
        }
        if (obError.isNotEmpty()) c.addView(tv(obError, 14f, pal.danger))

        // Continuer fixe en bas (+ Retour dès l'étape 2)
        val bottomFrame = FrameLayout(this).apply { setBackgroundColor(pal.bg) }
        val bottom = centeredColumn(680, 18)
        bottom.setPadding(dp(18), dp(8), dp(18), dp(16))
        val btnRow = row()
        if (obStep > 0) {
            btnRow.addView(btn(t("back")) {
                captureOnboarding(); obError = ""; obStep--; show()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val continueLabel = when (obStep) { 0 -> t("startEntry"); 3 -> t("summary"); else -> t("continueNext") }
        btnRow.addView(btn(continueLabel, true, primaryColor = if (obStep == 0) entryViolet else null) { obContinue() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bottom.addView(btnRow)
        bottomFrame.addView(bottom)
        root.addView(bottomFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return root
    }
    fun obWelcome(c: LinearLayout) {
        // 2 · Bienvenue (maquette indigo) : badge R7, titre centré, pills langue, 3 étapes
        val badgeRow = row(); badgeRow.gravity = Gravity.CENTER
        badgeRow.setPadding(0, dp(26), 0, dp(14))
        badgeRow.addView(tv("R7", 16f, entryEmerald, true).apply {
            background = bg(pal.card, 999, entryViolet)
            setPadding(dp(18), dp(6), dp(18), dp(6)); gravity = Gravity.CENTER
        })
        c.addView(badgeRow)
        c.addView(tv(t("welcome"), 32f, pal.text, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(6), 0, dp(6), dp(8))
        })
        c.addView(tv(t("welcomeDiscipline"), 16f, pal.muted).apply {
            gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(8), 0, dp(8), dp(18))
        })
        c.addView(languagePills(entryStyle = true) { show() })
        val steps = card(); c.addView(steps)
        val stepItems = listOf(
            "user" to t("welcomeStep1"), "plan" to t("welcomeStep2"), "clock" to t("welcomeStep3"))
        stepItems.forEachIndexed { idx, (kind, label) ->
            val r = row(); r.setPadding(dp(2), dp(11), dp(2), dp(11))
            r.addView(icon(kind, 20, pal.muted).apply {
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(12) }
            })
            r.addView(tv(label, 15f, pal.text),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(icon("check", 18, entryEmerald))
            steps.addView(r)
            if (idx < stepItems.size - 1) steps.addView(View(this).apply {
                setBackgroundColor(pal.border)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            })
        }
    }
    fun obIdentity(c: LinearLayout) {
        c.addView(tv(t("identityTitle"), 24f, pal.text, true).apply { setPadding(0, dp(14), 0, dp(4)) })
        val card = card(); c.addView(card)
        val first = input(t("firstName"), obFirst); card.addView(first); curFirst = first
        val last = input(t("lastName"), obLast); card.addView(last); curLast = last
        card.addView(tv(t("createPassword"), 16f, pal.text, true).apply { setPadding(0, dp(10), 0, 0) })
        card.addView(tv(t("passwordHint"), 13f, pal.muted))
        val (pwWrap, pw) = passwordField(t("password"), obPw); card.addView(pwWrap); curPw = pw
        val (pw2Wrap, pw2) = passwordField(t("confirmPassword"), obPw2); card.addView(pw2Wrap); curPw2 = pw2
        card.addView(tv(t("passwordKeyboardHint"), 13f, pal.muted))
        if (biometricAvailable()) {
            card.addView(switchRow(t("enableFingerprint"), obFingerprint) { obFingerprint = it })
            card.addView(tv(t("fingerprintChoice"), 13f, pal.muted))
        } else {
            card.addView(tv(t("fingerprintUnavailable"), 13f, pal.muted))
        }
        when (faceAvailability()) {
            Logic.BiometricAvailability.AVAILABLE -> {
                card.addView(switchRow(t("enableFace"), obFace) { obFace = it })
                card.addView(tv(t("faceChoice"), 13f, pal.muted))
            }
            Logic.BiometricAvailability.NONE_ENROLLED ->
                card.addView(tv(t("faceNotEnrolled"), 13f, pal.muted))
            else -> { }
        }
        card.addView(amberBanner(t("faceSecurityNote")))
        card.addView(amberBanner(t("forgotWarning")))
    }
    fun obRoutine(c: LinearLayout) {
        c.addView(tv(t("routineStepTitle"), 24f, pal.text, true).apply { setPadding(0, dp(14), 0, dp(4)) })
        c.addView(tv(t("routineChoice"), 15f, pal.muted))
        // 03 · deux cartes sélectionnables, bordure émeraude si choisies
        val modeRow = row()
        for ((custom, label, hint) in listOf(
            Triple(false, t("chooseFromList"), t("routineListHint")),
            Triple(true, t("decideMyself"), t("routineCustomHint")))) {
            val selected = obCustom == custom
            val mc = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = bg(pal.card, 16, if (selected) pal.accent else pal.border)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                isClickable = true; isFocusable = true
                if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
                setOnClickListener {
                    captureOnboarding(); obCustom = custom; obError = ""; show()
                }
            }
            mc.addView(tv(label, 16f, if (selected) pal.accent else pal.text, true))
            mc.addView(tv(hint, 13f, pal.muted))
            modeRow.addView(mc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = if (!custom) dp(8) else 0; setMargins(0, dp(6), if (!custom) dp(8) else 0, dp(6)) })
        }
        c.addView(modeRow)
        if (!obCustom) {
            val card = card(); c.addView(card)
            card.addView(tv(t("objective"), 15f, pal.text, true))
            val objSpin = spinner(Templates.objectives.map { Templates.objectiveLabel(it, lang) }, obObjectiveIdx)
            card.addView(objSpin)
            card.addView(tv(t("level"), 15f, pal.text, true))
            val lvlSpin = spinner(Templates.levels.map { Templates.levelLabel(it, lang) }, obLevelIdx)
            card.addView(lvlSpin)
            objSpin.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (pos != obObjectiveIdx) {
                        obObjectiveIdx = pos; obListHabits = null; show()
                    }
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            lvlSpin.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { obLevelIdx = pos }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        } else {
            val card = card(); c.addView(card)
            card.addView(tv(t("level"), 15f, pal.text, true))
            val lvlSpin = spinner(Templates.levels.map { Templates.levelLabel(it, lang) }, obLevelIdx)
            card.addView(lvlSpin)
            lvlSpin.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { obLevelIdx = pos }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        // 04/05 · 7 champs numérotés, espacement 10, stylo discret ; exemples gris en mode libre
        val habCard = card(); c.addView(habCard)
        habCard.addView(tv(t("habits"), 17f, pal.text, true))
        val examples = Templates.forObjective("discipline")
        val templates = Templates.forObjective(Templates.objectives[obObjectiveIdx.coerceIn(0, Templates.objectives.size - 1)])
        val inputs = mutableListOf<EditText>()
        for (i in 0 until 7) {
            val r = row(); r.setPadding(0, dp(5), 0, dp(5))
            r.addView(tv("${i + 1}", 14f, pal.muted, true).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(dp(26), ViewGroup.LayoutParams.WRAP_CONTENT))
            val e = if (obCustom) {
                val ex = examples[i].title(lang)
                input(t("habitExample").format(ex), obCustomHabits.getOrElse(i) { "" })
            } else {
                val current = obListHabits?.getOrElse(i) { null }
                    ?: templates[i].title(lang)
                input("", current)
            }
            e.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            inputs.add(e)
            r.addView(e)
            r.addView(icon("pencil", 18, pal.disabled).apply {
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginStart = dp(4) }
                contentDescription = t("editHabit")
                isClickable = true
                setOnClickListener { e.requestFocus(); e.setSelection(e.text.length) }
            })
            habCard.addView(r)
        }
        curHabits = inputs
    }
    fun obTimes(c: LinearLayout) {
        c.addView(tv(t("timesStepTitle"), 24f, pal.text, true).apply { setPadding(0, dp(14), 0, dp(4)) })
        // 06 · horaires en pilules + modules en switches
        val timeCard = card(); c.addView(timeCard)
        fun timeRow(label: String, value: () -> String, set: (String) -> Unit): LinearLayout {
            val r = row(); r.setPadding(0, dp(5), 0, dp(5))
            r.addView(tv(label, 16f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val pill = tv(fmtTime(value()), 16f, pal.text, true).apply {
                background = bg(pal.field, 999, pal.border)
                setPadding(dp(16), dp(7), dp(16), dp(7)); gravity = Gravity.CENTER
                isClickable = true; isFocusable = true
                setOnClickListener { pickTime(value()) { set(it); text = fmtTime(it) } }
            }
            r.addView(pill); return r
        }
        timeCard.addView(timeRow(t("wakeTime"), { obWake }) { obWake = it })
        timeCard.addView(timeRow(t("bedTime"), { obBed }) { obBed = it })
        timeCard.addView(timeRow(t("morningRem"), { obMorning }) { obMorning = it })
        timeCard.addView(timeRow(t("eveningRem"), { obEvening }) { obEvening = it })
        timeCard.addView(tv(t("start"), 15f, pal.text, true).apply { setPadding(0, dp(8), 0, 0) })
        val startSpin = spinner(listOf(t("startToday") + " · " + LocalDate.now(),
            t("startMonday") + " · " + Logic.nextMonday(LocalDate.now())), obStartIdx)
        timeCard.addView(startSpin)
        startSpin.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { obStartIdx = pos }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        val modCard = card(); c.addView(modCard)
        modCard.addView(tv(t("modules"), 17f, pal.text, true))
        modCard.addView(switchRow(t("tasks"), obModT) { obModT = it })
        modCard.addView(switchRow(t("sleep"), obModS) { obModS = it })
        modCard.addView(switchRow(t("goals"), obModG) { obModG = it })
    }
    fun obContinue() {
        captureOnboarding()
        when (obStep) {
            0 -> { obError = ""; obStep = 1; show() }
            1 -> {
                val err = when {
                    obFirst.isBlank() || obLast.isBlank() -> t("nameRequired")
                    Passwords.validate(obPw, obPw2) == "tooShort" -> t("passwordTooShort")
                    Passwords.validate(obPw, obPw2) == "mismatch" -> t("passwordMismatch")
                    else -> null
                }
                if (err != null) { obError = err; show() } else { obError = ""; obStep = 2; show() }
            }
            2 -> {
                val raw = if (obCustom) obCustomHabits else (obListHabits ?: emptyList())
                val (_, habitErr) = CustomHabits.validate(raw)
                val err = when (habitErr) {
                    "empty" -> t("habitsEmpty"); "duplicate" -> t("habitsDuplicate")
                    "tooMany" -> t("habitsTooMany"); else -> null
                }
                if (err != null) { obError = err; show() } else { obError = ""; obStep = 3; show() }
            }
            else -> obSummaryDialog()
        }
    }
    /** 07 · résumé en dialogue carte sombre, tableau, Commencer / Annuler. */
    fun obSummaryDialog() {
        val objKey = if (obCustom) "personnel" else Templates.objectives[obObjectiveIdx.coerceIn(0, Templates.objectives.size - 1)]
        val lvl = Templates.levels[obLevelIdx.coerceIn(0, Templates.levels.size - 1)]
        val start = if (obStartIdx == 1) Logic.nextMonday(LocalDate.now()) else LocalDate.now()
        val raw = if (obCustom) obCustomHabits else (obListHabits ?: emptyList())
        val (cleanHabits, _) = CustomHabits.validate(raw)
        val modules = listOfNotNull(
            if (obModT) t("tasks") else null, if (obModS) t("sleep") else null,
            if (obModG) t("goals") else null).joinToString(" · ").ifEmpty { t("none") }
        val body = col().apply { setPadding(dp(18), dp(10), dp(18), dp(4)) }
        fun line(label: String, value: String) {
            val r = row(); r.setPadding(0, dp(5), 0, dp(5))
            r.addView(tv(label, 14f, pal.muted), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(tv(value, 15f, pal.text, true).apply {
                gravity = if (ar) Gravity.START else Gravity.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))
            body.addView(r)
            body.addView(View(this).apply {
                setBackgroundColor(pal.border)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            })
        }
        line(t("profile"), "${obFirst.trim()} ${obLast.trim()}")
        line(t("objective"), Templates.objectiveLabel(objKey, lang) + " · " + Templates.levelLabel(lvl, lang))
        line(t("summaryHabits"), cleanHabits.size.toString())
        line(t("start"), start.toString())
        line(t("wakeTime") + " / " + t("bedTime"), "${fmtTime(obWake)} / ${fmtTime(obBed)}")
        line(t("summaryModules"), modules)
        val d = AlertDialog.Builder(this).setTitle(t("summary")).setView(body)
            .setPositiveButton(t("begin")) { _, _ -> obFinish(objKey, lvl, start, cleanHabits) }
            .setNegativeButton(t("cancel"), null).create()
        d.show(); styleDialog(d)
    }
    fun obFinish(objKey: String, lvl: String, start: LocalDate, cleanHabits: List<String>) {
        val p = store.profile
        p.put("firstName", obFirst.trim()); p.put("lastName", obLast.trim())
        p.put("objective", objKey); p.put("level", lvl)
        p.put("wake", obWake); p.put("bed", obBed)
        p.put("morningReminder", obMorning); p.put("eveningReminder", obEvening)
        p.put("startDate", start.toString())
        p.put("modTasks", obModT); p.put("modSleep", obModS); p.put("modGoals", obModG)
        p.put("onboarded", true)
        val templates = Templates.forObjective(objKey)
        val arr = JSONArray()
        cleanHabits.forEachIndexed { i, title ->
            arr.put(JSONObject().apply {
                put("id", i + 1); put("title", title)
                put("short", if (obCustom) "" else
                    templates.getOrNull(i)?.short(lang) ?: "")
                put("created", start.toString()); put("active", true)
            })
        }
        p.put("routineMode", if (obCustom) "custom" else "list")
        store.setPassword(obPw); obPw = ""; obPw2 = ""
        store.biometricEnabled = obFingerprint && biometricAvailable()
        store.faceEnabled = obFace && faceAvailable()
        store.lockEnabled = true
        unlocked = true
        store.root.put("habits", arr)
        store.save(); Scheduler.scheduleAll(this)
        tab = "today"; selectedDate = LocalDate.now(); show()
    }

    // ---------- 09 · aujourd'hui ----------
    fun coachMessage(date: LocalDate): String {
        if (store.isDifficult(date)) return t("coachDifficult")
        val s = scoreOn(date)
        val base = when {
            s >= 85 -> t("coachGreat"); s >= store.pInt("threshold", 70) -> t("coachGood")
            s >= 40 -> t("coachMid"); else -> t("coachLow")
        }
        val streak = Logic.streak(successDays(store.startDate, LocalDate.now()), LocalDate.now())
        return if (streak >= 2) base + " " + t("coachStreak").format(streak) else base
    }
    fun todayScreen(c: LinearLayout) {
        val today = LocalDate.now()
        if (selectedDate.isAfter(today)) selectedDate = today
        val dayNum = Logic.programDay(store.startDate, selectedDate)
        val name = store.pStr("firstName")
        val badgeText = when {
            dayNum in 1..49 && !store.pBool("continuity") -> t("dayBadge").format(dayNum)
            store.pBool("continuity") -> t("continuityMode")
            dayNum > 49 -> "${t("day")} $dayNum"
            else -> null
        }
        val layout = store.homeLayout
        val subTitle = if (layout == 3)
            t("habitsDays") + " · " + t("regularity") + " " +
                weekRegularity(weekStartOf(selectedDate)) + " %"
        else fmtDateShort(selectedDate) +
            if (dayNum < 1) " · " + t("beforeStart") + " " + store.startDate else ""
        header(c, if (name.isBlank()) t("today") else "${t("today")} · $name",
            subTitle, badgeText, showAvatar = true)
        // navigation jour (correction 7 jours)
        val nav = row()
        nav.addView(btn("‹") { if (Logic.canCorrect(selectedDate.minusDays(1), today)) { selectedDate = selectedDate.minusDays(1); show() } })
        nav.addView(tv(selectedDate.toString(), 15f, pal.muted).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        nav.addView(btn("›") { if (selectedDate.isBefore(today)) { selectedDate = selectedDate.plusDays(1); show() } })
        c.addView(nav)

        if (dayNum > 49 && !store.pBool("continuity")) {
            val cc = card(); c.addView(cc)
            cc.addView(tv(t("continuityTitle"), 19f, pal.accent, true))
            cc.addView(tv(t("continuityText"), 15f, pal.muted))
            cc.addView(fullBtn(t("continueBtn")) { store.setProfile("continuity", true); show() })
            cc.addView(fullBtn(t("restartBtn"), false) {
                store.setProfile("startDate", today.toString()); store.setProfile("continuity", false); show()
            })
        }

        val score = scoreOn(selectedDate)
        val planned = plannedHabits(selectedDate)
        val checked = store.checkedIds(selectedDate)
        val doneCount = planned.count { checked.contains(it.optInt("id")) }

        // blocs réutilisés en 1 colonne (mobile) ou 2 colonnes (>=840dp)
        fun ringBlock(): LinearLayout {
            val b = col(); b.gravity = Gravity.CENTER_HORIZONTAL
            val ring = RingView(this, score, pal.accent, pal.track, pal.text,
                t("completedOf").format(doneCount, planned.size), pal.muted)
            ring.layoutParams = LinearLayout.LayoutParams(dp(190), dp(190))
                .apply { gravity = Gravity.CENTER_HORIZONTAL }
            b.addView(ring)
            return b
        }
        fun coachBlock(): LinearLayout {
            val coach = card()
            val r = row()
            r.addView(icon("spark", 20, pal.accent).apply { marginEndPad() })
            r.addView(tv(coachMessage(selectedDate), 15f, pal.text),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            coach.addView(r)
            return coach
        }
        fun habitsBlock(): LinearLayout {
            val hc = card()
            val head = row()
            head.addView(tv(t("habits"), 18f, pal.text, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            // switch « Journée difficile » à droite du titre (gauche en AR via RTL)
            head.addView(tv(t("difficult"), 14f, pal.muted))
            head.addView(Switch(this).apply {
                isChecked = store.isDifficult(selectedDate)
                thumbTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(pal.onAccent, pal.muted))
                trackTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(pal.accent, pal.track))
                setOnCheckedChangeListener { _, v -> store.setDifficult(selectedDate, v); show() }
            })
            hc.addView(head)
            if (store.isDifficult(selectedDate)) hc.addView(tv(t("difficultOn"), 13f, pal.accent2))
            for (h in planned) {
                val id = h.optInt("id")
                hc.addView(checkRow(h.optString("title"),
                    if (store.isDifficult(selectedDate)) h.optString("short") else null,
                    checked.contains(id)) { on ->
                    if (Logic.canCorrect(selectedDate, today)) { store.setChecked(selectedDate, id, on); show() }
                })
            }
            if (planned.isEmpty()) hc.addView(tv(t("beforeStart") + " " + store.startDate, 15f, pal.muted))
            return hc
        }
        fun tasksBlock(withBar: Boolean = false): LinearLayout? {
            if (!store.pBool("modTasks", true)) return null
            val tc = card()
            val dayTasks = store.tasksOn(selectedDate)
            val done = dayTasks.count { it.optBoolean("done") }
            val head = row()
            head.addView(tv(t("tasksToday"), 17f, pal.text, true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            head.addView(tv("$done / ${dayTasks.size}", 15f, pal.muted, true))
            tc.addView(head)
            if (withBar) tc.addView(progressBar(Logic.tasksPct(done, dayTasks.size), 8,
                Color.parseColor("#F59E0B")))
            if (dayTasks.isEmpty()) tc.addView(tv(t("noTasks"), 14f, pal.muted))
            for (task in dayTasks.take(5)) {
                tc.addView(checkRow(task.optString("title"), null, task.optBoolean("done")) { on ->
                    store.updateTask(task.optInt("id")) { it.put("done", on) }; show()
                })
            }
            tc.isClickable = true
            tc.setOnClickListener { tab = "tasks"; taskDate = selectedDate; show() }
            return tc
        }
        fun sleepBlock(): LinearLayout? {
            if (!store.pBool("modSleep", true)) return null
            val sc = card()
            val sleep = store.sleepOn(selectedDate)
            val head = row()
            head.addView(tv(t("sleep"), 17f, pal.text, true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (sleep != null) head.addView(tv("${sleep.optInt("quality")} / 10", 15f, pal.muted, true))
            sc.addView(head)
            if (sleep == null) sc.addView(tv(t("noSleep"), 14f, pal.muted))
            else {
                sc.addView(tv(Logic.formatDuration(
                    Logic.sleepMinutes(sleep.optString("bed"), sleep.optString("wake"))), 26f, pal.text, true))
                sc.addView(tv("${t("lastNight")} · ${fmtTime(sleep.optString("bed"))} → ${fmtTime(sleep.optString("wake"))} · ${t("quality")} ${sleep.optInt("quality")}/10",
                    13f, pal.muted))
                sc.addView(progressBar(sleep.optInt("quality") * 10))
            }
            sc.isClickable = true
            sc.setOnClickListener { tab = "bilan"; bilanSub = "sleep"; sleepDate = selectedDate; show() }
            return sc
        }
        when (layout) {
            3 -> { todayGridLayout(c, today, planned, checked, score, doneCount) { tasksBlock() }; return }
            2 -> { todayCardsLayout(c, today, planned, checked, score) { tasksBlock(withBar = true) }; return }
            4 -> { todayTimelineLayout(c, today, planned, checked, score, dayNum); return }
        }
        if (wide) {
            val cols = row(); cols.gravity = Gravity.TOP
            val left = col(); val right = col()
            left.addView(ringBlock()); left.addView(coachBlock())
            sleepBlock()?.let { left.addView(it) }
            right.addView(habitsBlock())
            tasksBlock()?.let { right.addView(it) }
            cols.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = dp(12) })
            cols.addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            c.addView(cols)
        } else {
            c.addView(ringBlock())
            c.addView(coachBlock())
            c.addView(habitsBlock())
            tasksBlock()?.let { c.addView(it) }
            sleepBlock()?.let { c.addView(it) }
        }
    }
    fun View.marginEndPad() {
        layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) }
    }


    // ---------- v2.5 · dispositions Aujourd'hui 2/3/4 ----------
    fun difficultSwitch(date: LocalDate): Switch = Switch(this).apply {
        isChecked = store.isDifficult(date)
        thumbTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(pal.onAccent, pal.muted))
        trackTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(pal.accent, pal.track))
        setOnCheckedChangeListener { _, v -> store.setDifficult(date, v); show() }
    }
    /** Carte KPI compacte : libellé, valeur tnum colorée, mini barre. Cliquable. */
    fun kpiCard(label: String, value: String, pct: Int, color: Int, onClick: () -> Unit): LinearLayout {
        val k = card()
        k.setPadding(dp(12), dp(10), dp(12), dp(10))
        k.addView(tv(label, 13f, pal.muted).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        k.addView(tv(value, 21f, color, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        k.addView(progressBar(pct, 6, color))
        k.isClickable = true; k.isFocusable = true; k.contentDescription = label
        k.setOnClickListener { onClick() }
        return k
    }
    /** Rangée KPI poids égaux, marges entre cartes ; 1 à 3 cartes selon modules. */
    fun kpiRow(cards: List<LinearLayout>): LinearLayout? {
        if (cards.isEmpty()) return null
        val r = row(); r.gravity = Gravity.TOP
        cards.forEachIndexed { i, k ->
            k.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(0, dp(6), if (i < cards.size - 1) dp(8) else 0, dp(6)) }
            r.addView(k)
        }
        return r
    }
    fun sleepKpi(date: LocalDate): LinearLayout? {
        if (!store.pBool("modSleep", true)) return null
        val sleep = store.sleepOn(date)
        val mins = if (sleep == null) 0 else Logic.sleepMinutes(
            sleep.optString("bed"), sleep.optString("wake"))
        return kpiCard(t("sleep"),
            if (sleep == null) "—" else Logic.formatDuration(mins),
            Logic.pct(mins, 450), Color.parseColor("#4DA6FF")) {
            tab = "bilan"; bilanSub = "sleep"; sleepDate = date; show()
        }
    }
    fun goalsKpi(): LinearLayout? {
        if (!store.pBool("modGoals", true)) return null
        val pct = goalsGlobalPct()
        return kpiCard(t("goals"), "$pct %", pct, Color.parseColor("#2EE6A6")) {
            tab = "plan"; planSub = "goals"; show()
        }
    }
    fun tasksKpi(date: LocalDate): LinearLayout? {
        if (!store.pBool("modTasks", true)) return null
        val dayTasks = store.tasksOn(date)
        val done = dayTasks.count { it.optBoolean("done") }
        return kpiCard(t("tasks"), "$done/${dayTasks.size}",
            Logic.tasksPct(done, dayTasks.size), Color.parseColor("#F59E0B")) {
            tab = "tasks"; taskDate = date; show()
        }
    }
    /** Phrase Coach grille : habitudes restantes nommées. */
    fun gridCoachText(planned: List<JSONObject>, checked: Set<Int>): String {
        if (store.isDifficult(selectedDate)) return t("coachDifficult")
        val done = planned.count { checked.contains(it.optInt("id")) }
        val remaining = planned.filter { !checked.contains(it.optInt("id")) }
            .map { Logic.shortHabitLabel(it.optString("title")) }
        return if (remaining.isEmpty()) t("coachAllDone").format(done, planned.size)
        else t("coachRemaining").format(done, planned.size, remaining.joinToString(", "))
    }

    /** 3 · Grille Productivité : matrice interactive + KPI + barre du jour. */
    fun todayGridLayout(c: LinearLayout, today: LocalDate, planned: List<JSONObject>,
                        checked: Set<Int>, score: Int, doneCount: Int,
                        tasksBlock: () -> LinearLayout?) {
        val violet = Color.parseColor("#8B5CF6")
        val emerald = Color.parseColor("#2EE6A6")
        val emptyCell = if (pal.dark) Color.parseColor("#26213F") else pal.track
        val ws = weekStartOf(selectedDate)
        val dayNamesAll = dayInitials()
        val firstIdx = (store.pInt("weekStartDay", 1) - 1).coerceIn(0, 6)
        val dayNames = (0..6).map { dayNamesAll[(firstIdx + it) % 7] }

        fun matrixCard(): LinearLayout {
            val mc = card()
            mc.setPadding(dp(12), dp(12), dp(12), dp(12))
            val head = row()
            head.addView(View(this), LinearLayout.LayoutParams(0, 1, 1.7f))
            for (i in 0..6) {
                val d = ws.plusDays(i.toLong())
                val isToday = d == today
                val cell = LinearLayout(this).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(tv(dayNames[i], 12f, if (isToday) emerald else pal.muted, true))
                }
                head.addView(cell)
            }
            mc.addView(head)
            for (h in store.habits()) {
                val id = h.optInt("id")
                val r = row(); r.setPadding(0, dp(3), 0, dp(3))
                r.addView(tv(Logic.shortHabitLabel(h.optString("title")), 13f, pal.text).apply {
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.7f))
                for (i in 0..6) {
                    val d = ws.plusDays(i.toLong())
                    val isPlanned = plannedHabits(d).any { it.optInt("id") == id }
                    val on = store.checkedIds(d).contains(id)
                    val future = d.isAfter(today)
                    val wrap = FrameLayout(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
                    }
                    val cellBg = when {
                        !isPlanned || future -> if (pal.dark) Color.parseColor("#1E1A33") else pal.field
                        on && d == today -> emerald
                        on -> violet
                        else -> emptyCell
                    }
                    val square = FrameLayout(this).apply {
                        background = bg(cellBg, 8)
                        layoutParams = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER)
                        if (on && isPlanned && !future) addView(
                            tv("✓", 15f, if (d == today) Color.parseColor("#0B0D0F") else Color.WHITE, true)
                                .apply { gravity = Gravity.CENTER },
                            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT))
                    }
                    wrap.addView(square)
                    if (isPlanned && !future && Logic.canCorrect(d, today)) {
                        wrap.isClickable = true; wrap.isFocusable = true
                        wrap.contentDescription = h.optString("title") + " " + d
                        wrap.setOnClickListener { v ->
                            haptic(v); store.setChecked(d, id, !on); show()
                        }
                    }
                    r.addView(wrap)
                }
                mc.addView(r)
            }
            if (store.habits().isEmpty())
                mc.addView(tv(t("beforeStart") + " " + store.startDate, 15f, pal.muted))
            mc.addView(tv(t("correctHint"), 12f, pal.muted).apply { setPadding(0, dp(6), 0, 0) })
            return mc
        }
        fun dayBlock(): LinearLayout {
            val bc = card()
            val head = row()
            head.addView(tv("${t("today")} · $score %", 18f, pal.text, true)
                .apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            head.addView(tv(t("difficult"), 13f, pal.muted))
            head.addView(difficultSwitch(selectedDate))
            bc.addView(head)
            bc.addView(progressBar(score, 10, violet,
                if (pal.dark) Color.parseColor("#26213F") else pal.track))
            val cr = row()
            cr.addView(icon("spark", 18, violet).apply {
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(8) }
            })
            cr.addView(tv(gridCoachText(planned, checked), 14f, pal.muted),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            bc.addView(cr)
            if (store.isDifficult(selectedDate))
                bc.addView(tv(t("difficultOn"), 13f, pal.accent2))
            return bc
        }
        val kpis = listOfNotNull(tasksKpi(selectedDate), sleepKpi(selectedDate), goalsKpi())
        if (wide) {
            val cols = row(); cols.gravity = Gravity.TOP
            val left = col(); left.addView(matrixCard())
            val right = col()
            kpiRow(kpis)?.let { right.addView(it) }
            right.addView(dayBlock())
            tasksBlock()?.let { right.addView(it) }
            cols.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f)
                .apply { marginEnd = dp(12) })
            cols.addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            c.addView(cols)
        } else {
            c.addView(matrixCard())
            kpiRow(kpis)?.let { c.addView(it) }
            c.addView(dayBlock())
        }
    }

    /** 2 · Cartes stats : KPI en haut, habitudes en cartes, barre Tâches. */
    fun todayCardsLayout(c: LinearLayout, today: LocalDate, planned: List<JSONObject>,
                         checked: Set<Int>, score: Int, tasksBlock: () -> LinearLayout?) {
        val scoreCard = kpiCard(t("scoreDay"), "$score %", score, pal.accent) { }
        val kpis = listOfNotNull(scoreCard, sleepKpi(selectedDate), goalsKpi())
        kpiRow(kpis)?.let { c.addView(it) }
        val head = row(); head.setPadding(0, dp(8), 0, 0)
        head.addView(tv(t("habits"), 18f, pal.text, true)
            .apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(tv(t("difficult"), 13f, pal.muted))
        head.addView(difficultSwitch(selectedDate))
        c.addView(head)
        if (store.isDifficult(selectedDate)) c.addView(tv(t("difficultOn"), 13f, pal.accent2))
        for (h in planned) {
            val id = h.optInt("id")
            val hc = card(); hc.setPadding(dp(14), dp(4), dp(14), dp(4))
            hc.addView(checkRow(h.optString("title"),
                if (store.isDifficult(selectedDate)) h.optString("short") else null,
                checked.contains(id)) { on ->
                if (Logic.canCorrect(selectedDate, today)) { store.setChecked(selectedDate, id, on); show() }
            })
            c.addView(hc)
        }
        if (planned.isEmpty()) c.addView(tv(t("beforeStart") + " " + store.startDate, 15f, pal.muted))
        tasksBlock()?.let { c.addView(it) }
    }

    /** 4 · Ligne du temps : timeline verticale heure par heure + résumé. */
    fun todayTimelineLayout(c: LinearLayout, today: LocalDate, planned: List<JSONObject>,
                            checked: Set<Int>, score: Int, dayNum: Int) {
        val titleRow = row(); titleRow.setPadding(0, dp(6), 0, 0)
        titleRow.addView(tv(fmtDate(selectedDate).replaceFirstChar { it.uppercase() },
            26f, pal.text, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        titleRow.addView(tv("$score %", 26f, pal.accent, true))
        c.addView(titleRow)
        c.addView(tv(if (dayNum in 1..49) "${t("day")} $dayNum ${t("of49")}" else fmtDateShort(selectedDate),
            14f, pal.muted))
        val tc = card(); c.addView(tc)
        val wake = store.pStr("wake", "06:00"); val bed = store.pStr("bed", "22:00")
        planned.forEachIndexed { idx, h ->
            val id = h.optInt("id"); val on = checked.contains(id)
            val r = row(); r.minimumHeight = dp(54)
            r.addView(tv(fmtTime(Logic.timelineTime(wake, bed, idx, planned.size)), 13f, pal.muted)
                .apply { maxLines = 1 },
                LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT))
            // rail : trait vertical + cercle plein/creux
            val rail = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.MATCH_PARENT)
            }
            rail.addView(View(this).apply { setBackgroundColor(pal.border) },
                FrameLayout.LayoutParams(dp(2), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL))
            rail.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (on) setColor(pal.accent)
                    else { setColor(pal.card); setStroke(dp(2), pal.accent) }
                }
            }, FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
            r.addView(rail)
            val texts = col(); texts.setPadding(dp(8), dp(8), 0, dp(8))
            texts.addView(tv(h.optString("title"), 16f, if (on) pal.muted else pal.text).apply {
                if (on) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            })
            if (store.isDifficult(selectedDate) && h.optString("short").isNotBlank())
                texts.addView(tv(h.optString("short"), 13f, pal.muted))
            r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.isClickable = true; r.isFocusable = true
            r.contentDescription = h.optString("title")
            r.setOnClickListener { v ->
                if (Logic.canCorrect(selectedDate, today)) {
                    haptic(v); store.setChecked(selectedDate, id, !on); show()
                }
            }
            tc.addView(r)
        }
        if (planned.isEmpty()) tc.addView(tv(t("beforeStart") + " " + store.startDate, 15f, pal.muted))
        val dRow = row()
        dRow.addView(tv(t("difficult"), 14f, pal.muted),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        dRow.addView(difficultSwitch(selectedDate))
        tc.addView(dRow)
        // résumé Tâches · Sommeil · Objectif (modules respectés)
        val sc = card(); c.addView(sc)
        var anySummary = false
        if (store.pBool("modTasks", true)) {
            anySummary = true
            val dayTasks = store.tasksOn(selectedDate)
            val done = dayTasks.count { it.optBoolean("done") }
            sc.addView(tv("${t("tasks")} · $done ${t("of49").replace("49", dayTasks.size.toString())}",
                17f, pal.text, true))
            val remaining = dayTasks.filter { !it.optBoolean("done") }.map { it.optString("title") }
            if (remaining.isNotEmpty())
                sc.addView(tv(t("remainingTasks").format(remaining.joinToString(", ")), 14f, pal.muted))
            sc.addView(progressBar(Logic.tasksPct(done, dayTasks.size), 8,
                Color.parseColor("#F59E0B")))
        }
        if (store.pBool("modSleep", true)) {
            anySummary = true
            val sleep = store.sleepOn(selectedDate)
            sc.addView(tv(if (sleep == null) "${t("sleep")} · ${t("noSleep")}"
                else "${t("sleep")} " + Logic.formatDuration(
                    Logic.sleepMinutes(sleep.optString("bed"), sleep.optString("wake"))) +
                    " · ${t("quality")} ${sleep.optInt("quality")}/10", 15f, pal.text))
        }
        if (store.pBool("modGoals", true)) {
            anySummary = true
            val goals = store.goals()
            if (goals.length() > 0) {
                val g = goals.optJSONObject(0) ?: JSONObject()
                val steps = g.optJSONArray("steps") ?: JSONArray()
                val doneSteps = (0 until steps.length()).count { steps.optJSONObject(it)?.optBoolean("done") == true }
                sc.addView(tv(t("goalStepsOf").format(g.optString("title"), doneSteps, steps.length()),
                    15f, pal.text))
            } else sc.addView(tv("${t("goals")} · ${goalsGlobalPct()} %", 15f, pal.text))
        }
        if (!anySummary) sc.addView(tv(coachMessage(selectedDate), 15f, pal.muted))
    }

    // ---------- 10 · semaine (Plan > Semaine) ----------
    fun weekRegularity(monday: LocalDate): Int {
        var done = 0; var planned = 0
        for (i in 0..6) {
            val d = monday.plusDays(i.toLong())
            if (d.isAfter(LocalDate.now())) break
            val ph = plannedHabits(d); planned += ph.size
            val checked = store.checkedIds(d)
            done += ph.count { checked.contains(it.optInt("id")) }
        }
        return Logic.regularity(done, planned)
    }
    /** Matrice de points ronds 12dp / cercles vides ; badge % hors grille, à part. */
    fun weekGrid(monday: LocalDate): View {
        val grid = col()
        val today = LocalDate.now()
        val dayNamesAll = dayInitials()
        val firstIdx = (store.pInt("weekStartDay", 1) - 1).coerceIn(0, 6)
        val dayNames = (0..6).map { dayNamesAll[(firstIdx + it) % 7] }
        fun dotCell(content: View?): LinearLayout = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (content != null) addView(content)
        }
        val head = row()
        head.addView(View(this), LinearLayout.LayoutParams(0, 1, 2.2f))
        for (n in dayNames) head.addView(dotCell(tv(n, 12f, pal.muted, true)))
        head.addView(View(this), LinearLayout.LayoutParams(dp(52), 1))
        grid.addView(head)
        for (h in store.habits()) {
            val r = row(); r.setPadding(0, dp(5), 0, dp(5))
            r.addView(tv(h.optString("title"), 13f, pal.text).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2.2f))
            var doneDays = 0; var elapsed = 0
            for (i in 0..6) {
                val d = monday.plusDays(i.toLong())
                val planned = plannedHabits(d).any { it.optInt("id") == h.optInt("id") }
                val on = store.checkedIds(d).contains(h.optInt("id"))
                if (!d.isAfter(today) && planned) { elapsed++; if (on) doneDays++ }
                val dot = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(12), dp(12))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        if (on && planned && !d.isAfter(today)) setColor(pal.accent)
                        else { setColor(Color.TRANSPARENT); setStroke(dp(1), pal.border) }
                    }
                    isClickable = true
                    contentDescription = h.optString("title") + " " + d
                    setOnClickListener {
                        if (planned && Logic.canCorrect(d, today)) {
                            store.setChecked(d, h.optInt("id"), !on); show()
                        }
                    }
                }
                r.addView(dotCell(dot))
            }
            val pct = Logic.habitPct(doneDays, elapsed)
            // badge hors grille : colonne fixe séparée des points
            val badgeWrap = LinearLayout(this).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT)
                addView(badge("$pct %", if (pct >= 70) pal.accent else pal.accent2))
            }
            r.addView(badgeWrap)
            grid.addView(r)
        }
        return grid
    }
    fun weekScreen(c: LinearLayout) {
        header(c, t("plan"), null)
        subTabs(c, planSubItems(), planSub) { planSub = it; show() }
        c.addView(tv(t("weekCurrent"), 22f, pal.text, true).apply { setPadding(0, dp(12), 0, 0) })
        c.addView(tv("${fmtDateShort(weekStart)} – ${fmtDateShort(weekStart.plusDays(6))} · ${t("regularity")} ${weekRegularity(weekStart)} %",
            14f, pal.muted))
        val nav = row()
        nav.addView(btn(t("prevWeek")) { weekStart = weekStart.minusWeeks(1); show() })
        nav.addView(btn(t("nextWeek")) { weekStart = weekStart.plusWeeks(1); show() })
        c.addView(nav)
        val card = card(); c.addView(card)
        card.addView(weekGrid(weekStart))
        card.addView(tv(t("correctHint"), 13f, pal.muted))
        // volume mensuel : barres fines par semaine du mois
        val mc = card(); c.addView(mc)
        mc.addView(tv(t("monthlyVolume"), 17f, pal.text, true))
        val monthStart = LocalDate.now().withDayOfMonth(1)
        val dates = monthDates(monthStart)
        val weekVals = mutableListOf<Float>(); val weekLabels = mutableListOf<String>()
        var idx = 0; var wNum = 1
        while (idx < dates.size) {
            val chunk = dates.subList(idx, minOf(idx + 7, dates.size))
            var done = 0; var planned = 0
            for (d in chunk) {
                val ph = plannedHabits(d); planned += ph.size
                val checked = store.checkedIds(d)
                done += ph.count { checked.contains(it.optInt("id")) }
            }
            weekVals.add(Logic.regularity(done, planned).toFloat())
            weekLabels.add("${t("week")} $wNum")
            idx += 7; wNum++
        }
        // barres quotidiennes fines derrière le résumé hebdo : on garde le détail jour par jour
        mc.addView(BarsView(this, dates.map { scoreOn(it).toFloat() }, 100f, pal.accent, pal.accent2,
            dates.map { if (it.dayOfMonth % 5 == 1) it.dayOfMonth.toString() else "" }, pal.muted)
            .apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(130)) })
        mc.addView(tv(weekLabels.indices.joinToString(" · ") {
            "${weekLabels[it]} ${weekVals[it].toInt()} %"
        }, 13f, pal.muted))
    }

    // ---------- 11 · tâches ----------
    fun tasksScreen(c: LinearLayout) {
        val dayTasks = store.tasksOn(taskDate)
        val done = dayTasks.count { it.optBoolean("done") }
        val pct = Logic.tasksPct(done, dayTasks.size)
        header(c, t("yourTasks"), fmtDateShort(taskDate))
        val nav = row()
        nav.addView(btn("‹") { taskDate = taskDate.minusDays(1); show() })
        nav.addView(tv(taskDate.toString(), 15f, pal.muted).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        nav.addView(tv("$done / ${dayTasks.size} ${t("completed")}", 15f, pal.text, true))
        nav.addView(btn("›") { taskDate = taskDate.plusDays(1); show() })
        c.addView(nav)
        // anneau fin ambre (<70 %) / émeraude (>=70 %) + résumé
        val summary = card(); c.addView(summary)
        val sRow = row()
        val ring = RingView(this, pct, if (pct >= 70) pal.accent else pal.accent2, pal.track, pal.text,
            "$done/${dayTasks.size}", pal.muted)
        ring.layoutParams = LinearLayout.LayoutParams(dp(110), dp(110))
        sRow.addView(ring)
        val side = col(); side.setPadding(dp(14), 0, 0, 0)
        side.addView(tv(t("dayObjectives"), 17f, pal.text, true))
        side.addView(tv("$done/${dayTasks.size} ${t("completed")}", 14f, pal.muted))
        sRow.addView(side, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        summary.addView(sRow)

        val card = card(); c.addView(card)
        if (dayTasks.isEmpty()) card.addView(tv(t("noTasks"), 15f, pal.muted))
        for (task in dayTasks) {
            val id = task.optInt("id")
            val r = row()
            r.addView(checkRow(task.optString("title"), null, task.optBoolean("done")) { on ->
                store.updateTask(id) { it.put("done", on) }; show()
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(dotsButton(listOf(
                t("rename") to {
                    promptText(t("rename"), task.optString("title")) { v ->
                        store.updateTask(id) { it.put("title", v) }; show()
                    }
                },
                t("tomorrow") to {
                    store.updateTask(id) { it.put("date", taskDate.plusDays(1).toString()) }; show()
                },
                t("delete") to {
                    confirm(t("delete"), t("deleteTask")) { store.deleteTask(id); show() }
                }
            )))
            card.addView(r)
        }
        // ajout : barre fine + icône plus
        val addRow = row()
        addRow.background = bg(pal.field, 12, pal.border)
        addRow.setPadding(dp(6), dp(2), dp(6), dp(2))
        val e = input(t("addTaskHint")).apply {
            background = null
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        addRow.addView(e)
        addRow.addView(FrameLayout(this).apply {
            contentDescription = t("add"); isClickable = true; isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            addView(icon("plus", 24, pal.accent), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            setOnClickListener {
                val v = e.text.toString().trim()
                if (v.isNotEmpty()) { store.addTask(v, taskDate); show() }
            }
        })
        c.addView(addRow.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(0, dp(8), 0, dp(8)) }
        })
        // semaine des tâches
        val wc = card(); c.addView(wc)
        wc.addView(tv(t("week"), 17f, pal.text, true))
        val monday = weekStartOf(taskDate)
        for (i in 0..6) {
            val d = monday.plusDays(i.toLong())
            val list = store.tasksOn(d)
            val dn = list.count { it.optBoolean("done") }
            val r = row(); r.setPadding(0, dp(6), 0, dp(6))
            r.addView(tv(fmtDateShort(d), 14f, if (d == taskDate) pal.accent else pal.text),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(tv("$dn/${list.size} · ${Logic.tasksPct(dn, list.size)} %", 14f, pal.muted))
            r.isClickable = true
            r.setOnClickListener { taskDate = d; show() }
            wc.addView(r)
        }
    }

    // ---------- 12 · sommeil (Bilan > Sommeil) ----------
    fun sleepScreen(c: LinearLayout) {
        header(c, t("dashboard"), null)
        subTabs(c, bilanSubItems(), bilanSub) { bilanSub = it; show() }
        c.addView(tv(t("sleep"), 22f, pal.text, true).apply { setPadding(0, dp(12), 0, 0) })
        c.addView(tv(fmtDate(sleepDate), 14f, pal.muted))
        val nav = row()
        nav.addView(btn("‹") { sleepDate = sleepDate.minusDays(1); show() })
        nav.addView(tv(sleepDate.toString(), 15f, pal.muted).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        nav.addView(btn("›") { if (sleepDate.isBefore(LocalDate.now())) { sleepDate = sleepDate.plusDays(1); show() } })
        c.addView(nav)
        val existing = store.sleepOn(sleepDate)
        var bed = existing?.optString("bed") ?: store.pStr("bed", "22:00")
        var wake = existing?.optString("wake") ?: store.pStr("wake", "06:00")
        var quality = existing?.optInt("quality") ?: 7
        val card = card(); c.addView(card)
        if (existing != null) {
            card.addView(tv(Logic.formatDuration(Logic.sleepMinutes(bed, wake)) + " · ${t("quality")} $quality/10",
                24f, pal.accent, true))
        }
        // Coucher / Lever côte à côte, pilules horaires, espacement 16
        val times = row()
        fun timePill(label: String, value: () -> String, set: (String) -> Unit): LinearLayout {
            val b = col()
            b.addView(tv(label, 14f, pal.muted))
            val pill = tv(fmtTime(value()), 20f, pal.text, true).apply {
                background = bg(pal.field, 999, pal.border)
                setPadding(dp(16), dp(9), dp(16), dp(9)); gravity = Gravity.CENTER
                isClickable = true; isFocusable = true
                setOnClickListener { pickTime(value()) { set(it); showSleepDraft(bed, wake, quality) } }
            }
            b.addView(pill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(0, dp(6), 0, dp(6)) })
            return b
        }
        times.addView(timePill(t("bed"), { bed }) { bed = it },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(16) })
        times.addView(timePill(t("wake"), { wake }) { wake = it },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(times)
        card.addView(tv("${t("quality")} : $quality/10", 16f, pal.text, true).apply { setPadding(0, dp(8), 0, 0) })
        val seek = SeekBar(this).apply {
            max = 9; progress = quality - 1
            progressTintList = ColorStateList.valueOf(pal.accent)
            thumbTintList = ColorStateList.valueOf(pal.accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { quality = p + 1 }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { showSleepDraft(bed, wake, quality) }
            })
        }
        card.addView(seek)
        card.addView(fullBtn(t("noteNight")) { store.setSleep(sleepDate, bed, wake, quality); show() })
        if (existing != null) card.addView(fullBtn(t("delete"), false, danger = true) {
            store.deleteSleep(sleepDate); show()
        })

        // graphique ligne, objectif 7h30 pointillé + moyennes
        val monday = weekStartOf(sleepDate)
        val weekVals = mutableListOf<Float>(); val labels = mutableListOf<String>()
        val dayNamesAll = dayInitials()
        val firstIdx = (store.pInt("weekStartDay", 1) - 1).coerceIn(0, 6)
        val dayNames = (0..6).map { dayNamesAll[(firstIdx + it) % 7] }
        for (i in 0..6) {
            val s = store.sleepOn(monday.plusDays(i.toLong()))
            weekVals.add(if (s == null) 0f else Logic.sleepMinutes(s.optString("bed"), s.optString("wake")) / 60f)
            labels.add(dayNames[i])
        }
        val gc = card(); c.addView(gc)
        val gHead = row()
        gHead.addView(tv(t("thisWeek"), 17f, pal.text, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        gHead.addView(badge(t("sleepGoal"), pal.accent2))
        gc.addView(gHead)
        gc.addView(SleepLineView(this, weekVals, 7.5f, pal.accent, pal.accent2, labels, pal.muted)
            .apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(160)) })
        val monthStart = sleepDate.withDayOfMonth(1)
        val monthSleeps = monthDates(monthStart).mapNotNull { store.sleepOn(it) }
        val avgMin = Logic.average(monthSleeps.map { Logic.sleepMinutes(it.optString("bed"), it.optString("wake")).toDouble() })
        val avgQ = Logic.average(monthSleeps.map { it.optInt("quality").toDouble() })
        val avgRow = row()
        for ((v, l) in listOf(
            (if (monthSleeps.isEmpty()) "—" else Logic.formatDuration(avgMin.toInt())) to t("avgMonth"),
            (if (monthSleeps.isEmpty()) "—" else "%.1f/10".format(avgQ)) to t("avgQuality"))) {
            val b = col()
            b.addView(tv(v, 22f, pal.text, true)); b.addView(tv(l, 13f, pal.muted))
            avgRow.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        gc.addView(avgRow)
    }
    fun showSleepDraft(bed: String, wake: String, quality: Int) {
        // enregistre le brouillon pour que l'écran reflète les choix, sans valider définitivement une autre date
        store.setSleep(sleepDate, bed, wake, quality); show()
    }

    // ---------- 13 · objectifs (Plan > Objectifs) ----------
    fun goalsGlobalPct(): Int {
        val a = store.goals(); if (a.length() == 0) return 0
        var sum = 0
        for (i in 0 until a.length()) {
            val steps = a.optJSONObject(i)?.optJSONArray("steps") ?: JSONArray()
            val done = (0 until steps.length()).count { steps.optJSONObject(it)?.optBoolean("done") == true }
            sum += Logic.goalPct(done, steps.length())
        }
        return sum / a.length()
    }
    fun goalsScreen(c: LinearLayout) {
        header(c, t("plan"), null)
        subTabs(c, planSubItems(), planSub) { planSub = it; show() }
        c.addView(tv(t("goals"), 22f, pal.text, true).apply { setPadding(0, dp(12), 0, 0) })
        c.addView(tv("${store.goals().length()}/6 · ${goalsGlobalPct()} %", 14f, pal.muted))
        val a = store.goals()
        if (a.length() == 0) { val cc = card(); cc.addView(tv(t("noGoals"), 15f, pal.muted)); c.addView(cc) }
        for (i in 0 until a.length()) {
            val goal = a.optJSONObject(i) ?: JSONObject(); val gid = goal.optInt("id")
            val steps = goal.optJSONArray("steps") ?: JSONArray()
            val done = (0 until steps.length()).count { steps.optJSONObject(it)?.optBoolean("done") == true }
            val pct = Logic.goalPct(done, steps.length())
            val card = card(); c.addView(card)
            val head = row()
            head.addView(tv(goal.optString("title"), 18f, pal.text, true).apply {
                maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            head.addView(tv("$pct %", 20f, pal.accent, true))
            head.addView(dotsButton(listOf(
                t("rename") to {
                    promptText(t("rename"), goal.optString("title")) { v ->
                        store.updateGoal(gid) { it.put("title", v) }; show()
                    }
                },
                t("delete") to {
                    confirm(t("delete"), t("deleteGoal")) { store.deleteGoal(gid); show() }
                }
            )))
            card.addView(head)
            val target = goal.optString("target")
            card.addView(tv("$done/${steps.length()} ${t("steps")}" + if (target.isNotBlank()) " · $target" else "", 13f, pal.muted))
            card.addView(progressBar(pct, 6))
            for (j in 0 until steps.length()) {
                val step = steps.optJSONObject(j) ?: JSONObject(); val sid = step.optInt("id")
                val r = row()
                r.addView(checkRow(step.optString("title"), null, step.optBoolean("done")) { on ->
                    store.updateGoal(gid) { g ->
                        val st = g.optJSONArray("steps") ?: JSONArray()
                        for (k in 0 until st.length()) if (st.optJSONObject(k)?.optInt("id") == sid)
                            st.optJSONObject(k)?.put("done", on)
                    }; show()
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r.addView(tv("✕", 15f, pal.disabled).apply {
                    setPadding(dp(10), dp(8), dp(4), dp(8)); isClickable = true; isFocusable = true
                    contentDescription = t("delete")
                    setOnClickListener {
                        store.updateGoal(gid) { g ->
                            val st = g.optJSONArray("steps") ?: JSONArray(); val out = JSONArray()
                            for (k in 0 until st.length()) st.optJSONObject(k)?.let { if (it.optInt("id") != sid) out.put(it) }
                            g.put("steps", out)
                        }; show()
                    }
                })
                card.addView(r)
            }
            val addStepRow = row()
            addStepRow.addView(textBtn(t("addStepShort")) {
                promptText(t("stepTitle"), "") { v ->
                    store.updateGoal(gid) { g ->
                        val st = g.optJSONArray("steps") ?: JSONArray()
                        st.put(JSONObject().apply { put("id", store.nextId()); put("title", v); put("done", false) })
                        g.put("steps", st)
                    }; show()
                }
            })
            card.addView(addStepRow)
        }
        val add = card(); c.addView(add)
        add.addView(tv(t("addGoal"), 17f, pal.text, true))
        val titleE = input(t("goalTitle")); add.addView(titleE)
        val targetE = input(t("targetDate")); add.addView(targetE)
        add.addView(fullBtn(t("add")) {
            val v = titleE.text.toString().trim()
            if (v.isNotEmpty()) {
                if (!store.addGoal(v, targetE.text.toString().trim())) toast(t("maxGoals")) else show()
            }
        })
    }

    // ---------- 14 · bilan + statistiques ----------
    fun dashboardScreen(c: LinearLayout) {
        val today = LocalDate.now()
        val monthStart = today.withDayOfMonth(1)
        val dates = monthDates(monthStart)
        var done = 0; var planned = 0
        val perHabit = mutableMapOf<Int, Pair<Int, Int>>()
        for (d in dates) {
            val ph = plannedHabits(d); planned += ph.size
            val checked = store.checkedIds(d)
            for (h in ph) {
                val id = h.optInt("id"); val cur = perHabit[id] ?: (0 to 0)
                val isDone = checked.contains(id)
                if (isDone) done++
                perHabit[id] = (cur.first + if (isDone) 1 else 0) to (cur.second + 1)
            }
        }
        val regularity = Logic.regularity(done, planned)
        val best = store.habits().maxByOrNull { h ->
            val p = perHabit[h.optInt("id")] ?: (0 to 0); Logic.habitPct(p.first, p.second)
        }
        val monthSleeps = dates.mapNotNull { store.sleepOn(it) }
        val avgMin = Logic.average(monthSleeps.map { Logic.sleepMinutes(it.optString("bed"), it.optString("wake")).toDouble() })
        val avgQ = Logic.average(monthSleeps.map { it.optInt("quality").toDouble() })
        val allTasks = store.tasks()
        var tasksDoneMonth = 0
        for (i in 0 until allTasks.length()) {
            val task = allTasks.optJSONObject(i) ?: JSONObject()
            val d = try { LocalDate.parse(task.optString("date")) } catch (e: Exception) { null }
            if (d != null && !d.isBefore(monthStart) && !d.isAfter(today) && task.optBoolean("done")) tasksDoneMonth++
        }
        val good = successDays(monthStart, today).size
        header(c, t("dashboard"), null)
        subTabs(c, bilanSubItems(), bilanSub) { bilanSub = it; show() }
        c.addView(tv(t("weeklyReview"), 22f, pal.text, true).apply { setPadding(0, dp(12), 0, 0) })
        c.addView(tv(t("month") + " · " + fmtDateShort(today), 14f, pal.muted))

        fun ringCard(): LinearLayout {
            val top = card()
            val r = row()
            val ring = RingView(this, regularity, pal.accent, pal.track, pal.text,
                t("regularity"), pal.muted)
            ring.layoutParams = LinearLayout.LayoutParams(dp(130), dp(130))
            r.addView(ring)
            val side = col(); side.setPadding(dp(14), 0, 0, 0)
            side.addView(tv(when {
                regularity >= 70 -> t("excellentWeek")
                regularity >= 50 -> t("goodWeek")
                else -> t("weekToBuild")
            }, 18f, pal.text, true))
            side.addView(tv(t("bestHabit"), 13f, pal.muted))
            side.addView(tv(best?.optString("title") ?: "—", 16f, pal.text, true))
            side.addView(tv("${t("habitsDone")} : $done · ${t("goodDays")} : $good/${dates.size}", 14f, pal.muted))
            r.addView(side, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(r)
            return top
        }
        fun kpiGrid(): LinearLayout {
            val wrap = col()
            val stats = listOf(
                (if (monthSleeps.isEmpty()) "—" else Logic.formatDuration(avgMin.toInt())) to t("avgSleep"),
                (if (monthSleeps.isEmpty()) "—" else "%.1f/10".format(avgQ)) to t("avgQuality"),
                tasksDoneMonth.toString() to t("tasksDone"),
                "${goalsGlobalPct()} %" to t("goalsProgress"))
            val perRow = if (wide) 4 else 2
            var i = 0
            while (i < stats.size) {
                val r = row()
                for (j in 0 until perRow) {
                    if (i + j < stats.size) {
                        val sc = card()
                        sc.addView(tv(stats[i + j].second, 13f, pal.muted))
                        sc.addView(tv(stats[i + j].first, 22f, pal.text, true))
                        r.addView(sc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            .apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
                    }
                }
                wrap.addView(r); i += perRow
            }
            return wrap
        }
        fun chartCard(): LinearLayout {
            val chart = card()
            chart.addView(tv(t("dailyChart"), 16f, pal.text, true))
            val last7 = (6 downTo 0).map { today.minusDays(it.toLong()) }
            val dayNamesAll = dayInitials()
        val firstIdx = (store.pInt("weekStartDay", 1) - 1).coerceIn(0, 6)
        val dayNames = (0..6).map { dayNamesAll[(firstIdx + it) % 7] }
            chart.addView(BarsView(this, last7.map { scoreOn(it).toFloat() }, 100f, pal.accent, pal.accent2,
                last7.map { dayNames[it.dayOfWeek.value - 1] }, pal.muted,
                last7.map { scoreOn(it).toString() })
                .apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)) })
            return chart
        }
        fun statsCard(): LinearLayout {
            val st = card()
            st.addView(tv(t("stats"), 17f, pal.text, true))
            val streak = Logic.streak(successDays(store.startDate, today), today)
            st.addView(tv("${t("streak")} : $streak", 15f, pal.text))
            val monday = weekStartOf(today)
            st.addView(tv("${t("week")} · ${t("regularity")} ${weekRegularity(monday)} %", 15f, pal.text))
            for (h in store.habits()) {
                val p = perHabit[h.optInt("id")] ?: (0 to 0)
                val pct = Logic.habitPct(p.first, p.second)
                val r = row(); r.setPadding(0, dp(4), 0, dp(4))
                r.addView(tv(h.optString("title"), 14f, pal.muted).apply {
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r.addView(badge("$pct %", if (pct >= 70) pal.accent else pal.accent2))
                st.addView(r)
            }
            st.addView(fullBtn(t("shareWeek")) { shareWeekSummary() })
            return st
        }
        if (wide) {
            val cols = row(); cols.gravity = Gravity.TOP
            val left = col(); val right = col()
            left.addView(ringCard()); left.addView(kpiGrid())
            right.addView(chartCard()); right.addView(statsCard())
            cols.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = dp(12) })
            cols.addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            c.addView(cols)
        } else {
            c.addView(ringCard())
            c.addView(kpiGrid())
            c.addView(chartCard())
            c.addView(statsCard())
        }
    }
    fun shareWeekSummary() {
        val today = LocalDate.now(); val monday = weekStartOf(today)
        var tDone = 0; var tTotal = 0
        val sleeps = mutableListOf<Double>()
        for (i in 0..6) {
            val d = monday.plusDays(i.toLong())
            if (d.isAfter(today)) break
            val list = store.tasksOn(d); tTotal += list.size; tDone += list.count { it.optBoolean("done") }
            store.sleepOn(d)?.let { sleeps.add(Logic.sleepMinutes(it.optString("bed"), it.optString("wake")).toDouble()) }
        }
        val text = buildString {
            appendLine(t("weekSummary") + " ($monday → ${monday.plusDays(6)})")
            appendLine("${t("habitsWeek")} : ${weekRegularity(monday)} %")
            appendLine("${t("tasksWeek")} : $tDone/$tTotal")
            if (sleeps.isNotEmpty()) appendLine("${t("sleepWeek")} : ${Logic.formatDuration(Logic.average(sleeps).toInt())}")
            appendLine("${t("goalsProgress")} : ${goalsGlobalPct()} %")
            append("R7 Winter Arc")
        }
        suppressRelock = true
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text)
        }, t("shareWeek")))
    }

    fun askCurrentPassword(action: () -> Unit) {
        val (wrap, e) = passwordField(t("currentPassword"), numericKeyboard = store.passwordNumeric == true)
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0)
            addView(wrap)
        }
        val d = AlertDialog.Builder(this).setTitle(t("security")).setMessage(t("enterCurrentPassword"))
            .setView(outer)
            .setPositiveButton(t("ok")) { _, _ ->
                if (store.verifyPassword(e.text.toString())) { store.rememberPasswordType(e.text.toString()); action() }
                else { toast(t("wrongPassword")); show() }
            }
            .setNegativeButton(t("cancel")) { _, _ -> show() }.create()
        d.show(); styleDialog(d)
    }

    // ---------- 15/16 · Paramètres en sections (v2.3, maxWidth 680) ----------
    fun settingsHeader(c: LinearLayout, title: String, sub: String? = null) {
        val r = row()
        val back = FrameLayout(this).apply {
            contentDescription = t("back"); isClickable = true; isFocusable = true
            background = bg(pal.field, 999, pal.border)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(12) }
            addView(tv(if (ar) "→" else "←", 20f, pal.text, true).apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
            setOnClickListener {
                if (settingsPage != "main") { settingsPage = "main" } else { tab = prevTab }
                show()
            }
        }
        r.addView(back)
        val texts = col()
        texts.addView(tv(title, 26f, pal.text, true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        if (sub != null) texts.addView(tv(sub, 14f, pal.muted))
        r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        c.addView(r)
    }
    fun profileSubtitle(): String {
        val dayNum = Logic.programDay(store.startDate, LocalDate.now())
        val dayPart = when {
            store.pBool("continuity") -> t("continuityMode")
            dayNum in 1..49 -> t("dayBadge").format(dayNum)
            dayNum > 49 -> "${t("day")} $dayNum"
            else -> t("beforeStart") + " " + store.startDate
        }
        return Templates.objectiveLabel(store.pStr("objective", "discipline"), lang) + " · " +
            Templates.levelLabel(store.pStr("level", "normal"), lang) + " · " + dayPart
    }
    fun fullName(): String =
        (store.pStr("firstName") + " " + store.pStr("lastName")).trim()
            .ifBlank { t("profile") }
    /** Avatar 64dp + petit badge crayon en bas (bandeau Profil). */
    fun avatarWithBadge(sizeDp: Int, onTap: () -> Unit): FrameLayout {
        val wrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            isClickable = true; isFocusable = true; contentDescription = t("profilePhoto")
            setOnClickListener { onTap() }
        }
        wrap.addView(avatarView(sizeDp), FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp)))
        val badgeSize = (sizeDp * 0.34f).toInt().coerceAtLeast(20)
        val pencil = FrameLayout(this).apply {
            background = bg(pal.accent, 999, pal.bg)
            addView(icon("pencil", badgeSize - 8, pal.onAccent),
                FrameLayout.LayoutParams(dp(badgeSize - 8), dp(badgeSize - 8), Gravity.CENTER))
        }
        wrap.addView(pencil, FrameLayout.LayoutParams(dp(badgeSize), dp(badgeSize),
            Gravity.BOTTOM or Gravity.END))
        return wrap
    }
    fun settingsMenuRow(title: String, sub: String, page: String): LinearLayout {
        val r = row(); r.setPadding(dp(4), dp(12), dp(4), dp(12))
        r.isClickable = true; r.isFocusable = true; r.contentDescription = title
        val texts = col()
        texts.addView(tv(title, 16f, pal.text, true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        texts.addView(tv(sub, 13f, pal.muted).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(tv(if (ar) "‹" else "›", 22f, pal.muted))
        r.setOnClickListener { settingsPage = page; show() }
        return r
    }
    fun settingsScreen(c: LinearLayout) {
        when (settingsPage) {
            "profile" -> settingsProfile(c)
            "appearance" -> settingsAppearance(c)
            "habits" -> settingsHabits(c)
            "reminders" -> settingsReminders(c)
            "prefs" -> settingsPrefs(c)
            "security" -> settingsSecurity(c)
            "data" -> settingsData(c)
            "about" -> settingsAbout(c)
            else -> settingsMain(c)
        }
    }

    /** v2.8 : sélecteur de thème partagé menu principal Paramètres + Apparence.
     * Grandes cartes tactiles 2x2 (>=76dp), enfants non cliquables pour ne
     * jamais bloquer le tap parent, application immédiate + persistance. */
    fun themeSelectorCard(): LinearLayout {
        val th = card()
        th.addView(tv(t("theme"), 17f, pal.text, true))
        th.addView(tv(t("themeHint"), 13f, pal.muted))
        val names = I18n.themeNames(lang)
        val current = Logic.normalizeTheme(store.pInt("theme", 1))
        for (first in listOf(1, 3)) {
            val gridRow = row()
            for (i in first..first + 1) {
                val palette = AppTheme.palette(i)
                val selected = current == i
                val choice = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    minimumHeight = dp(84)
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    background = bg(pal.field, 14, if (selected) pal.accent else pal.border)
                    isClickable = true; isFocusable = true
                    contentDescription = names[i - 1]
                    if (ar) layoutDirection = View.LAYOUT_DIRECTION_RTL
                    setOnClickListener {
                        haptic(this)
                        store.setProfile("theme", i)
                        show() // syncSystemBars() en tête de show()
                    }
                }
                // Aperçu fond + carte + accent du thème proposé.
                val preview = FrameLayout(this).apply {
                    background = bg(palette.bg, 10, palette.border)
                    isClickable = false; isFocusable = false
                    addView(View(this@MainActivity).apply {
                        background = bg(palette.card, 7, palette.border); isClickable = false; isFocusable = false
                    }, FrameLayout.LayoutParams(dp(42), dp(24), Gravity.CENTER))
                    addView(View(this@MainActivity).apply {
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(palette.accent) }
                        isClickable = false; isFocusable = false
                    }, FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
                }
                choice.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)))
                choice.addView(tv(names[i - 1], 15f, if (selected) pal.accent else pal.text, selected).apply {
                    maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                    isClickable = false; isFocusable = false
                    setPadding(0, dp(8), 0, dp(4))
                })
                if (selected) choice.addView(badge("✓ " + t("themeSelected"), pal.accent).apply {
                    isClickable = false; isFocusable = false
                })
                gridRow.addView(choice, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(dp(4), dp(5), dp(4), dp(5)) })
            }
            th.addView(gridRow)
        }
        return th
    }

    fun settingsMain(c: LinearLayout) {
        settingsHeader(c, t("settings"), t("version"))
        // bandeau Profil
        val banner = card(); c.addView(banner)
        val br = row()
        br.addView(avatarWithBadge(64) { avatarDialog() }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginEnd = dp(14) }
        })
        val bTexts = col()
        bTexts.addView(tv(fullName(), 20f, pal.text, true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        bTexts.addView(tv(profileSubtitle(), 14f, pal.muted).apply {
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        })
        br.addView(bTexts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        br.addView(tv(if (ar) "‹" else "›", 22f, pal.muted))
        br.isClickable = true; br.isFocusable = true
        br.setOnClickListener { settingsPage = "profile"; show() }
        banner.addView(br)
        // v2.8 : thème directement visible, sans ouvrir le sous-menu Apparence.
        c.addView(themeSelectorCard())
        // v2.4 : pas de carte Langue dupliquée ici ; les pills FR/العربية
        // vivent en haut de Profil & Langue, langue active en sous-titre ci-dessous.
        // menu des sections, sous-titre = valeur actuelle
        val menu = card(); c.addView(menu)
        val themeNames = I18n.themeNames(lang)
        val modulesOn = listOf("modTasks", "modSleep", "modGoals")
            .count { store.pBool(it, true) }
        val weekDayLabel = when (store.pInt("weekStartDay", 1)) {
            7 -> t("sunday"); 6 -> t("saturday"); else -> t("monday")
        }
        val rows = listOf(
            Triple(t("profileLanguage"),
                fullName() + " · " + I18n.languageName(lang), "profile"),
            Triple(t("appearance"),
                themeNames[store.pInt("theme", 1).coerceIn(1, 4) - 1] + " · " +
                    I18n.layoutNames(lang)[store.homeLayout - 1],
                "appearance"),
            Triple(t("editHabits"), t("habitsEditSub"), "habits"),
            Triple(t("modulesReminders"),
                t("modulesOn").format(modulesOn) + " · " +
                    t(if (store.pBool("remindersOn", true)) "remindersOnLabel" else "remindersOffLabel"),
                "reminders"),
            Triple(t("preferences"),
                weekDayLabel + " · " + t(if (store.pBool("time24h", true)) "time24" else "time12"),
                "prefs"),
            Triple(t("securityPrivacy"),
                t(if (store.lockEnabled) "lockOnLabel" else "lockOffLabel"), "security"),
            Triple(t("dataBackup"), t("localSize") + " : " + formatBytes(store.localDataSizeBytes()), "data"),
            Triple(t("about"), t("versionShort") + " · " + t("privacyNote"), "about")
        )
        rows.forEachIndexed { i, (title, sub, page) ->
            menu.addView(settingsMenuRow(title, sub, page))
            if (i < rows.size - 1) menu.addView(View(this).apply {
                setBackgroundColor(pal.border)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            })
        }
    }
    fun formatBytes(bytes: Long): String {
        val units = when (lang) { "ar" -> Triple("بايت", "كيلوبايت", "ميغابايت")
            "en" -> Triple("B", "KB", "MB"); else -> Triple("o", "Ko", "Mo") }
        return when {
            bytes < 1024 -> "$bytes ${units.first}"
            bytes < 1024 * 1024 -> "%.1f ${units.second}".format(bytes / 1024.0)
            else -> "%.2f ${units.third}".format(bytes / (1024.0 * 1024.0))
        }
    }
    fun settingsProfile(c: LinearLayout) {
        settingsHeader(c, t("profileLanguage"))
        val pc = card(); c.addView(pc)
        val center = col(); center.gravity = Gravity.CENTER_HORIZONTAL
        center.addView(avatarWithBadge(96) { avatarDialog() }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(96), dp(96))
                .apply { gravity = Gravity.CENTER_HORIZONTAL }
        })
        center.addView(tv(fullName(), 19f, pal.text, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(10), 0, 0)
        })
        center.addView(tv(profileSubtitle(), 14f, pal.muted).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        pc.addView(center)
        pc.addView(fullBtn(t("choosePhoto")) { chooseAvatarPhoto() })
        if (store.hasAvatar()) pc.addView(fullBtn(t("removePhoto"), false, danger = true) {
            store.deleteAvatar(); toast(t("photoRemoved")); show()
        })
        pc.addView(tv(t("photoLocalNote"), 13f, pal.muted))
        val prof = card(); c.addView(prof)
        prof.addView(tv(t("language"), 17f, pal.text, true))
        prof.addView(languagePills { show() })
        val first = input(t("firstName"), store.pStr("firstName")); prof.addView(first)
        val last = input(t("lastName"), store.pStr("lastName")); prof.addView(last)
        prof.addView(tv(t("objective"), 15f, pal.text, true))
        val objSpin = spinner(Templates.objectives.map { Templates.objectiveLabel(it, lang) },
            Templates.objectives.indexOf(store.pStr("objective", "discipline")).coerceAtLeast(0))
        prof.addView(objSpin)
        prof.addView(tv(t("level"), 15f, pal.text, true))
        val lvlSpin = spinner(Templates.levels.map { Templates.levelLabel(it, lang) },
            Templates.levels.indexOf(store.pStr("level", "normal")).coerceAtLeast(0))
        prof.addView(lvlSpin)
        prof.addView(fullBtn(t("save")) {
            store.profile.put("firstName", first.text.toString().trim())
            store.profile.put("lastName", last.text.toString().trim())
            store.profile.put("objective", Templates.objectives[objSpin.selectedItemPosition])
            store.profile.put("level", Templates.levels[lvlSpin.selectedItemPosition])
            store.save(); show()
        })
    }
    fun settingsAppearance(c: LinearLayout) {
        settingsHeader(c, t("appearance"))
        c.addView(themeSelectorCard())
        // v2.5 : disposition Aujourd'hui, indépendante du thème de couleurs
        val lc = card(); c.addView(lc)
        lc.addView(tv(t("homeLayout"), 17f, pal.text, true))
        lc.addView(tv(t("homeLayoutHint"), 13f, pal.muted))
        val layoutNames = I18n.layoutNames(lang)
        val currentLayout = store.homeLayout
        for (i in 1..4) {
            val selected = currentLayout == i
            val r = row(); r.setPadding(dp(10), dp(10), dp(10), dp(10))
            r.background = bg(pal.field, 12, if (selected) pal.accent else pal.border)
            r.isClickable = true; r.isFocusable = true
            r.contentDescription = layoutNames[i - 1]
            r.addView(layoutPreview(i).apply {
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(44)).apply { marginEnd = dp(12) }
            })
            val texts = col()
            texts.addView(tv(layoutNames[i - 1], 16f, if (selected) pal.accent else pal.text, selected))
            texts.addView(tv(t("layout${i}Sub"), 13f, pal.muted))
            r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (selected) r.addView(badge("✓ " + t("layoutSelected"), pal.accent))
            r.setOnClickListener { store.setProfile("homeLayout", i); show() }
            lc.addView(r.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(4), 0, dp(4)) }
            })
        }
    }
    /** Mini aperçu visuel d'une disposition (anneau / cartes / grille / timeline). */
    fun layoutPreview(layout: Int): FrameLayout {
        val violet = Color.parseColor("#8B5CF6"); val emerald = Color.parseColor("#2EE6A6")
        val f = FrameLayout(this).apply { background = bg(pal.bg, 10, pal.border) }
        fun dot(x: Int, y: Int, size: Int, color: Int, round: Int = 3) {
            f.addView(View(this).apply { background = bg(color, round) },
                FrameLayout.LayoutParams(dp(size), dp(size)).apply {
                    marginStart = dp(x); topMargin = dp(y)
                })
        }
        when (layout) {
            1 -> { // anneau
                f.addView(View(this).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT)
                        setStroke(dp(4), pal.accent)
                    }
                }, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
            }
            2 -> { // 3 cartes KPI + lignes
                dot(6, 6, 12, pal.accent); dot(22, 6, 12, Color.parseColor("#4DA6FF"))
                dot(38, 6, 12, Color.parseColor("#F59E0B"))
                dot(6, 24, 44, pal.track, 3); dot(6, 33, 44, pal.track, 3)
            }
            3 -> { // matrice violet, dernière colonne émeraude
                for (rowI in 0..2) for (colI in 0..3)
                    dot(8 + colI * 11, 6 + rowI * 11, 8,
                        if (colI == 3) emerald else if ((rowI + colI) % 3 == 0) pal.track else violet, 2)
            }
            else -> { // timeline
                f.addView(View(this).apply { setBackgroundColor(pal.border) },
                    FrameLayout.LayoutParams(dp(2), dp(34)).apply {
                        marginStart = dp(16); topMargin = dp(5)
                    })
                dot(12, 5, 10, pal.accent, 999); dot(12, 18, 10, pal.accent, 999)
                dot(12, 31, 10, pal.track, 999)
                dot(28, 7, 20, pal.track, 3); dot(28, 20, 20, pal.track, 3); dot(28, 33, 20, pal.track, 3)
            }
        }
        return f
    }
    fun settingsHabits(c: LinearLayout) {
        settingsHeader(c, t("editHabits"))
        val hc = card(); c.addView(hc)
        val habitEdits = mutableListOf<Pair<JSONObject, EditText>>()
        val shortEdits = mutableListOf<Pair<JSONObject, EditText>>()
        for (h in store.habits()) {
            val e = input("", h.optString("title")); hc.addView(e); habitEdits.add(h to e)
            val s = input(t("shortVersion"), h.optString("short")); hc.addView(s); shortEdits.add(h to s)
        }
        hc.addView(fullBtn(t("save")) {
            for ((h, e) in habitEdits) if (e.text.isNotBlank()) h.put("title", e.text.toString().trim())
            for ((h, e) in shortEdits) h.put("short", e.text.toString().trim())
            store.save(); show()
        })
    }
    fun settingsReminders(c: LinearLayout) {
        settingsHeader(c, t("modulesReminders"))
        val mc = card(); c.addView(mc)
        mc.addView(tv(t("modules"), 17f, pal.text, true))
        mc.addView(switchRow(t("tasks"), store.pBool("modTasks", true)) { store.setProfile("modTasks", it); show() })
        if (!store.pBool("modTasks", true)) mc.addView(tv(t("moduleHiddenNote"), 13f, pal.muted))
        mc.addView(switchRow(t("sleep"), store.pBool("modSleep", true)) { store.setProfile("modSleep", it); show() })
        if (!store.pBool("modSleep", true)) mc.addView(tv(t("moduleHiddenNote"), 13f, pal.muted))
        mc.addView(switchRow(t("goals"), store.pBool("modGoals", true)) { store.setProfile("modGoals", it); show() })
        if (!store.pBool("modGoals", true)) mc.addView(tv(t("moduleHiddenNote"), 13f, pal.muted))
        mc.addView(switchRow(t("reminders"), store.pBool("remindersOn", true)) {
            store.setProfile("remindersOn", it); Scheduler.scheduleAll(this); show()
        })
        fun timeRow(label: String, key: String, def: String): LinearLayout {
            val r = row(); r.setPadding(0, dp(5), 0, dp(5))
            r.addView(tv(label, 15f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(tv(fmtTime(store.pStr(key, def)), 16f, pal.text, true).apply {
                background = bg(pal.field, 999, pal.border)
                setPadding(dp(16), dp(7), dp(16), dp(7)); gravity = Gravity.CENTER
                isClickable = true; isFocusable = true
                setOnClickListener {
                    pickTime(store.pStr(key, def)) { v ->
                        store.setProfile(key, v); Scheduler.scheduleAll(this@MainActivity); show()
                    }
                }
            })
            return r
        }
        mc.addView(timeRow(t("wakeTime"), "wake", "06:00"))
        mc.addView(timeRow(t("bedTime"), "bed", "22:00"))
        mc.addView(timeRow(t("morningRem"), "morningReminder", "06:05"))
        mc.addView(timeRow(t("eveningRem"), "eveningReminder", "21:15"))
        mc.addView(tv("${t("threshold")} : ${store.pInt("threshold", 70)} %", 15f, pal.text, true))
        val seek = SeekBar(this).apply {
            max = 50; progress = (store.pInt("threshold", 70) - 50).coerceIn(0, 50)
            progressTintList = ColorStateList.valueOf(pal.accent)
            thumbTintList = ColorStateList.valueOf(pal.accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {}
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {
                    store.setProfile("threshold", 50 + (s?.progress ?: 20)); show()
                }
            })
        }
        mc.addView(seek)
    }
    fun settingsPrefs(c: LinearLayout) {
        settingsHeader(c, t("preferences"))
        val pc = card(); c.addView(pc)
        pc.addView(tv(t("weekStart"), 16f, pal.text, true))
        val dayValues = listOf(1, 7, 6) // lundi, dimanche, samedi
        val dayLabels = listOf(t("monday"), t("sunday"), t("saturday"))
        val daySpin = spinner(dayLabels,
            dayValues.indexOf(store.pInt("weekStartDay", 1)).coerceAtLeast(0))
        pc.addView(daySpin)
        pc.addView(tv(t("timeFormat"), 16f, pal.text, true).apply { setPadding(0, dp(10), 0, 0) })
        val fmtSpin = spinner(listOf(t("time24"), t("time12")),
            if (store.pBool("time24h", true)) 0 else 1)
        pc.addView(fmtSpin)
        pc.addView(fullBtn(t("save")) {
            store.profile.put("weekStartDay", dayValues[daySpin.selectedItemPosition])
            store.profile.put("time24h", fmtSpin.selectedItemPosition == 0)
            store.save()
            weekStart = weekStartOf(LocalDate.now())
            show()
        })
        val hc = card(); c.addView(hc)
        hc.addView(switchRow(t("haptics"), store.pBool("hapticsOn", true)) {
            store.setProfile("hapticsOn", it); show()
        })
        hc.addView(tv(t("hapticsHint"), 13f, pal.muted))
        hc.addView(switchRow(t("keepScreenOn"), store.pBool("keepScreenOn", false)) {
            store.setProfile("keepScreenOn", it); show()
        })
        hc.addView(tv(t("keepScreenOnHint"), 13f, pal.muted))
    }
    fun settingsSecurity(c: LinearLayout) {
        settingsHeader(c, t("securityPrivacy"))
        val sec = card(); c.addView(sec)
        sec.addView(switchRow(t("lockOnOpen"), store.lockEnabled) { want ->
            askCurrentPassword { store.lockEnabled = want; unlocked = true; toast(t("securitySaved")); show() }
        })
        if (biometricAvailable() || store.biometricEnabled) {
            sec.addView(switchRow(t("enableFingerprint"), store.biometricEnabled) { want ->
                if (want && !Logic.canEnableBiometric(store.hasPassword(), fingerprintAvailability())) {
                    toast(t("fingerprintUnavailable")); show()
                } else askCurrentPassword {
                    store.biometricEnabled = want; toast(t("securitySaved")); show()
                }
            })
            sec.addView(tv(t("fingerprintChoice"), 13f, pal.muted))
        } else {
            sec.addView(tv(t("fingerprintUnavailable"), 13f, pal.muted))
        }
        // v2.13 visage : interrupteur séparé, seulement si activé dans le téléphone
        val faceState = faceAvailability()
        if (faceState == Logic.BiometricAvailability.AVAILABLE || store.faceEnabled) {
            sec.addView(switchRow(t("enableFace"), store.faceEnabled) { want ->
                if (want && !Logic.canEnableBiometric(store.hasPassword(), faceAvailability())) {
                    toast(t("faceNotEnrolled")); show()
                } else askCurrentPassword {
                    store.faceEnabled = want; toast(t("securitySaved")); show()
                }
            })
            sec.addView(tv(t("faceChoice"), 13f, pal.muted))
        } else {
            sec.addView(tv(t(when (faceState) {
                Logic.BiometricAvailability.NONE_ENROLLED -> "faceNotEnrolled"
                Logic.BiometricAvailability.NO_HARDWARE -> "faceNoHardware"
                else -> "faceUnavailable"
            }), 13f, pal.muted))
            if (faceState != Logic.BiometricAvailability.NO_HARDWARE)
                sec.addView(fullBtn(t("openPhoneSecuritySettings"), false) {
                    openPhoneSecuritySettings()
                })
        }
        sec.addView(amberBanner(t("faceSecurityNote")))
        sec.addView(tv(t("changePassword"), 15f, pal.text, true).apply { setPadding(0, dp(10), 0, 0) })
        val (curWrap, curPw) = passwordField(t("currentPassword"), numericKeyboard = store.passwordNumeric == true); sec.addView(curWrap)
        val (newWrap, newPw) = passwordField(t("newPassword")); sec.addView(newWrap)
        val (new2Wrap, newPw2) = passwordField(t("confirmPassword")); sec.addView(new2Wrap)
        sec.addView(tv(t("passwordKeyboardHint"), 13f, pal.muted))
        val secError = tv("", 14f, pal.danger); sec.addView(secError)
        sec.addView(fullBtn(t("changePassword"), false) {
            val err = when {
                !store.verifyPassword(curPw.text.toString()) -> t("wrongPassword")
                Passwords.validate(newPw.text.toString(), newPw2.text.toString()) == "tooShort" -> t("passwordTooShort")
                Passwords.validate(newPw.text.toString(), newPw2.text.toString()) == "mismatch" -> t("passwordMismatch")
                else -> null
            }
            // mot de passe actuel correct : mémoriser son type même si le nouveau est refusé
            if (store.verifyPassword(curPw.text.toString())) store.rememberPasswordType(curPw.text.toString())
            if (err != null) secError.text = err
            else {
                store.setPassword(newPw.text.toString())
                curPw.setText(""); newPw.setText(""); newPw2.setText("")
                secError.text = ""; toast(t("passwordChanged")); show()
            }
        })
        sec.addView(amberBanner(t("forgotWarning")))
        // Coach IA optionnel, repliable (clé locale chiffrée, jamais exportée)
        val ai = card(); c.addView(ai)
        val aiHead = row()
        aiHead.addView(tv(t("aiCoach"), 17f, pal.text, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        aiHead.addView(tv(if (aiExpanded) "▾" else "▸", 18f, pal.muted))
        aiHead.isClickable = true; aiHead.isFocusable = true
        aiHead.contentDescription = t(if (aiExpanded) "collapse" else "expand")
        aiHead.setOnClickListener { aiExpanded = !aiExpanded; show() }
        ai.addView(aiHead)
        if (aiExpanded) {
            ai.addView(tv(t("aiNote"), 13f, pal.muted))
            val (keyWrap, keyE) = passwordField(t("aiKeyHint")); ai.addView(keyWrap)
            ai.addView(amberBanner(t("aiLocalOnlyNote")))
            ai.addView(fullBtn(t("aiSave"), false) {
                val v = keyE.text.toString().trim()
                if (v.isNotEmpty() && SecureKey.save(this, v)) { keyE.setText(""); toast(t("aiSaved")) }
            })
            if (SecureKey.has(this)) ai.addView(fullBtn(t("delete"), false, danger = true) {
                SecureKey.clear(this); show()
            })
        }
    }
    fun settingsData(c: LinearLayout) {
        settingsHeader(c, t("dataBackup"))
        val bc = card(); c.addView(bc)
        val sizeRow = row()
        sizeRow.addView(tv(t("localSize"), 15f),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        sizeRow.addView(tv(formatBytes(store.localDataSizeBytes()), 16f, pal.text, true))
        bc.addView(sizeRow)
        bc.addView(fullBtn(t("export")) {
            suppressRelock = true
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "r7-productivite-sauvegarde.json")
            }
            startActivityForResult(intent, 41)
        })
        bc.addView(fullBtn(t("import"), false) {
            suppressRelock = true
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            }
            startActivityForResult(intent, 42)
        })
        bc.addView(tv(t("driveNote"), 13f, pal.muted))
        bc.addView(tv(t("photoNotInExport"), 13f, pal.muted))
        val rc = card(); c.addView(rc)
        rc.addView(fullBtn(t("reset"), false, danger = true) {
            confirm(t("reset"), t("resetConfirm")) {
                store.resetAll(); SecureKey.clear(this) // resetAll efface aussi avatar.jpg
                tab = "today"; prevTab = "today"; settingsPage = "main"
                planSub = "week"; bilanSub = "dashboard"; obStep = 0; show()
            }
        })
    }
    fun settingsAbout(c: LinearLayout) {
        settingsHeader(c, t("about"))
        val ac = card(); c.addView(ac)
        val center = col(); center.gravity = Gravity.CENTER_HORIZONTAL
        center.addView(FrameLayout(this).apply {
            background = bg(pal.accent, 20)
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
                .apply { gravity = Gravity.CENTER_HORIZONTAL }
            addView(tv("R7", 30f, pal.onAccent, true).apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        })
        center.addView(tv("R7 Winter Arc", 22f, pal.text, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(12), 0, 0)
        })
        center.addView(tv(t("versionShort"), 15f, pal.muted).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        center.addView(tv(t("privacyNote"), 15f, pal.accent, true).apply {
            gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(8), dp(10), dp(8), 0)
        })
        center.addView(tv(t("challenge49"), 14f, pal.muted).apply {
            gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(4), 0, 0)
        })
        ac.addView(center)
        ac.addView(fullBtn(t("helpContact"), false) {
            val d = AlertDialog.Builder(this).setTitle(t("helpContact"))
                .setMessage(t("helpText"))
                .setPositiveButton(t("ok"), null).create()
            d.show(); styleDialog(d)
        })
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        try {
            if (requestCode == 41) {
                contentResolver.openOutputStream(uri)?.use { it.write(store.exportJson().toByteArray(Charsets.UTF_8)) }
                toast(t("exportDone"))
            } else if (requestCode == 43) {
                if (saveAvatarFrom(uri)) { toast(t("photoSaved")); show() }
                else toast(t("photoFail"))
            } else if (requestCode == 42) {
                val text = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
                if (store.importJson(text)) { toast(t("importOk")); Scheduler.scheduleAll(this); show() }
                else toast(t("importFail"))
            }
        } catch (e: Exception) { toast(t("importFail")) }
    }
}
