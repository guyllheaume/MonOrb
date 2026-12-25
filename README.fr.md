# MonOrb

<p align="center"><img src="docs/logo.png" width="180" alt="Logo MonOrb"></p>

**La lentille vivante de ton téléphone, accrochée à sa caméra.**

[English version](README.md)

MonOrb affiche une capsule permanente autour de la caméra frontale — le
**Monocle** — et un panneau dépliant — le **Board** — par-dessus les
autres applications. Pas de copie de Dynamic Island, pas d'accès aux
notifications : seulement les informations que tu choisis, toujours à
portée d'œil et de pouce.

> État : version publique 1.0.3, testée au quotidien sur un Samsung
> Galaxy S25. Télécharge l'APK depuis la page Releases.

<p align="center">
  <img src="docs/screenshots/home.jpg" width="220" alt="Accueil des réglages MonOrb">
  <img src="docs/screenshots/monocle.jpg" width="220" alt="Monocle autour de la caméra frontale">
  <img src="docs/screenshots/board-heritage.jpg" width="220" alt="Board, présentation Heritage">
  <img src="docs/screenshots/board-orbital.jpg" width="220" alt="Board, présentation Orbital">
  <img src="docs/screenshots/permissions.jpg" width="220" alt="Autorisations, chacune indépendante">
</p>

## Le Monocle

La capsule entoure la caméra frontale et peut afficher, à gauche et à
droite, au choix :

- l'heure et la date ;
- la météo (ville choisie à la main, aucune localisation) ;
- l'anneau de batterie autour de la caméra, avec dégradé selon le
  niveau et pulsations en charge ;
- les arcs Wi-Fi et réseau mobile, en double orbite segmentée ;
- le mode sonnerie et Ne pas déranger.

Un tap ouvre le Board, un glisser règle la luminosité. Une onde de
propagation traverse périodiquement la capsule (fréquence réglable),
les animations tournent à 30, 45 ou 60 fps, et un anti-marquage OLED
toujours actif décale imperceptiblement l'ensemble pour protéger
l'écran.

## Le Board

Deux présentations, au choix :

- **Heritage** : trois lignes de tuiles (grandes, fines, pastilles),
  capacités 3-2-5, éléments déplaçables d'une ligne à l'autre.
- **Orbital** : une orbe centrale, des satellites et des filins-infos,
  neuf lieux numérotés, arc de luminosité intégré.

Éléments disponibles : heure, batterie (avec infos de charge), son,
date, météo, prochain rendez-vous, favoris (tes applications), torche,
Ne pas déranger. L'orbe MonOrb flotte au-dessus du Board, deux points
lumineux parcourent son orbite en sens opposés et partent en onde
vers les arcs à l'équateur. Une tuile Quick Settings optionnelle peut,
au choix, afficher/masquer le Monocle, ouvrir/fermer le Board ou
afficher les applis favorites. Le Board se ferme dès qu'un élément ouvre une
application ou au geste système (retour, accueil, récents) ; les
interrupteurs sur place le gardent ouvert.

## Pourquoi un service d'accessibilité ?

C'est le seul moyen, sans superposition système, d'afficher le Monocle
cliquable dans la barre de statut et le Board par-dessus les autres
applications, et de détecter les changements de fenêtre (placement,
plein écran, fermeture du Board).

Ce que le service **ne fait pas** :

- il ne lit pas le contenu de l'écran
  (`canRetrieveWindowContent=false`) ;
- il ne lit pas les notifications — MonOrb n'a aucun accès aux
  notifications, c'est un choix de conception ;
- il ne lit pas les saisies et n'agit jamais à ta place.

Détail complet : [PRIVACY.md](PRIVACY.md).

## Autorisations

Chaque autorisation est indépendante et visible dans
**Réglages > Autorisations**, avec son état et un bouton
Autoriser / Révoquer. Refuser l'une ne bloque que la fonction
concernée :

| Autorisation | Sert à | Sans elle |
|---|---|---|
| Service d'accessibilité | Afficher Monocle et Board | MonOrb ne peut rien afficher |
| Téléphone | Niveau de signal mobile (arc réseau) | Arc réseau à zéro |
| Calendrier | Prochain rendez-vous (lecture seule) | Pas de rendez-vous affiché |
| Ne pas déranger | Mode muet depuis le Board | L'action ouvre les réglages système |
| Luminosité (écriture réglages) | Glisser pour régler la luminosité | Le glisser ne change rien |
| Accès réseau, état Wi-Fi/réseau | Météo et arcs | Autorisations normales Android, accordées à l'installation |

## Installation (sideload)

1. Télécharge l'APK depuis les [Releases GitHub](https://github.com/guyllheaume/MonOrb/releases)
   et installe-le. Android peut
   afficher une alerte Play Protect pour une application hors Play
   Store : c'est attendu pour un sideload.
2. Ouvre MonOrb, puis **Autorisations > Service d'accessibilité** et
   active MonOrb.
3. Si le service est grisé (« réglages restreints ») : infos de
   l'application MonOrb > menu ⋮ > « Autoriser les réglages
   restreints », puis reviens activer le service. Le guide est aussi
   dans l'application, page Autorisations.
4. Autorise, si tu le souhaites, téléphone et calendrier.

Android 8.0 (API 26) minimum. Pensé pour les écrans à caméra
frontale centrée ; la géométrie est calibrable dans les réglages.

**Mises à jour avec Obtainium.** Installe [Obtainium](https://obtainium.imranr.dev/), touche le badge ci-dessous (ou Ajouter une appli et colle l'adresse de ce dépôt), et les nouvelles versions signées te seront proposées en mise à jour, directement depuis GitHub. Sans store ni compte.

[![Add to Obtainium](https://img.shields.io/badge/Add_to_Obtainium-6750A3?style=for-the-badge)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/guyllheaume/MonOrb)

## Réglages

Monocle (éléments, forme, animations, calibrage), Board (éléments,
forme, orbe, favoris, calendriers), Apparence (accent et couleurs),
Météo, Comportement (dont la langue : Système, Français ou English), Autorisations. Export et import des réglages en
fichier JSON depuis la page Autorisations — sans diagnostic, sans
rendez-vous, sans météo ni ville.

## Construire

Java natif, sans AndroidX, sans Gradle : les scripts pilotent
directement `aapt2`, `javac`, `d8`, `zipalign` et `apksigner` d'un SDK
Android local (JDK 17, build-tools 35, plateforme android-35 ;
chemins en tête de `build.sh`, à adapter).

```sh
bash build.sh          # bêta debug, signature de développement
bash build-release.sh  # release R8, signature via variables
                       # d'environnement (voir RELEASE.md)
```

La clé de signature de release n'est jamais dans le dépôt ; les APK,
keystores et sorties de build sont exclus par `.gitignore`.


## Un mot de l'auteur

Je ne suis pas développeur, je n'ai aucune compétence technique.
Vraiment aucune. L'appli a été codée entièrement par l'IA, qui a
exécuté ma vision.

Ce n'est probablement pas parfait, mais MonOrb répond à son
objectif : donner des infos de manière visuelle et attrayante, en
étant stable, peu gourmande et respectueuse.

## Licence

MonOrb est un logiciel libre, publié sous
[GNU General Public License v3.0](LICENSE) (GPL-3.0) : tu peux
l'utiliser, l'étudier, le partager et le modifier, et les versions
redistribuées doivent conserver les mêmes libertés.
