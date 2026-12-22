package com.r7winterarc.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Données 100 % locales : un JSON dans SharedPreferences.
 * Aucun secret ici (la clé IA éventuelle vit dans un stockage séparé, jamais exportée).
 */
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("r7_productivite", Context.MODE_PRIVATE)
    // Sécurité dans un stockage SÉPARÉ : jamais dans le JSON de données, jamais exportée.
    private val sec = context.getSharedPreferences("r7_security", Context.MODE_PRIVATE)
    var root: JSONObject = load().also { sanitize(it) }

    /**
     * v2.7 anti-crash démarrage : répare la STRUCTURE sans effacer les données.
     * Anciennes versions / import partiel / type inattendu : chaque section
     * manquante ou du mauvais type est remplacée par une valeur sûre, les
     * éléments valides sont conservés tels quels.
     */
    private fun sanitize(o: JSONObject) {
        try {
            val def = defaultRoot()
            // profile : objet obligatoire, clés par défaut fusionnées
            var prof = o.optJSONObject("profile")
            if (prof == null) { prof = JSONObject(); o.put("profile", prof) }
            val defProf = def.getJSONObject("profile")
            val keys = defProf.keys()
            while (keys.hasNext()) { val k = keys.next(); if (!prof.has(k) || prof.isNull(k)) prof.put(k, defProf.opt(k)) }
            prof.put("homeLayout", Logic.normalizeHomeLayout(
                if (prof.has("homeLayout")) Logic.safeInt(prof.opt("homeLayout"), -1) else null))
            prof.put("theme", Logic.normalizeTheme(Logic.safeInt(prof.opt("theme"), 1)))
            prof.put("weekStartDay", Logic.normalizeWeekStartDay(Logic.safeInt(prof.opt("weekStartDay"), 1)))
            prof.put("threshold", Logic.normalizeThreshold(Logic.safeInt(prof.opt("threshold"), 70)))
            prof.put("lang", Logic.normalizeLang(prof.optString("lang", "fr")))
            // tableaux d'objets : garder uniquement les objets
            for (k in listOf("habits", "tasks", "goals")) {
                val a = o.optJSONArray(k)
                if (a == null) o.put(k, JSONArray()) else {
                    val clean = JSONArray()
                    for (i in 0 until a.length()) a.optJSONObject(i)?.let { clean.put(it) }
                    o.put(k, clean)
                }
            }
            // objectifs : steps tableau d'objets
            val goals = o.optJSONArray("goals") ?: JSONArray()
            for (i in 0 until goals.length()) {
                val g = goals.optJSONObject(i) ?: continue
                val st = g.optJSONArray("steps")
                if (st == null) g.put("steps", JSONArray()) else {
                    val clean = JSONArray()
                    for (j in 0 until st.length()) st.optJSONObject(j)?.let { clean.put(it) }
                    g.put("steps", clean)
                }
            }
            // checks : objet date -> tableau d'entiers ; sleep : objet
            if (o.optJSONObject("checks") == null) o.put("checks", JSONObject())
            val checks = o.getJSONObject("checks")
            val ck = checks.keys(); val badKeys = mutableListOf<String>()
            while (ck.hasNext()) {
                val k = ck.next(); val arr = checks.optJSONArray(k)
                if (arr == null) badKeys.add(k) else {
                    val clean = JSONArray()
                    for (i in 0 until arr.length()) {
                        val v = arr.opt(i)
                        if (v is Number) clean.put(v.toInt())
                        else if (v is String) v.trim().toIntOrNull()?.let { clean.put(it) }
                    }
                    checks.put(k, clean)
                }
            }
            badKeys.forEach { checks.remove(it) }
            if (o.optJSONObject("sleep") == null) o.put("sleep", JSONObject())
            if (o.optJSONArray("difficult") == null) o.put("difficult", JSONArray())
            if (Logic.safeInt(o.opt("nextId"), 0) <= 0) o.put("nextId", 100)
        } catch (e: Throwable) { /* structure déjà utilisable : ne jamais bloquer l'ouverture */ }
    }
    private fun normalizeProfile(o: JSONObject) = sanitize(o)
    val homeLayout: Int get() = Logic.normalizeHomeLayout(
        if (profile.has("homeLayout")) profile.optInt("homeLayout", -1) else null)

    private fun load(): JSONObject {
        val s = try { prefs.getString("data", null) } catch (e: Throwable) { null }
        if (s.isNullOrBlank()) return defaultRoot()
        return try { JSONObject(s) } catch (e: Exception) { defaultRoot() }
    }
    fun save() { try { prefs.edit().putString("data", root.toString()).apply() } catch (e: Throwable) { } }
    fun resetAll() { root = defaultRoot(); save(); clearSecurity(); deleteAvatar() }

    // ---------- photo de profil : fichier interne uniquement, jamais exportée ----------
    fun avatarFile(): File = File(context.filesDir, "avatar.jpg")
    fun hasAvatar(): Boolean = avatarFile().let { it.exists() && it.length() > 0 }
    fun deleteAvatar() {
        try { avatarFile().delete() } catch (e: Exception) { }
        if (profile.optString("avatarPath").isNotEmpty()) { profile.put("avatarPath", ""); save() }
    }
    /**
     * Taille locale réelle sur disque : fichier SharedPreferences
     * shared_prefs/r7_productivite.xml + avatar.jpg.
     * Repli sur la taille du JSON en mémoire si le fichier n'existe pas encore.
     * r7_security n'est jamais compté ici ni exporté.
     */
    fun localDataSizeBytes(): Long {
        val prefsFile = File(context.applicationInfo.dataDir, "shared_prefs/r7_productivite.xml")
        return Logic.localSizeBytes(
            prefsFileBytes = if (prefsFile.exists()) prefsFile.length() else null,
            fallbackJsonBytes = root.toString().toByteArray(Charsets.UTF_8).size.toLong(),
            avatarBytes = if (hasAvatar()) avatarFile().length() else 0L)
    }
    /** Export : données seulement. Aucun hash, sel ou réglage de sécurité, jamais. */
    fun exportJson(): String {
        val copy = JSONObject(root.toString())
        copy.remove("security"); copy.remove("password"); copy.remove("passwordHash")
        copy.remove("biometricEnabled"); copy.remove("faceEnabled"); copy.remove("lockEnabled")
        copy.optJSONObject("profile")?.let {
            it.remove("password"); it.remove("passwordHash"); it.remove("salt")
            it.remove("biometricEnabled"); it.remove("faceEnabled"); it.remove("lockEnabled")
            it.remove("avatarPath") // la photo reste sur cet appareil, jamais dans le JSON
        }
        return copy.toString(2)
    }
    fun importJson(text: String): Boolean {
        return try {
            val o = JSONObject(text)
            if (!o.has("profile") || !o.has("habits")) return false
            // L'import ne touche jamais à la sécurité de cet appareil :
            // le mot de passe local actuel reste celui de l'appareil.
            o.remove("security"); o.remove("password"); o.remove("passwordHash")
            o.remove("biometricEnabled"); o.remove("faceEnabled"); o.remove("lockEnabled")
            o.optJSONObject("profile")?.let {
                it.remove("password"); it.remove("passwordHash"); it.remove("salt")
                it.remove("biometricEnabled"); it.remove("faceEnabled"); it.remove("lockEnabled")
                it.remove("avatarPath") // ne pas casser la photo de cet appareil
            }
            sanitize(o) // import partiel réparé, sécurité/photo locales intactes
            root = o; save(); true
        } catch (e: Exception) { false }
    }

    // ---------- sécurité locale (mot de passe haché salé + empreinte) ----------
    private fun secStr(k: String): String = try { sec.getString(k, "") ?: "" } catch (e: Throwable) { "" }
    private fun secBool(k: String, def: Boolean): Boolean = try { sec.getBoolean(k, def) } catch (e: Throwable) { def }
    private fun secInt(k: String, def: Int): Int = try { sec.getInt(k, def) } catch (e: Throwable) { def }
    fun hasPassword(): Boolean = secStr("hash").isNotBlank()
    fun setPassword(password: String) {
        val salt = Passwords.newSalt()
        sec.edit()
            .putString("salt", salt)
            .putString("hash", Passwords.hash(password, salt))
            .putInt("iterations", Passwords.ITERATIONS)
            // v2.10 : seul le TYPE est retenu (chiffres ou non), jamais le mot de passe.
            // Dans r7_security : jamais exporté, comme le hash.
            .putBoolean("passwordNumeric", Logic.isNumericPassword(password))
            .apply()
    }
    /** Type connu du mot de passe : true = chiffres seulement, false = complet,
     *  null = inconnu (utilisateur d'avant la v2.10, clavier complet par défaut). */
    val passwordNumeric: Boolean?
        get() = try {
            if (sec.contains("passwordNumeric")) sec.getBoolean("passwordNumeric", false) else null
        } catch (e: Throwable) { null }
    /** Après un déverrouillage/confirmation RÉUSSI : mémoriser le type pour la
     *  prochaine ouverture (cas des comptes créés avant la v2.10). */
    fun rememberPasswordType(password: String) {
        try { sec.edit().putBoolean("passwordNumeric", Logic.isNumericPassword(password)).apply() }
        catch (e: Throwable) { }
    }
    fun verifyPassword(password: String): Boolean = Passwords.verify(
        password,
        secStr("salt"), secStr("hash"), secInt("iterations", Passwords.ITERATIONS))
    var biometricEnabled: Boolean
        get() = secBool("biometric", false)
        set(v) { sec.edit().putBoolean("biometric", v).apply() }
    /** v2.13 identification faciale du téléphone : défaut false (migration),
     *  dans r7_security, jamais exportée. Aucune donnée de visage dans l'app. */
    var faceEnabled: Boolean
        get() = secBool("face", false)
        set(v) { sec.edit().putBoolean("face", v).apply() }
    var lockEnabled: Boolean
        get() = secBool("lock", true)
        set(v) { sec.edit().putBoolean("lock", v).apply() }
    fun clearSecurity() { sec.edit().clear().apply() }

    companion object {
        fun defaultRoot(): JSONObject = JSONObject().apply {
            put("schema", 1)
            put("profile", JSONObject().apply {
                put("onboarded", false); put("lang", "fr"); put("firstName", ""); put("lastName", "")
                put("objective", "discipline"); put("level", "normal")
                put("wake", "06:00"); put("bed", "22:00")
                put("morningReminder", "06:05"); put("eveningReminder", "21:15")
                put("startDate", LocalDate.now().toString())
                put("theme", 1); put("threshold", 70); put("continuity", false)
                put("modTasks", true); put("modSleep", true); put("modGoals", true)
                put("remindersOn", true)
                put("avatarPath", ""); put("weekStartDay", 1)
                put("time24h", true); put("hapticsOn", true); put("keepScreenOn", false)
                put("homeLayout", 3) // v2.5 : Grille Productivité par défaut
            })
            put("habits", JSONArray())
            put("checks", JSONObject())       // "2026-12-20": [1,2,3]
            put("difficult", JSONArray())     // dates journée difficile
            put("tasks", JSONArray())         // {id,title,date,done}
            put("sleep", JSONObject())        // "2026-12-20": {bed,wake,quality}
            put("goals", JSONArray())         // {id,title,target,steps:[{id,title,done}]}
            put("nextId", 100)
        }
    }

    val profile: JSONObject get() {
        var p = root.optJSONObject("profile")
        if (p == null) { p = JSONObject(); root.put("profile", p); sanitize(root) }
        return p
    }
    private fun objArray(k: String): JSONArray {
        var a = root.optJSONArray(k)
        if (a == null) { a = JSONArray(); root.put(k, a) }
        return a
    }
    private fun objMap(k: String): JSONObject {
        var o = root.optJSONObject(k)
        if (o == null) { o = JSONObject(); root.put(k, o) }
        return o
    }
    private fun objectsOf(a: JSONArray): List<JSONObject> =
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    fun pStr(k: String, def: String = ""): String = profile.optString(k, def)
    fun pBool(k: String, def: Boolean = false): Boolean = profile.optBoolean(k, def)
    fun pInt(k: String, def: Int = 0): Int = profile.optInt(k, def)
    fun setProfile(k: String, v: Any) { profile.put(k, v); save() }
    val lang: String get() = Logic.normalizeLang(pStr("lang", "fr"))
    val ar: Boolean get() = lang == "ar"
    val startDate: LocalDate get() = try { LocalDate.parse(pStr("startDate")) } catch (e: Exception) { LocalDate.now() }

    fun habits(): List<JSONObject> {
        return objectsOf(objArray("habits")).filter { it.optBoolean("active", true) }
    }
    fun allHabits(): JSONArray = objArray("habits")
    fun nextId(): Int { val id = root.optInt("nextId", 100); root.put("nextId", id + 1); return id }

    fun checkedIds(date: LocalDate): MutableSet<Int> {
        val arr = objMap("checks").optJSONArray(date.toString()) ?: return mutableSetOf()
        return (0 until arr.length()).mapNotNull {
            when (val v = arr.opt(it)) {
                is Number -> v.toInt()
                is String -> v.trim().toIntOrNull()
                else -> null
            }
        }.toMutableSet()
    }
    fun setChecked(date: LocalDate, id: Int, on: Boolean) {
        val s = checkedIds(date); if (on) s.add(id) else s.remove(id)
        objMap("checks").put(date.toString(), JSONArray(s.toList())); save()
    }
    fun isDifficult(date: LocalDate): Boolean {
        val a = root.optJSONArray("difficult") ?: return false
        return (0 until a.length()).any { a.optString(it) == date.toString() }
    }
    fun setDifficult(date: LocalDate, on: Boolean) {
        val a = root.optJSONArray("difficult") ?: JSONArray()
        val list = (0 until a.length()).map { a.optString(it) }.toMutableList()
        if (on && !list.contains(date.toString())) list.add(date.toString())
        if (!on) list.remove(date.toString())
        root.put("difficult", JSONArray(list)); save()
    }

    fun tasks(): JSONArray = objArray("tasks")
    fun tasksOn(date: LocalDate): List<JSONObject> {
        return objectsOf(tasks()).filter { it.optString("date") == date.toString() }
    }
    fun addTask(title: String, date: LocalDate) {
        tasks().put(JSONObject().apply {
            put("id", nextId()); put("title", title); put("date", date.toString()); put("done", false)
        }); save()
    }
    fun updateTask(id: Int, mutate: (JSONObject) -> Unit) {
        for (o in objectsOf(tasks())) if (o.optInt("id") == id) mutate(o)
        save()
    }
    fun deleteTask(id: Int) {
        val out = JSONArray()
        for (o in objectsOf(tasks())) if (o.optInt("id") != id) out.put(o)
        root.put("tasks", out); save()
    }

    fun sleepOn(date: LocalDate): JSONObject? = objMap("sleep").optJSONObject(date.toString())
    fun setSleep(date: LocalDate, bed: String, wake: String, quality: Int) {
        objMap("sleep").put(date.toString(), JSONObject().apply {
            put("bed", bed); put("wake", wake); put("quality", quality)
        }); save()
    }
    fun deleteSleep(date: LocalDate) { objMap("sleep").remove(date.toString()); save() }

    fun goals(): JSONArray = objArray("goals")
    fun addGoal(title: String, target: String): Boolean {
        if (goals().length() >= 6) return false
        goals().put(JSONObject().apply {
            put("id", nextId()); put("title", title); put("target", target); put("steps", JSONArray())
        }); save(); return true
    }
    fun updateGoal(id: Int, mutate: (JSONObject) -> Unit) {
        for (o in objectsOf(goals())) if (o.optInt("id") == id) mutate(o)
        save()
    }
    fun deleteGoal(id: Int) {
        val out = JSONArray()
        for (o in objectsOf(goals())) if (o.optInt("id") != id) out.put(o)
        root.put("goals", out); save()
    }
}
