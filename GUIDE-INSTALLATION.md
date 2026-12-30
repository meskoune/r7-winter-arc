# Guide d'installation — R7 Winter Arc v2.14

Application Android de discipline : 7 habitudes pendant 49 jours (7 semaines),
avec tâches, sommeil, objectifs en étapes et bilan mensuel. 100 % locale,
sans compte et sans connexion.

## 1. Installer

1. Télécharge le fichier `R7-Winter-Arc-v2.14.apk` (dossier `apk/` du dépôt)
   sur ton téléphone Android (Android 8.0 ou plus récent).
2. Ouvre le fichier téléchargé et appuie sur **Installer**.
3. Si Android demande l'autorisation d'installer depuis cette source,
   accepte-la : c'est le comportement normal pour un APK installé hors
   Play Store.
4. Au premier lancement, accepte l'autorisation **Notifications** si tu veux
   recevoir les rappels du matin et du soir (modifiable ensuite dans les
   réglages de l'app).

L'application démarre **vide** : aucune donnée d'un autre utilisateur n'est
incluse. Tu crées ton propre profil à la première ouverture.

## 2. Premier lancement (4 étapes)

1. **Langue** : français, anglais ou arabe.
2. **Identité et sécurité** : ton prénom et ton nom (affichés uniquement sur
   ton téléphone), création du mot de passe (4 caractères minimum, à
   confirmer), et choix d'activer l'empreinte digitale et/ou
   l'identification faciale si elles sont enregistrées dans ton téléphone.
   - Mot de passe en chiffres seulement : clavier numérique au
     déverrouillage. Lettres + chiffres : clavier complet.
   - ⚠️ Note ton mot de passe en lieu sûr : sans biométrie activée, un mot
     de passe oublié ne peut pas être récupéré.
3. **Routine** : choisis « Choisir dans la liste » (un objectif avec
   7 habitudes proposées, modifiables une par une) ou « Je décide mes
   habitudes » (tes propres habitudes de transformation personnelle, de 1 à 7).
4. **Réglages de départ** : niveau, heures de lever/coucher, heures de
   rappel, date de début (aujourd'hui ou lundi prochain), modules activés
   (Tâches, Sommeil, Objectifs). Un résumé s'affiche avant de commencer
   tes 49 jours.

## 3. Chaque jour (moins de 2 minutes)

- Onglet **Aujourd'hui** : coche tes habitudes et tes tâches du jour.
- **Journée difficile** : active le mode versions courtes les jours
  compliqués, pour garder la chaîne sans te culpabiliser.
- Onglet **Plan** : grille de la semaine (habitudes × jours) et objectifs
  découpés en étapes.
- Onglet **Tâches** : ajoute, renomme, reporte ou supprime tes tâches.
- Onglet **Bilan** : régularité du mois, sommeil moyen, tâches terminées,
  avancement des objectifs, et sous-onglet **Sommeil** pour noter ta nuit
  (coucher, lever, qualité sur 10).
- **Réglages** par l'engrenage en haut : thème (4 choix), disposition de
  l'écran Aujourd'hui (4 choix), langue, habitudes, modules, rappels,
  sécurité, sauvegarde.

## 4. Déverrouillage

À chaque ouverture : tape ton mot de passe, **ou** touche l'icône empreinte
(ou visage) pour ouvrir l'invite de ton téléphone. La biométrie ne se lance
**jamais toute seule**. Le mot de passe fonctionne toujours en secours.

## 5. Sauvegarde et changement de téléphone

- **Exporter** : Réglages → Données & Sauvegarde → Exporter en JSON.
  Garde le fichier en lieu sûr.
- **Importer** : sur le nouvel appareil, installe l'app, puis
  Réglages → Importer une sauvegarde et choisis ton fichier JSON.
- Le fichier exporté ne contient **ni ton mot de passe, ni ta photo de
  profil, ni aucune clé** : après l'import, c'est le mot de passe du nouvel
  appareil qui protège l'app.

Il n'y a pas de synchronisation automatique dans cette version : le
transfert se fait par ce fichier JSON, quand tu le décides.

## 6. Après les 49 jours

L'app propose le **mode continuité** : tu continues mois après mois avec tes
habitudes, sans repartir de zéro.

## 7. Mettre à jour depuis la v2.13

Installe `R7-Winter-Arc-v2.14.apk` **par-dessus** l'ancienne version,
sans désinstaller et sans effacer les données : même certificat de
signature, ton profil, tes habitudes et ton historique sont conservés.
La v2.14 cible Android 16 (API 36) et corrige l'affichage quand le
clavier est ouvert. Vérifie ensuite que la version affichée dans les
réglages est bien **2.14**.

Empreinte SHA-256 de l'APK v2.14 :

```
226bc6f74b3780d805e9d9d50ea16a1c3e3339579b736f410e19ba068697eeef
```

## Confidentialité en résumé

- Données 100 % locales et hors ligne, aucun compte, aucun serveur.
- Mot de passe haché et salé, jamais en clair, jamais exporté.
- Aucune donnée biométrique stockée par l'app : Android fait la vérification.
- Photo de profil gardée uniquement sur le téléphone, jamais exportée.
