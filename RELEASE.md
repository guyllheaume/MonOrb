# MonOrb — préparation release (checklist)

État au 2026-12-21 (après la salve 1.9.7) : préparation GitHub avancée.
Rien n'est publié, aucune clé release n'existe, le dossier n'est pas
encore un dépôt git. `build.sh` (debug/sideload) reste la voie des
bêtas ; `build-release.sh` est prêt mais n'a pas encore été exécuté de
bout en bout.

## Fait le 2026-12-21

- [x] `README.md` complet : Monocle/Board Heritage+Orbital, pourquoi
  l'accessibilité et ce qu'elle ne lit pas, tableau des autorisations
  et dégradation gracieuse, installation sideload + réglages
  restreints, build, état bêta honnête.
- [x] `PRIVACY.md` : aucune collecte, accessibilité sans lecture de
  contenu/notifications/saisies, calendrier local optionnel, météo
  Open-Meteo ville manuelle sans GPS, backup borné, export sans
  données sensibles.
- [x] Scan secrets sur les fichiers publiables (sources, manifest,
  ressources, scripts, docs) : aucun secret réel. Seules mentions :
  variables d'environnement de signature dans `build-release.sh` et
  le mot de passe debug historique « android » dans `build.sh`
  (inutilisable sans `debug.keystore`, exclu du dépôt ; à retirer ou
  assumer avant publication, voir ci-dessous).
- [x] `.gitignore` vérifié : 139 APK + idsig, `debug.keystore`,
  archives `.tgz`, `.bak`, audits et notes conso internes exclus.
  Le dossier n'étant pas un dépôt git, rien n'a pu être stagé.
- [x] Autorisations dans l'appli : une case par autorisation avec
  état et bouton Autoriser / Révoquer (réglages système), accès
  réseau informatif inclus ; refus téléphone/calendrier vérifiés en
  dégradation gracieuse.

## Licence : proposée, pas tranchée

- **MIT** : ouverture maximale, réutilisation libre y compris
  commerciale, aucune obligation de repartager. Simple à comprendre.
- **Apache-2.0** : comme MIT, plus protection brevets explicite.
- **GPL-3.0** : copyleft, les versions modifiées distribuées doivent
  rester libres ; c'est la licence majoritaire de l'écosystème
  « islands » open source, donc compatible avec leurs forks.
- Recommandation à discuter : GPL-3.0 si l'objectif est de rejoindre
  cet écosystème et d'éviter une reprise fermée ; MIT si l'objectif
  est la diffusion maximale sans friction. Décision Vincent, puis
  ajout du fichier `LICENSE` correspondant. Sans licence, code
  public = tous droits réservés.

## Plan de version release

- Bêta courante : 1.9.7 (parent), versionCode dans la continuité.
- Première release GitHub proposée : **1.0.0**, versionCode supérieur
  à la dernière bêta (jamais de retour en arrière), APK signé clé
  release attaché à la Release GitHub avec SHA-256 publié.
- Prévenir : signature release différente de la debug = désinstallation
  nécessaire la première fois pour les installations sideloadées,
  réglages perdus sauf export JSON préalable (import après).
- Avant le tag : premier build release R8 testé sur appareil,
  captures README, choix licence, scan de l'historique git.

## Fait dans cette passe

- [x] `.gitignore` : keystores (`*.keystore`, `*.jks`, `debug.keystore`…),
  APK/AAB/idsig, `build/`, `build-release/`, secrets locaux (`.env*`,
  `local.properties`, `signing.properties`), archives et `.bak`, audits
  internes `AUDIT-*.md` (retirer la ligne si publication voulue).
- [x] `build-release.sh` séparé : R8 (shrinking + obfuscation des membres,
  `proguard-rules.pro` + règles keep générées par aapt2), signature
  uniquement via variables d'environnement (`MONORB_KEYSTORE`,
  `MONORB_KEY_ALIAS`, `MONORB_KEYSTORE_PASSWORD`, `MONORB_KEY_PASSWORD`),
  mots de passe lus par apksigner via `env:` (jamais en argument, jamais
  affichés). Échec propre avant tout build si signature, plateforme SDK
  ou R8 manquent. Version relue depuis `build.sh` (pas de bump ici),
  avertissement si le nom contient alpha/beta/debug.
