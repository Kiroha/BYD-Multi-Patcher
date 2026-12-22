# Réduction des réveils du rendu Waze — prototype

23 octobre 2026. Cible : Waze 5.25.5.0, avec le préchargement silencieux déjà
validé lors d’un cycle véhicule. Ce complément ne suspend pas tout Waze.

## Mesures avant modification

Sur la voiture, avec scrcpy ouvert et sans projection sur le cluster :

- Carte visible, relevé de 8,28 s : environ 32,5 % d’un cœur pour les threads
  suivis, dont 24,27 % pour le RenderThread principal.
- Application masquée, relevé de 12,27 s : environ 4,7 % d’un cœur, dont 0,65 %
  pour ce RenderThread, 1,47 % pour le thread natif et 0,33 % pour Waze Timer.

Ce sont des échantillons courts. Le rendu actif consomme déjà beaucoup moins
après masquage. Le gain maximal visé par cette modification est donc modeste ;
le GPU n’a pas été mesuré. Les minuteries publient aussi du travail natif et
ne constituent pas toutes des réveils inutiles.

## Changement expérimental

Deux méthodes de `com.waze.bl.e`, dans classes7.dex :

- `run()` recontrôle la file de travaux et le drapeau d’arrêt sous le même
  moniteur que l’attente. Sans SurfaceManager enregistré ni travail en attente,
  le délai passe de 16 à 100 ms. Avec une surface enregistrée, les 16 ms restent
  conservées. Le travail en attente est traité sans cette attente.
- `h()` conserve la décision d’arrêt originale et notifie le moniteur pour
  réveiller le thread. Les threads conservés en mémoire gardent leur politique
  d’origine.

Les travaux et les enregistrements de surface passent par `execute()`, dont la
notification est conservée. Le nouveau contrôle sous verrou ferme une course
où une notification pouvait arriver juste avant l’attente. Aucun arrêt du GPS,
aucun ralentissement global des minuteries ni gel de processus n’est ajouté.

« Sans SurfaceManager enregistré » ne signifie pas absence de contexte EGL :
le callback Godot existant peut conserver une surface EGL hors écran. Ses
callbacks inspectés ne révèlent pas de travail de dessin périodique à maintenir
pendant cette attente. Cette observation statique ne démontre pas un gain GPU.

Preuves REA et limites :
`app/build/waze-idle/quiet-background/analysis/render-idle-audit.md`.
L’audit des minuteries est conservé dans `runtime/timer-rea-evidence.json`.
Les piles natives n’ont pas pu être capturées : debuggerd exige root sur cette
voiture ; aucune élévation de privilèges n’a été tentée.

Un essai du simpleperf préinstallé, limité au paquet Waze et à une seconde,
n’a produit aucune capture. Il a néanmoins assoupli implicitement la politique
de mesure du système : `perf_event_paranoid` est passé de 3 à 1 et
`security.perf_harden` a été observé à 0. Le réglage a été remis à 1 et le retour
de `perf_event_paranoid` à sa valeur initiale 3 a été vérifié. Aucun autre
enregistrement n’a été tenté. Preuve : `runtime/simpleperf-baseline-check.json`.

Un module de préparation de manifeste `native-profile/manifest_profile.py`
permettrait une release `profileable` à partir d’Android 10. Ses quatre tests
passent, mais **aucun APK portant ce changement n’a été signé ou installé**.
Il ne constitue pas une solution validée aux restrictions de profilage de cette
voiture. La version installée reste le correctif de rendu décrit ci-dessous.

## Vérification et essai

- Entrée et méthodes épinglées ; seulement deux méthodes modifiées, 52 482 autres
  méthodes vérifiées inchangées.
- Tests de concurrence : travail déjà en file, notification, enregistrement de
  surface, arrêt et conservation des threads persistants. Quatre mutations du
  DEX sont rejetées par les gardes.
- Les 11 DEX passent les contrôles d’intégrité. Tous les autres contenus APK,
  dont manifeste et helpers de préchargement, sont identiques à l’entrée.
- Signatures v2/v3 et alignement 16 Kio vérifiés.
- VM : initialisation silencieuse, puis ouvertures manuelles et retours à
  l’accueil, pendant un essai de 61,55 s. Aucun crash, ANR, VerifyError ou erreur
  EGL observé. La VM affiche son parcours de configuration et ne permet pas
  de valider la carte authentifiée ou le cluster.

Le prototype est installé sur la voiture en conservant les données et les trois
splits. L’utilisateur confirme une carte normale, puis le retour à l’accueil.
Aucun crash, ANR ou VerifyError n’est observé dans les traces de cet essai.

Le premier relevé après modification indique 9,57 % d’un cœur, avec notamment
1,23 % pour la compilation JIT. Un second relevé à l’accueil, sur 25,22 secondes,
indique 6,98 % d’un cœur ; le RenderThread le plus actif représente 0,436 %, le
thread natif 1,90 % et le JIT encore 0,36 %. L’ancien relevé était de 4,7 %, avec
un autre processus et un historique de cache différent : **aucune baisse globale
du CPU n’est démontrée**, et la baisse numérique du RenderThread ne suffit pas
à prouver un gain causal sur ces seuls échantillons.

Les changements de contexte volontaires mesurés sur deux threads RenderThread
actifs sont d’environ 17,7/s et 10,72/s. Cela est compatible avec une attente
de 100 ms, mais ces compteurs incluent d’autres attentes et notifications.
Le GPU reste non mesuré. Preuves et limites : `runtime/comparison.json`,
`hidden-settled-after-quiet.json` et `render-context-switches.json`.

Il ne faut pas élargir le délai à toutes les surfaces qui n’ont pas dessiné une
frame : `r.i()==false` peut correspondre à une surface visible sans nouvelle
frame. Les événements de surface ne notifient pas tous ce moniteur. Une pause
plus large demanderait un lien de réveil supplémentaire et une validation du
guidage, du GPS, de la voix et du cluster ; aucune pause native globale n’est
établie par cet essai.

## Artefacts

Dossier : `app/build/waze-idle/quiet-background/prototype/`.

- Voiture : `quiet-background-car.apk`, SHA-256
  `ea298138180cff30f8c50f9fb031c66b6ce44f7ee9a46d5b98f2cfaa160ffadf`.
- VM : `quiet-background-vm.apk`, SHA-256
  `59dbefcfb3457ce1bb9e2a0b741d636346305491935f228c3f08039b773412b1`.
- Retour arrière : APK de préchargement v4 précédent, même signature et
  installation en mise à jour conservant splits et données.

Aucune intégration de ce prototype dans le patcher ou ses releases n’a été faite.
Le cycle véhicule et le cluster n’ont pas été réessayés avec ce complément.
