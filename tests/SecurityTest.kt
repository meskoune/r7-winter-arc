package com.r7winterarc.app
fun checkS(name: String, cond: Boolean) { println((if (cond) "OK  " else "FAIL") + " " + name); if (!cond) throw AssertionError(name) }
fun main() {
    // mot de passe : validation
    checkS("mdp trop court refusé", Passwords.validate("abc", "abc") == "tooShort")
    checkS("mdp confirmation différente refusée", Passwords.validate("abcd", "abce") == "mismatch")
    checkS("mdp valide accepté", Passwords.validate("abcd", "abcd") == null)
    // hash salé : vérification, mauvais mot de passe, sels différents = hash différents, jamais en clair
    val salt1 = Passwords.newSalt(); val salt2 = Passwords.newSalt()
    val h1 = Passwords.hash("MonMotDePasse", salt1)
    checkS("hash vérifie le bon mot de passe", Passwords.verify("MonMotDePasse", salt1, h1))
    checkS("hash refuse un mauvais mot de passe", !Passwords.verify("autre", salt1, h1))
    checkS("hash refuse un mot de passe vide", !Passwords.verify("", salt1, h1))
    checkS("sels différents, hash différents", h1 != Passwords.hash("MonMotDePasse", salt2))
    checkS("hash ne contient pas le mot de passe", !h1.contains("MonMotDePasse"))
    checkS("verify sans hash stocké refuse", !Passwords.verify("MonMotDePasse", "", ""))
    // habitudes personnalisées
    checkS("habitudes vides refusées", CustomHabits.validate(listOf("", "  ")).second == "empty")
    checkS("doublons refusés (casse/espaces)", CustomHabits.validate(listOf("Lire", " lire ")).second == "duplicate")
    checkS("8 habitudes refusées", CustomHabits.validate((1..8).map { "H$it" }).second == "tooMany")
    val (clean, err) = CustomHabits.validate(listOf(" Lever tôt ", "", "Lire 20 pages"))
    checkS("habitudes personnalisées nettoyées", err == null && clean == listOf("Lever tôt", "Lire 20 pages"))
    checkS("1 seule habitude acceptée", CustomHabits.validate(listOf("Méditer")).second == null)
    checkS("7 habitudes acceptées", CustomHabits.validate((1..7).map { "H$it" }).second == null)
    // migration v2.0 -> v2.1 et verrouillage
    checkS("premier lancement = accueil", SecurityGate.screen(false, false, true, false) == SecurityGate.Screen.ONBOARDING)
    checkS("v2.0 sans mot de passe = création demandée", SecurityGate.screen(true, false, true, false) == SecurityGate.Screen.CREATE_PASSWORD)
    checkS("v2.1 verrouillé à l'ouverture", SecurityGate.screen(true, true, true, false) == SecurityGate.Screen.LOCK)
    checkS("après déverrouillage = app", SecurityGate.screen(true, true, true, true) == SecurityGate.Screen.APP)
    checkS("verrouillage désactivé = app directe", SecurityGate.screen(true, true, false, false) == SecurityGate.Screen.APP)
    println("TOUS LES TESTS SÉCURITÉ PASSENT")
}
