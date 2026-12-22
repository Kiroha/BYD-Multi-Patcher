# Waze : recherche d'un sommeil conservant le moteur

Suite : le prototype v3 du 24 octobre 2026 est décrit dans
[WAZE_RETAINED_PAUSE_PROTOTYPE.md](WAZE_RETAINED_PAUSE_PROTOTYPE.md), avec ses
essais et limites. Le présent document conserve les résultats de la recherche
initiale, antérieurs à cette implémentation.

23 octobre 2026. Waze 5.25.5.0 sur BYD Android 10. Objectif demandé : CPU
presque nul hors trajet, sans affichage sur la tablette ou le cluster, avec
réouverture rapide. Le guidage doit continuer pendant un trajet masqué.
L'utilisateur confirme que la projection du cluster utilise Dashcast.

## Résultat actuel

La recherche REA et le diagnostic sur la voiture identifient les points à
modifier, mais **aucun sommeil profond automatique ni gain CPU n'est validé**.
L'APK Waze installé n'a pas été remplacé durant cette investigation. Il conserve
le prototype précédent de préchargement et d'attente du rendu.

Waze possède un arrêt/reprise du fournisseur GPS Android, des capteurs et de
leur watchdog, sans réinitialisation de son moteur. Ce mécanisme pourrait
réduire l'activité lorsque les deux écrans sont masqués et le trajet terminé.
Cependant, une pause GPS isolée laisse le timeout natif d'inactivité fermer
le moteur. Un redémarrage du GPS déjà en file peut également survivre à
l'annulation du watchdog. Ces deux mécanismes doivent être traités avant une
fonctionnalité de sommeil durable.

La transition native d'arrière-plan existe déjà. La référence native
`onAppSleepChanged` examinée appartient à `zspeed.cc` et consulte un getter
Android qui renvoie zéro ; elle n'établit pas une commande de sommeil global.

## Conditions du correctif envisagé

1. Vérifier qu'aucune Activity ou surface Waze n'est affichée, y compris celle
   projetée par Dashcast. Un simple `onPause` ne suffit pas.
2. Exiger un état de trajet explicitement inactif. La valeur initiale
   `DidNotNavigate` peut précéder la restauration native ; un calcul ou un
   remplacement de trajet doit toujours garder Waze actif.
3. Suspendre seulement les abonnements possédés par ce mode, sur le dispatcher
   natif existant. Protéger les redémarrages concurrents du watchdog.
4. Annuler puis réarmer le timeout précis d'inactivité pendant cette pause,
   en conservant la sortie explicite de Waze.
5. Reprendre avant l'affichage ou une nouvelle demande de navigation, puis
   vérifier une position GPS fraîche, le guidage et le cluster.

Les timers ne peuvent pas être suspendus globalement : certains appels à
10–100 ms servent à la connexion, aux URI ou au traitement de navigation.
Des opérations exécutées une fois utilisent elles-mêmes des timers répétitifs
qui s'annulent. Les identifiants de timer sont attribués dynamiquement.

## Dashcast installé : préchargement et cluster

L'APK réellement installé de `com.byd.dashcast`, version `1.9.69-beta` (708),
a été copié en lecture seule. SHA-256 :
`b8565f52ed068469f183ab35ed613eccbf358cd99400e4e22036022bd229199e`.
Les sources locales DashCast Satellite/DevTools ne sont pas attribuées à cet
APK : l'analyse REA porte sur l'artefact de la voiture.

`SurfaceDaemon.createTrustedSlotDisplay` crée un VirtualDisplay. Le chemin
`ClusterService.d -> ProxyClient.launchAndForce -> ProxyBinder.onTransact ->
Phase4TaskVerbs.launchAndForce` lance l'application sur un autre display.
Dans cette dernière méthode, la séquence commence par `am force-stop` pour
le paquet ciblé, puis utilise `am start-activity -S` sur le display demandé.
Le chemin de repli `startPlainOnDisplay` conserve également `-S`.

Ce chemin de lancement détruit donc une session préparée avant de relancer
l'application. Pour une reprise rapide de Waze sur le cluster, il faudrait
préférer le déplacement/réaffichage de sa tâche existante, et réserver l'arrêt
forcé à une récupération explicitement nécessaire. Modifier seulement Waze
ne neutralise pas un arrêt forcé demandé de l'extérieur.

