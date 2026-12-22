package com.r7winterarc.app

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** Logique pure, testable sur JVM. Aucune dépendance Android ici. */
object Logic {
    /** v2.6 : identité d'écran pour conserver le défilement au re-rendu.
     *  Thème, disposition et langue volontairement exclus : les changer dans
     *  Réglages → Apparence ne doit pas faire remonter la page. */
    fun screenKey(tab: String, settingsPage: String, planSub: String, bilanSub: String): String =
        "$tab:$settingsPage:$planSub:$bilanSub"
    /** v2.11 splash : seulement au vrai démarrage, jamais après rotation/recréation. */
    fun shouldShowSplash(hasSavedState: Boolean, alreadyShown: Boolean): Boolean =
        !hasSavedState && !alreadyShown
    /** Durée splash bornée : jamais plus de 900 ms, jamais négative. */
    fun splashDurationMs(requested: Long): Long = requested.coerceIn(0L, 900L)
    // v2.13 biométrie téléphone : Android ne dit pas quelle modalité précise est
    // enrôlée ; on combine le résultat canAuthenticate et la fonction matérielle.
    enum class BiometricAvailability { AVAILABLE, NONE_ENROLLED, NO_HARDWARE, UNAVAILABLE }
    /** Codes BiometricManager : 0 succès, 11 rien enrôlé, 12 pas de matériel. */
    fun biometricAvailability(canAuthenticateResult: Int?, hasFeature: Boolean): BiometricAvailability = when {
        !hasFeature -> BiometricAvailability.NO_HARDWARE
        canAuthenticateResult == 0 -> BiometricAvailability.AVAILABLE
        canAuthenticateResult == 11 -> BiometricAvailability.NONE_ENROLLED
        canAuthenticateResult == 12 -> BiometricAvailability.NO_HARDWARE
        else -> BiometricAvailability.UNAVAILABLE
    }
    fun showBiometricButton(enabled: Boolean, availability: BiometricAvailability): Boolean =
        enabled && availability == BiometricAvailability.AVAILABLE
    /** Mot de passe de secours obligatoire avant toute activation biométrique. */
    fun canEnableBiometric(hasPassword: Boolean, availability: BiometricAvailability): Boolean =
        hasPassword && availability == BiometricAvailability.AVAILABLE
    /** Empreinte : STRONG si possible, repli WEAK seulement sans visage matériel. */
    fun fingerprintAuthenticator(strong: BiometricAvailability, weak: BiometricAvailability,
                                 hasFaceFeature: Boolean): String? = when {
        strong == BiometricAvailability.AVAILABLE -> "strong"
        !hasFaceFeature && weak == BiometricAvailability.AVAILABLE -> "weak"
        else -> null
    }
    /** Visage Samsung : généralement BIOMETRIC_WEAK. */
    fun faceAuthenticator(weak: BiometricAvailability): String? =
        if (weak == BiometricAvailability.AVAILABLE) "weak" else null
    /** v2.10 : mot de passe 100 % chiffres 0-9 (non vide) -> clavier numérique au déverrouillage.
     *  Tout le reste (lettres, espaces, symboles, vide) -> clavier complet. */
    fun isNumericPassword(password: String): Boolean =
        password.isNotEmpty() && password.all { it in '0'..'9' }
    fun pct(done: Int, total: Int): Int = if (total <= 0) 0 else (done * 100.0 / total).roundToInt()
    fun dayScore(checked: Int, planned: Int): Int = pct(checked, planned)
    fun habitPct(checkedDays: Int, elapsedDays: Int): Int = pct(checkedDays, elapsedDays)
    fun regularity(checked: Int, planned: Int): Int = pct(checked, planned)
    fun goalPct(doneSteps: Int, totalSteps: Int): Int = pct(doneSteps, totalSteps)
    fun tasksPct(done: Int, total: Int): Int = pct(done, total)

    /** Durée de sommeil en minutes. Gère le coucher avant minuit (23:15 -> 06:45 = 450). */
    fun sleepMinutes(bed: String, wake: String): Int {
        fun mins(s: String): Int {
            val p = s.split(":"); if (p.size != 2) return 0
            return (p[0].toIntOrNull() ?: 0) * 60 + (p[1].toIntOrNull() ?: 0)
        }
        var d = mins(wake) - mins(bed)
        if (d <= 0) d += 24 * 60
        return d
    }
    fun formatDuration(minutes: Int): String = "${minutes / 60} h ${"%02d".format(minutes % 60)}"

