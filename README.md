# R7 Winter Arc — Discipline 49 jours

**7 habitudes × 7 semaines = 49 jours pour reprendre le contrôle de tes journées.**

R7 Winter Arc est une application Android de discipline et de productivité, simple et 100 % locale : tu choisis 7 habitudes, tu les coches chaque jour pendant 49 jours, et tu suis ta régularité semaine après semaine. Pas de compte, pas de serveur, pas de publicité.

![Écran Aujourd'hui](screenshots/01-aujourdhui.png)

## Nouveautés v2.14

- **Android 16 / API 36** : `compileSdk` et `targetSdk` passés à 36.
- **Clavier (IME)** : l'écran tient compte de la hauteur du clavier, pour
  qu'il ne couvre ni le champ mot de passe ni la navigation du bas
  (affichage bord à bord déjà géré depuis la v2.9).
- Aucune permission ajoutée (toujours 3 : notifications, redémarrage,
  biométrie), aucune fonction retirée.
- Mise à jour par-dessus la v2.13 : même certificat de signature, tes
  données sont conservées (ne désinstalle pas, n'efface pas les données).

## Le principe

- **7 habitudes** choisies dans une liste de routines proposées (discipline, santé, travail, lecture…) **ou décidées librement par toi** (1 à 7 habitudes personnelles, modifiables à tout moment).
- **49 jours** (7 semaines) de suivi, avec un score du jour et une grille de régularité habitudes × jours.
- **Journée difficile** : un mode versions courtes pour les jours compliqués, sans culpabilisation — l'objectif est de ne pas casser la chaîne.
- **Mode continuité** après les 49 jours : on continue mois après mois, sans repartir de zéro.

## Fonctionnalités

- **Aujourd'hui** : habitudes du jour à cocher, score du jour, coach local (conseils hors ligne, sans clé ni réseau), tâches du jour.
- **Plan** : grille de la semaine (habitudes × jours, correction des 7 derniers jours) et **objectifs découpés en étapes** à cocher.
- **Tâches** : tâches du jour, renommer / reporter / supprimer, historique de la semaine.
- **Sommeil** : coucher, lever, durée calculée, qualité sur 10, moyennes de la semaine et du mois.
- **Bilan** : tableau de bord mensuel (régularité, meilleure habitude, jours réussis, sommeil, tâches, objectifs) et bilan hebdomadaire partageable.
- **Rappels** matin et soir, aux heures que tu choisis.
- **4 thèmes** (sombre, clair, indigo, papier) et **4 dispositions** de l'écran Aujourd'hui (anneau, cartes, grille, ligne du temps).
- **3 langues** : français, anglais, arabe (avec affichage de droite à gauche).
- **Sécurité locale** : mot de passe à l'ouverture (haché et salé, jamais en clair), empreinte digitale et/ou identification faciale du téléphone en option — au toucher seulement, jamais d'invite automatique. Le mot de passe reste toujours disponible en secours.
- **Photo de profil locale** optionnelle, gardée uniquement sur le téléphone.

## Captures d'écran

Données de démonstration fictives. L'interface a continué d'évoluer depuis certaines captures (thèmes et dispositions supplémentaires).

| Routine : tes 7 habitudes | Semaine : grille de régularité |
|---|---|
| ![Routine](screenshots/02-routine-7-habitudes.png) | ![Semaine](screenshots/03-semaine.png) |

| Tâches du jour | Sommeil |
|---|---|
| ![Tâches](screenshots/04-taches.png) | ![Sommeil](screenshots/05-sommeil.png) |

| Objectifs en étapes |
|---|
| ![Objectifs](screenshots/06-objectifs.png) |

## Installer l'APK

1. Télécharge [`apk/R7-Winter-Arc-v2.14.apk`](apk/R7-Winter-Arc-v2.14.apk) sur ton téléphone Android (Android 8.0 ou plus récent).
2. Ouvre le fichier et accepte l'installation. Si Android le demande, autorise l'installation depuis cette source (c'est normal pour un APK installé hors Play Store).
3. Au premier lancement : choisis ta langue, crée ton mot de passe, choisis ta routine (liste ou habitudes personnelles), tes horaires et ta date de début.

Guide complet pas à pas : [GUIDE-INSTALLATION.md](GUIDE-INSTALLATION.md)

Empreinte SHA-256 de l'APK v2.14 :

```
226bc6f74b3780d805e9d9d50ea16a1c3e3339579b736f410e19ba068697eeef
```

## Confidentialité : 100 % local

- **Aucun compte, aucun serveur, aucune connexion réseau nécessaire.** Toutes tes données (habitudes, tâches, sommeil, objectifs) restent sur ton téléphone.
- Le mot de passe est stocké **haché et salé** (PBKDF2), jamais en clair, et n'est **jamais exporté**.
- La photo de profil et l'éventuelle clé IA restent sur l'appareil et ne sont **jamais exportées**.
- L'app ne stocke **aucune donnée biométrique** : c'est Android qui vérifie l'empreinte ou le visage.
- Pour changer de téléphone : **export / import JSON** manuel depuis les réglages. Le fichier exporté ne contient ni mot de passe, ni photo, ni clé.
- L'APK publié ici démarre **vide** : il ne contient les données d'aucun utilisateur. Au premier lancement, c'est ton propre profil que tu crées.

## Compiler depuis les sources

Code source Android natif en **Kotlin** (Views, aucune dépendance AndroidX), package `com.r7winterarc.app`, version 2.14 (versionCode 24), minSdk 26, targetSdk 36.

Le script [`manual-build.py`](manual-build.py) compile sans Gradle, avec le SDK Android et un compilateur Kotlin. Il se configure par variables d'environnement (aucun chemin personnel, aucun secret dans le dépôt) :

```bash
export ANDROID_HOME=/chemin/vers/android-sdk
export JAVA_HOME=/chemin/vers/jdk-17
export KOTLIN_HOME=/chemin/vers/kotlin   # ou KOTLIN_COMPILER_JAR / KOTLIN_STDLIB_JAR
python3 manual-build.py
```

Par défaut, le script produit un APK **non signé** dans `build/`. Pour signer avec ta propre clé :

```bash
export R7_KEYSTORE=/chemin/vers/ta-cle.jks
export R7_KEYSTORE_PASSWORD='...'
export R7_KEY_ALIAS='...'
export R7_KEY_PASSWORD='...'
python3 manual-build.py
```

> ⚠️ Ne publie **jamais** ta clé de signature (`.jks` / `.keystore`) ni ses mots de passe dans un dépôt. Le `.gitignore` de ce projet les exclut déjà.

Tests de logique et de sécurité (JVM, sans émulateur) : dossier [`tests/`](tests/) — 152 tests (logique métier, habitudes, sommeil, objectifs, hachage du mot de passe, verrouillage).

## Limites honnêtes

- **Coach IA** : le coach **local** (hors ligne, sans clé) fonctionne. L'appel réseau vers un fournisseur d'IA externe n'est **pas branché** dans cette version : une clé peut être enregistrée chiffrée sur l'appareil, mais aucun message n'est envoyé à un service d'IA.
- **Synchronisation cloud** : il n'y a **pas** de synchronisation automatique (pas de Google Drive). Le transfert entre appareils se fait par **export / import JSON** manuel.
- **Mot de passe oublié** : si aucune biométrie n'est activée, il n'y a pas de récupération — il faut réinitialiser l'app (données perdues sauf sauvegarde exportée). Note ton mot de passe en lieu sûr.
- **Visage** : l'identification faciale du téléphone est généralement moins sûre que l'empreinte ; le mot de passe reste le secours.
- L'APK est installé hors Play Store : Android affichera l'avertissement habituel pour les sources inconnues.

## Structure du dépôt

```
app/            code source Android (Kotlin)
tests/          tests JVM (logique + sécurité)
screenshots/    captures de démonstration (données fictives)
apk/            APK prêt à installer (v2.14)
manual-build.py compilation sans Gradle (configuration par variables d'environnement)
README.md       ce fichier
GUIDE-INSTALLATION.md  guide d'installation pas à pas
```