Il s'agit d'un constat statique sur un chemin atteignable du service cluster,
pas d'une preuve qu'il explique toutes les ouvertures lentes de l'utilisateur.
L'exécution effective de ce chemin pendant un essai cluster n'a pas été capturée.
Aucune modification ou réinstallation de Dashcast n'a été effectuée.

Preuves REA : `ev_fd4b3dad9068c02493bc9dd7a53970eec3b00528dec65d527eb083cdd4b71b92`
(VirtualDisplay),
`ev_7bf47de1a7c1f15a8aa486d77916fa0fdcc2b13322af564fc3bb53ed3a47f471`
(service cluster),
`ev_c0e277a0190f683a65258d9b958a160cb379295fe31e7c0c5f8661b713c4fb3f`
(arrêt puis lancement) et
`ev_62e52940f962d182f36a4f0277d8c5a34e692232036b6ad3a01baebf2922303e`
(appel Binder). Enregistrements complets dans
`app/build/waze-idle/dashcast-inspection/rea-evidence.json`.

## Diagnostic effectué

Un APK d'instrumentation distinct, signé avec le certificat de la cible, a été
testé dans la VM puis sur la voiture. Il initialise Waze par son service de
préchargement, sans Activity, attend 15 secondes puis agrège des piles Java
à 5 Hz pendant 20 secondes et lit deux snapshots CPU par thread.

Sur la voiture : 100 prélèvements, 110 clés de piles, aucune troncature signalée.
L'accueil BYD reste affiché avant et après. Aucun crash ou ANR candidat n'est
trouvé dans la fenêtre de logs examinée. Le paquet diagnostic a ensuite été
retiré ; Waze et ses données n'ont pas été désinstallés.

Le CPU mesuré sous instrumentation est de 15,41 % d'un cœur, dont 5,486 % pour
le thread du diagnostic. **Ce n'est pas une référence de consommation normale**
et soustraire son seul thread ne corrige pas les autres effets de la collecte.
Les workers Kotlin sont observés en attente dans 2 092/2 100 observations ;
aucune boucle active permanente n'est établie par cette mesure.

L'instrumentation peut arrêter le processus en se terminant : l'absence de
Waze après ce diagnostic ne démontre pas une fermeture naturelle. Le marqueur
de préchargement est restauré dans `finally`, qui ne peut toutefois pas
s'exécuter après une destruction du processus. La durée reste nominalement
bornée, sans garantie lorsqu'un appel au thread principal se bloque.

## Preuves et suites

- Analyse moteur, REA et callbacks natifs :
  `app/build/waze-idle/deep-sleep/engine-analysis.md`.
- États de navigation, surfaces, GPS et course du watchdog :
  `app/build/waze-idle/deep-sleep-visibility.md`.
- Getters natifs de route examinés :
  `app/build/waze-idle/deep-sleep/navigation-snapshot-analysis.md`.
- Décodage ARM64 et correspondance des slots :
  `app/build/waze-idle/deep-sleep-native/root-audit.json`.
- Diagnostic, sources et résultats bruts :
  `app/build/waze-idle/deep-sleep-probe/` et `runtime-car/`.

Les preuves REA portent notamment les identifiants
`ev_6a64814596cfad5c9a619d3398c2ae9a46a7374364a361d273410233b6c39a6f`
(arrêt GPS),
`ev_d9f78094a15d2eb1d0f7508e7c8766939e65d5fb0f7623962f8b4ad7a676a7e5`
(redémarrage déjà en file) et
`ev_6d990e7f61811b49afa06184d8d4fc1d90551b06101b8ec60b9887f7aa0e6312`
(restauration du listener de navigation). Ces deux dernières références sont
citées par l'audit de visibilité ; elles n'ont pas été exportées dans les JSON
locaux. Les dossiers d'analyse contiennent les enregistrements complets des
appels REA exportés pour le moteur et Dashcast, avec leurs limites.

Le CPU/GPU quasi nul, la conservation après veille du véhicule, la reprise du
GPS et la latence de la carte ne sont pas démontrés. Aucune option ni release
du patcher n'a été modifiée pour présenter cette recherche comme terminée.