    /** Moyenne en excluant les valeurs absentes (nuits non notées). */
    fun average(values: List<Double>): Double = if (values.isEmpty()) 0.0 else values.sum() / values.size

    fun mondayOf(date: LocalDate): LocalDate = weekStartOf(date, DayOfWeek.MONDAY.value)
    /** Premier jour de semaine configurable : 1=lundi, 6=samedi, 7=dimanche (DayOfWeek.value). */
    fun weekStartOf(date: LocalDate, firstDay: Int): LocalDate {
        val first = if (firstDay in 1..7) firstDay else DayOfWeek.MONDAY.value
        val offset = (date.dayOfWeek.value - first + 7) % 7
        return date.minusDays(offset.toLong())
    }
    /** "06:05" en 24 h, "6:05 AM" / "10:00 PM" en 12 h. Entrée invalide renvoyée telle quelle. */
    fun formatTime(hhmm: String, time24h: Boolean): String {
        val p = hhmm.split(":"); if (p.size != 2) return hhmm
        val h = p[0].toIntOrNull() ?: return hhmm
        val m = p[1].toIntOrNull() ?: return hhmm
        if (h !in 0..23 || m !in 0..59) return hhmm
        if (time24h) return "%02d:%02d".format(h, m)
        val suffix = if (h < 12) "AM" else "PM"
        val h12 = when { h == 0 -> 12; h > 12 -> h - 12; else -> h }
        return "%d:%02d %s".format(h12, m, suffix)
    }
    /** Initiales avatar : "Jean Dupont" -> "JD", un seul nom -> 1 lettre, vide -> "R7". */
    fun initials(first: String, last: String): String {
        val f = first.trim().firstOrNull()?.uppercaseChar()
        val l = last.trim().firstOrNull()?.uppercaseChar()
        return when { f != null && l != null -> "$f$l"; f != null -> "$f"; l != null -> "$l"; else -> "R7" }
    }
    fun nextMonday(from: LocalDate): LocalDate {
        val m = mondayOf(from).plusWeeks(1)
        return if (m.isAfter(from)) m else m.plusWeeks(1)
    }
    /** Jour du programme : 1..49, 0 avant le début, >49 après. */
    fun programDay(start: LocalDate, date: LocalDate): Int = (ChronoUnit.DAYS.between(start, date) + 1).toInt()
    fun canCorrect(date: LocalDate, today: LocalDate): Boolean =
        !date.isAfter(today) && ChronoUnit.DAYS.between(date, today) <= 7

    // ---------- v2.4 : visibilité navigation selon modules (pure, testable) ----------
    /** Onglets principaux visibles : Tâches masqué si module désactivé. */
    fun visibleTabs(modTasks: Boolean): List<String> =
        if (modTasks) listOf("today", "plan", "tasks", "bilan")
        else listOf("today", "plan", "bilan")
    /** Onglet courant corrigé : tasks désactivé -> today ; inconnu -> today ; settings conservé. */
    fun resolveTab(tab: String, modTasks: Boolean): String = when {
        tab == "settings" -> "settings"
        tab in visibleTabs(modTasks) -> tab
        else -> "today"
    }
    fun planSubTabs(modGoals: Boolean): List<String> =
        if (modGoals) listOf("week", "goals") else listOf("week")
    fun resolvePlanSub(sub: String, modGoals: Boolean): String =
        if (sub in planSubTabs(modGoals)) sub else "week"
    fun bilanSubTabs(modSleep: Boolean): List<String> =
        if (modSleep) listOf("dashboard", "sleep") else listOf("dashboard")
    fun resolveBilanSub(sub: String, modSleep: Boolean): String =
        if (sub in bilanSubTabs(modSleep)) sub else "dashboard"
    /** Taille locale : fichier disque réel si présent, sinon repli mémoire ; + avatar. */
    fun localSizeBytes(prefsFileBytes: Long?, fallbackJsonBytes: Long, avatarBytes: Long): Long =
        (prefsFileBytes?.takeIf { it > 0 } ?: fallbackJsonBytes.coerceAtLeast(0)) +
            avatarBytes.coerceAtLeast(0)
    // ---------- v2.5 : disposition Aujourd'hui (pure, testable) ----------
    /** homeLayout 1..4 ; absent/invalide -> 3 (Grille Productivité, défaut v2.5). */
    fun normalizeHomeLayout(value: Int?): Int = if (value != null && value in 1..4) value else 3
    // v2.7 : normalisations défensives démarrage (données anciennes/partielles)
    fun normalizeTheme(value: Int?): Int = if (value != null && value in 1..4) value else 1
    fun normalizeWeekStartDay(value: Int?): Int = if (value != null && value in 1..7) value else 1
    fun normalizeThreshold(value: Int?): Int = (value ?: 70).coerceIn(1, 100)
    fun normalizeLang(value: String?): String = if (value == "ar" || value == "en") value else "fr"
    fun safeInt(value: Any?, fallback: Int): Int = when (value) {
        is Number -> value.toInt()
        is String -> value.trim().toIntOrNull() ?: fallback
        else -> fallback
    }
    /** Nom court pour la matrice compacte : avant ( + : , —, 2 mots max, 14 car. max. */
    fun shortHabitLabel(title: String): String {
        val head = title.split("(", "+", ":", ",", "—", "-").first().trim()
        val words = head.split(Regex("\\s+")).filter { it.isNotBlank() }
        val label = words.take(2).joinToString(" ").ifBlank { title.trim() }
        return if (label.length <= 14) label else label.take(13).trimEnd() + "…"
    }
    /** Heure de référence timeline : répartie entre lever et coucher (coucher avant minuit géré). */
    fun timelineTime(wake: String, bed: String, index: Int, count: Int): String {
        fun mins(s: String): Int? {
            val p = s.split(":"); if (p.size != 2) return null
            val h = p[0].toIntOrNull() ?: return null; val m = p[1].toIntOrNull() ?: return null
            return if (h in 0..23 && m in 0..59) h * 60 + m else null
        }
        val w = mins(wake) ?: 6 * 60
        var b = mins(bed) ?: 22 * 60
        if (b <= w) b += 24 * 60
        val n = count.coerceAtLeast(1); val i = index.coerceIn(0, n - 1)
        val at = if (n == 1) w else w + (b - w) * i / (n - 1)
        return "%02d:%02d".format((at / 60) % 24, at % 60)
    }
    fun streak(successDays: Set<LocalDate>, today: LocalDate): Int {
        var d = if (successDays.contains(today)) today else today.minusDays(1)
        var n = 0
        while (successDays.contains(d)) { n++; d = d.minusDays(1) }
        return n
    }
}