- [x] Description du service d'accessibilité à jour
  (`res/values/strings.xml`, config inchangée : `canRetrieveWindowContent=false`,
  seul `typeWindowStateChanged`) : Monocle + Board par-dessus les autres
  applis, détection des changements de fenêtre pour placement/plein écran,
  aucune lecture du contenu, des notifications ou des saisies.
- [x] Backup borné branché au manifest : `res/xml/backup_rules.xml`
  (API < 31) et `res/xml/data_extraction_rules.xml` (API 31+, cloud +
  transfert) excluent `sharedpref/settings.xml` et tous les autres
  domaines. Voir « Vigilance backup » ci-dessous.

## Vigilance

### Backup : exclusion totale des prefs, faute de mieux
Toutes les préférences vivent dans un seul fichier `settings.xml`
(`Prefs.NAME = "settings"`) qui mélange réglages et données sensibles :
diagnostic (`windowsDump`, `windowDiag`, `brightnessDiag`, `eventDiag`),
prochain rendez-vous (`eventTitle`, `eventBegin`, `eventAllDay`),
localisation météo (`weatherCity`, `weatherLat`, `weatherLon`) et caches
météo. Android ne sait pas exclure des clés individuelles d'un fichier de
préférences : le fichier entier est donc exclu, et **les réglages ne sont
pas restaurés** par la sauvegarde/transfert.
- [ ] Avant release : scinder les prefs en deux fichiers — réglages
  (sauvegardables, à inclure explicitement dans les règles) et
  cache/diagnostic/RDV/météo (exclus) — puis resserrer les règles XML.
  Touche `Prefs.java` et ses appelants : hors périmètre de cette passe.

### Diagnostic encore bavard (non touché : autre agent sur RingController)
`RingController.java` persiste toujours dans `settings` : `windowsDump`
(dump des fenêtres, écrit seulement quand il change), `windowDiag`,
`brightnessDiag`, `eventDiag` (qui contient le titre du prochain
rendez-vous) ; `MainActivity` les affiche dans l'écran de diagnostic.
Aucun `Log.*` dans le code, c'est déjà ça. Avant une release publique :
- [ ] Ne plus persister le diagnostic (mémoire seulement) ou le réserver
  aux builds debug ; ne jamais y mettre de titre de rendez-vous.
- [ ] Purger les clés diagnostic existantes à la migration (les installs
  actuelles les ont déjà sur disque, même si le backup les exclut).