data class HabitTemplate(val fr: String, val ar: String, val shortFr: String, val shortAr: String, val en: String = "", val shortEn: String = "") {
    fun title(lang: String): String = when (lang) { "ar" -> ar; "en" -> en.ifBlank { fr }; else -> fr }
    fun short(lang: String): String = when (lang) { "ar" -> shortAr; "en" -> shortEn.ifBlank { shortFr }; else -> shortFr }
}

object Templates {
    val objectives = listOf("sante", "discipline", "etude", "sport", "travail", "personnel", "meconnaissable")
    val levels = listOf("doux", "normal", "mission")
    fun objectiveLabel(key: String, lang: String): String = when (key) {
        "sante" -> when (lang) { "ar" -> "الصحة"; "en" -> "Health"; else -> "Santé" }
        "etude" -> when (lang) { "ar" -> "الدراسة"; "en" -> "Study"; else -> "Étude" }
        "sport" -> when (lang) { "ar" -> "الرياضة"; "en" -> "Sport"; else -> "Sport" }
        "travail" -> when (lang) { "ar" -> "العمل"; "en" -> "Work"; else -> "Travail" }
        "personnel" -> when (lang) { "ar" -> "هدف شخصي"; "en" -> "Personal goal"; else -> "Objectif personnel" }
        "meconnaissable" -> when (lang) { "ar" -> "تحدي «لا يُعرف»"; "en" -> "Unrecognizable Challenge"; else -> "Défi Méconnaissable" }
        else -> when (lang) { "ar" -> "الانضباط"; "en" -> "Discipline"; else -> "Discipline" }
    }
    fun levelLabel(key: String, lang: String): String = when (key) {
        "doux" -> when (lang) { "ar" -> "هادئ"; "en" -> "Gentle"; else -> "Doux" }
        "mission" -> when (lang) { "ar" -> "مهمة"; "en" -> "Mission"; else -> "Mission" }
        else -> when (lang) { "ar" -> "عادي"; "en" -> "Normal"; else -> "Normal" }
    }
    private fun t(fr: String, ar: String, sfr: String, sar: String, en: String, sen: String) =
        HabitTemplate(fr, ar, sfr, sar, en, sen)
    fun forObjective(key: String): List<HabitTemplate> = when (key) {
        "sante" -> listOf(
            t("Lever tôt + lumière du jour", "الاستيقاظ مبكرا + ضوء النهار", "5 min dehors", "5 دقائق في الخارج", "Wake up early + daylight", "5 min outside"),
            t("Marche ou entraînement (20 min)", "المشي أو التمرين (20 دقيقة)", "10 min de marche douce", "10 دقائق مشي خفيف", "Walk or workout (20 min)", "10 min gentle walk"),
            t("Repas maison maîtrisé", "وجبة منزلية متوازنة", "Un repas simple", "وجبة بسيطة", "Controlled home-cooked meal", "One simple meal"),
            t("Eau tout au long du jour", "شرب الماء طوال اليوم", "Un grand verre à chaque repas", "كأس كبير مع كل وجبة", "Water throughout the day", "A large glass at every meal"),
            t("Pas de grignotage le soir", "لا أكل خفيف في الليل", "Eau ou infusion uniquement", "الماء أو شاي أعشاب فقط", "No evening snacking", "Water or herbal tea only"),
            t("Lecture ou calme (15 min)", "القراءة أو الهدوء (15 دقيقة)", "5 pages ou 5 min de calme", "5 صفحات أو 5 دقائق هدوء", "Reading or quiet time (15 min)", "5 pages or 5 min of quiet"),
            t("Coucher tôt, écrans coupés avant", "النوم مبكرا وإطفاء الشاشات قبلها", "Écrans coupés 15 min avant", "إطفاء الشاشات قبل 15 دقيقة", "Early bedtime, screens off before", "Screens off 15 min before"))
        "meconnaissable" -> listOf(
            t("Lever tôt + première heure sans téléphone", "الاستيقاظ مبكرا + الساعة الأولى دون هاتف", "Se lever sans repousser le réveil", "النهوض دون تأجيل المنبه", "Wake up early + first hour without phone", "Get up without snoozing"),
            t("Mouvement sans impact (20 à 30 min)", "حركة دون صدمات (20 إلى 30 دقيقة)", "10 min de marche douce", "10 دقائق مشي خفيف", "Low-impact movement (20 to 30 min)", "10 min gentle walk"),
            t("Douche fraîche en fin de douche (optionnel)", "ماء منعش في نهاية الاستحمام (اختياري)", "Eau fraîche visage et nuque", "ماء منعش على الوجه والرقبة", "Cool finish to the shower (optional)", "Cool water on face and neck"),
            t("Lecture ciblée (20 min)", "قراءة مركزة (20 دقيقة)", "5 à 10 pages", "5 إلى 10 صفحات", "Focused reading (20 min)", "5 to 10 pages"),
            t("Repas maison + eau + zéro grignotage nocturne", "وجبة منزلية + ماء + لا أكل خفيف في الليل", "Repas simple, sans excès", "وجبة بسيطة دون إفراط", "Home-cooked meal + water + zero night snacking", "Simple meal, no excess"),
            t("Bloc de concentration (45 min)", "فترة تركيز (45 دقيقة)", "25 min sans téléphone", "25 دقيقة دون هاتف", "Focus block (45 min)", "25 min without phone"),
            t("Journal 5 min + coucher tôt, écrans coupés", "مذكرة 5 دقائق + النوم مبكرا وإطفاء الشاشات", "3 lignes, écrans coupés", "3 أسطر وإطفاء الشاشات", "5-min journal + early bedtime, screens off", "3 lines, screens off"))
        "etude" -> listOf(
            t("Lever tôt, sans téléphone 30 min", "الاستيقاظ مبكرا دون هاتف 30 دقيقة", "10 min sans téléphone", "10 دقائق دون هاتف", "Wake up early, no phone for 30 min", "10 min without phone"),
            t("Révision du cours du jour (30 min)", "مراجعة درس اليوم (30 دقيقة)", "15 min de relecture", "15 دقيقة إعادة قراءة", "Review today's lesson (30 min)", "15 min re-reading"),
            t("Exercices ou fiches (30 min)", "تمارين أو بطاقات (30 دقيقة)", "5 exercices ou 1 fiche", "5 تمارين أو بطاقة واحدة", "Exercises or flashcards (30 min)", "5 exercises or 1 flashcard"),
            t("Lecture (15 min)", "القراءة (15 دقيقة)", "5 pages", "5 صفحات", "Reading (15 min)", "5 pages"),
            t("Sport ou marche (20 min)", "الرياضة أو المشي (20 دقيقة)", "10 min de marche", "10 دقائق مشي", "Sport or walk (20 min)", "10 min walk"),
            t("Préparer demain (10 min)", "تحضير الغد (10 دقائق)", "Liste des 3 priorités", "قائمة 3 أولويات", "Prepare tomorrow (10 min)", "List of 3 priorities"),
            t("Coucher tôt", "النوم مبكرا", "Écrans coupés avant", "إطفاء الشاشات قبل النوم", "Early bedtime", "Screens off beforehand"))
        "sport" -> listOf(
            t("Lever tôt + mobilité (10 min)", "الاستيقاظ مبكرا + حركة (10 دقائق)", "5 min d'étirements", "5 دقائق تمدد", "Wake up early + mobility (10 min)", "5 min of stretching"),
            t("Entraînement du jour", "تمرين اليوم", "Séance courte 15 min", "حصة قصيرة 15 دقيقة", "Today's workout", "Short 15-min session"),
            t("Marche / pas du jour", "المشي / خطوات اليوم", "Petite marche 10 min", "مشي قصير 10 دقائق", "Walk / daily steps", "Short 10-min walk"),
            t("Protéines à chaque repas", "البروتين في كل وجبة", "Au moins un repas complet", "وجبة كاملة واحدة على الأقل", "Protein at every meal", "At least one full meal"),
            t("Eau tout au long du jour", "شرب الماء طوال اليوم", "Un grand verre à chaque repas", "كأس كبير مع كل وجبة", "Water throughout the day", "A large glass at every meal"),
            t("Pas de grignotage le soir", "لا أكل خفيف في الليل", "Eau ou infusion uniquement", "الماء أو شاي أعشاب فقط", "No evening snacking", "Water or herbal tea only"),
            t("Sommeil : coucher tôt", "النوم: النوم مبكرا", "Écrans coupés avant", "إطفاء الشاشات قبل النوم", "Sleep: early bedtime", "Screens off beforehand"))
        "travail" -> listOf(
            t("Lever tôt, plan du jour (10 min)", "الاستيقاظ مبكرا وخطة اليوم (10 دقائق)", "3 priorités écrites", "كتابة 3 أولويات", "Wake up early, plan the day (10 min)", "3 priorities written down"),
            t("Bloc de travail concentré (45 min)", "فترة عمل بتركيز (45 دقيقة)", "25 min sans téléphone", "25 دقيقة دون هاتف", "Focused work block (45 min)", "25 min without phone"),
            t("Messages et e-mails en bloc", "الرسائل والبريد في وقت واحد", "Un seul passage rapide", "مرور سريع واحد", "Messages and e-mails in one batch", "One quick pass only"),
            t("Apprendre quelque chose (20 min)", "تعلم شيء جديد (20 دقيقة)", "10 min de lecture métier", "10 دقائق قراءة مهنية", "Learn something (20 min)", "10 min of work reading"),
            t("Marche ou sport (20 min)", "المشي أو الرياضة (20 دقيقة)", "10 min de marche", "10 دقائق مشي", "Walk or sport (20 min)", "10 min walk"),
            t("Clôturer la journée (10 min)", "إغلاق اليوم (10 دقائق)", "Noter demain en 3 points", "كتابة الغد في 3 نقاط", "Close the day (10 min)", "Write tomorrow in 3 points"),
            t("Coucher tôt", "النوم مبكرا", "Écrans coupés avant", "إطفاء الشاشات قبل النوم", "Early bedtime", "Screens off beforehand"))
        else -> listOf(
            t("Lever tôt", "الاستيقاظ مبكرا", "Sans repousser le réveil", "دون تأجيل المنبه", "Wake up early", "No snoozing the alarm"),
            t("Sport ou marche (20 min)", "الرياضة أو المشي (20 دقيقة)", "10 min de marche", "10 دقائق مشي", "Sport or walk (20 min)", "10 min walk"),
            t("Lecture (15 min)", "القراءة (15 دقيقة)", "5 pages", "5 صفحات", "Reading (15 min)", "5 pages"),
            t("Journal / réflexion (10 min)", "المذكرة / التأمل (10 دقائق)", "3 lignes", "3 أسطر", "Journal / reflection (10 min)", "3 lines"),
            t("Pas de réseaux sociaux le matin", "لا شبكات اجتماعية في الصباح", "Première heure sans réseaux", "الساعة الأولى دون شبكات", "No social media in the morning", "First hour without social media"),
            t("Alimentation saine", "أكل صحي", "Un repas maison maîtrisé", "وجبة منزلية متوازنة", "Healthy eating", "One controlled home-cooked meal"),
            t("Coucher avant l'heure choisie", "النوم قبل الوقت المختار", "Écrans coupés avant", "إطفاء الشاشات قبل النوم", "Bed before the chosen time", "Screens off beforehand"))
    }
}