- [ ] Décider si l'écran de diagnostic reste visible pour l'utilisateur
  final, et sous quelle forme (bouton « copier » pour un rapport de bug
  reste utile, à condition d'en retirer RDV et localisation).

### R8 présent mais jamais exercé
`r8.jar` existe dans `~/workspace/tools/android-sdk/cmdline-tools/latest/lib/`
(sans manifest principal : invoqué par `com.android.tools.r8.R8`).
- [ ] Premier build release réel à valider sur appareil : service
  d'accessibilité, tuile Quick Settings, Board Heritage/Orbital, réglages.
  Aucune réflexion dans le code, risque faible mais non nul.
- [ ] Archiver `build-release/mapping.txt` hors dépôt à chaque release
  publiée (déobfuscation des crashs), jamais le publier.
- [ ] Pas de shrinking de ressources sans AGP : accepté pour l'instant
  (APK déjà petit), à réévaluer si la taille devient un sujet.

### targetSdk 35, Play visera 36
SDK local au 2026-12-19 : seule la plateforme `android-35` (build-tools
35.0.0). `build-release.sh` garde donc 35 par défaut (`MONORB_TARGET_SDK`
pour surcharger, échec propre si la plateforme est absente).
- [ ] Installer `platforms;android-36` (+ build-tools assortis), builder
  avec `MONORB_TARGET_SDK=36`, tester le comportement Android 16
  (fenêtres/overlay accessibilité, plein écran, tuile QS) avant soumission.
- [ ] Vérifier l'exigence targetSdk Play en vigueur au moment de soumettre
  (elle monte chaque année) plutôt que de se fier à cette note.

## Checklist publication

### Clé de signature (à créer par Vincent, pas par un agent)
- [ ] Créer le keystore release hors du dépôt (ex. `~/.monorb/`), mot de
  passe fort, alias stable. Ne jamais le committer (`.gitignore` couvre,
  mais vérifier avant le premier push).
- [ ] Sauvegarder keystore + mots de passe en au moins deux endroits sûrs
  (gestionnaire de mots de passe + copie hors ligne). Perte de la clé
  hors Play App Signing = impossible de mettre à jour l'appli.
- [ ] Pour Play : activer Play App Signing (Google garde la clé de
  signature finale, la clé locale devient clé d'upload, récupérable).

### GitHub
- [ ] Choisir privé d'abord ou public d'emblée ; nom du dépôt.
- [ ] Avant premier push : vérifier qu'aucun keystore/APK/audit n'est
  stagé (`git status`), lancer un scan de secrets sur l'historique.
  Le dossier contient `debug.keystore` et ~200 APK : ignorés, mais un
  `git add -f` les ferait entrer — ne pas forcer.
- [x] README : ce que fait MonOrb (Monocle/Board), captures, pourquoi un
  service d'accessibilité (et ce qu'il ne lit pas), installation
  (sideload : alerte Play Protect, réglages restreints à débloquer),
  build debug/release, vie privée en résumé.
- [ ] Licence : choisir (propositions documentées ci-dessus) (MIT/Apache-2.0 si ouverture simple, GPL si
  copyleft voulu) et ajouter le fichier `LICENSE`. Sans licence, le code
  public reste « tous droits réservés » par défaut.

### Privacy (politique de confidentialité)
- [x] `PRIVACY.md` rédigée en cohérence avec le code ; reste à la
  publier (GitHub Pages ou lien dépôt) : service d'accessibilité sans lecture de contenu ni de
  notifications ; calendrier lu localement pour le prochain rendez-vous
  (permission optionnelle) ; météo via Open-Meteo (ville choisie à la
  main, coordonnées envoyées à `api.open-meteo.com` /
  `geocoding-api.open-meteo.com`, aucune localisation GPS) ; aucun compte,
  aucun analytics, aucune donnée envoyée ailleurs ; backup borné (voir
  ci-dessus).
- [ ] Formulaire Data safety Play aligné mot pour mot avec cette page.

### Play Store (si voie Play retenue)
- [ ] Compte développeur, fiche (captures, icône, description FR/EN ?).
- [ ] AAB obligatoire : `build-release.sh` produit un APK signé (voie
  GitHub/sideload). Pour Play, ajouter une voie AAB (bundletool absent du
  SDK actuel : à installer, ou passer à Gradle/AGP — décision à prendre).
- [ ] Déclaration d'usage du service d'accessibilité : justification
  (affichage Monocle/Board, pas de lecture de contenu), vidéo de démo
  montrant l'activation et l'usage, description du service cohérente.
  C'est le point de revue le plus sensible pour cette appli.
- [ ] Justifier chaque permission sensible : `READ_CALENDAR` (prochain
  RDV, optionnel), `WRITE_SETTINGS` (luminosité), `READ_PHONE_STATE`
  (niveau réseau), `ACCESS_NOTIFICATION_POLICY` (mode sonnerie/Ne pas
  déranger). Retirer toute permission qui ne sert plus avant soumission.
- [ ] targetSdk 36 (voir ci-dessus) + tests sur Android 16.
- [ ] Test fermé/ouvert selon les exigences du compte au moment venu.

### Avant chaque release
- [ ] Bump version dans `build.sh` (source unique relue par
  `build-release.sh`) ou surcharge explicite des variables de version.
- [ ] Build release, installation sur appareil réel par-dessus la bêta
  (signature différente = désinstallation nécessaire la première fois,
  réglages perdus : prévenir les testeurs).
- [ ] Vérifier `apksigner verify` (fait par le script) et noter le
  SHA-256 publié à côté de l'APK sur GitHub Releases.
