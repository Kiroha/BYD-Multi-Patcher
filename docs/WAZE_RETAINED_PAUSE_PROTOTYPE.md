# Waze : rétention et pause des abonnements — prototype v4

24 octobre 2026. Cible exacte : Waze 5.25.5.0, Android BYD 10, ARM64.
Objectif : réduire l'activité masquée et garder Waze préparé pour une ouverture
rapide. Zéro CPU/GPU est une cible, pas un critère de réussite.

## APK complet pour une autre voiture

Utiliser `Waze/output/Waze-5.25.5.0-BYD-retained-pause-v4-complet.apk`, SHA-256
`ee7ebc80c402542d372be43ac7c78ffcd5b8485d20e26e5b44c7f698ddab0ffe`.
Une copie vérifiée est disponible dans
`C:\Users\carre\Downloads\Waze-5.25.5.0-BYD-retained-pause-v4-complet.apk`.
Il s'agit d'un APK unique complet, non debuggable, pour Android 10 minimum
(API 29), ARM64. L'ancien nom `Waze-5.25.5.0-BYD-retained-pause-v4.apk`
désigne désormais ce même APK complet. Installer en mise à jour sans désinstaller
Waze ni effacer ses données.

Le fichier distribué précédemment sous cet ancien nom, SHA-256 `660fa1…aab0`,
était uniquement la base : il manquait notamment `libwaze.so`, livré dans le
module ARM64 de l'APKM. L'installation sur notre voiture conservait ses trois
modules déjà présents ; une installation seule sur une autre voiture pouvait
donc rester au logo. Cette base est conservée, pour la construction uniquement,
dans `Waze/output/Waze-5.25.5.0-BYD-retained-pause-v4-complete/apks/base.apk`.

L'APK autonome fusionne cette base et les 27 modules originaux avec APKEditor
1.4.9, puis normalise les champs ZIP, aligne les bibliothèques à 16 Kio et signe
avec le certificat de la voiture. Les 12 DEX, les assets, les services Java et
les dix bibliothèques natives sont identiques aux entrées ; les ressources de
langues et densités sont fusionnées. Aucun changement du moteur v4 n'est inclus.

Un premier démarrage neuf passe dans une VM Android 15 avec traduction ARM64 :
installation normale d'un seul APK, données Waze vierges dans l'utilisateur 10,
aucun split hérité et Google Play Services absent pour cet utilisateur. Waze
dépasse le logo et atteint la demande initiale d'autorisation de localisation ;
les deux bibliothèques natives Waze et pause sont chargées et aucun crash ou
échec de chargement natif n'est observé. Preuves :
`app/build/waze-idle/standalone-repair/fresh-runtime-result.json` et
`fresh-screen-awake.png`. Les données de l'utilisateur principal de la VM ont
été préservées. La connexion au compte, la navigation réelle et l'autre BYD
ne sont pas encore validées avec cet APK autonome.

Le paquet alternatif `Waze-5.25.5.0-BYD-retained-pause-v4-complete.zip`
contient les 28 APK signés, un `install.cmd` Windows et leurs SHA-256.
Ce script installe tous les modules dans une seule transaction ADB, sans
désinstallation. L'archive `.apks` contient les mêmes modules pour un installateur
de splits compatible. Ne pas installer son `base.apk` seul.

## Comportement

Deux mécanismes distincts :

- Après initialisation, le moteur masqué reste chargé : son propre timeout
  d'inactivité et l'abonnement du sous-système de puissance sont suspendus.
  La commande Quitter et l'arrêt réel du moteur restent conservés.
- Le fournisseur GPS Android, ses capteurs et leur watchdog sont suspendus
  uniquement après un état natif explicitement inactif : destination atteinte,
  arrêt par l'utilisateur ou stationnement (raisons 1, 6, 7). Une route initiale
  inconnue, un calcul et une navigation active gardent le GPS en fonctionnement.

La pause nécessite aussi l'absence de toute Activity Waze démarrée, y compris
sur un display secondaire Dashcast, du coordinateur de visibilité masqué et
des surfaces graphiques détachées. Une erreur ou un état ambigu interdit la
pause GPS. Une demande de surface, une ouverture ou une navigation réveille
les seuls abonnements possédés par le prototype, sur leur dispatcher habituel.

Le redémarrage du GPS déjà posté par le watchdog est neutralisé pendant la
pause possédée. Une demande normale de Waze réveille au contraire le fournisseur.
Le prototype ne fige pas le processus et n'annule pas les timers globalement.

## Correction du préchargement silencieux

L'essai v2 avait trouvé un vrai défaut d'intégration : `lg` initialise son cache
arrière-plan à true. Un préchargement sans Activity pouvait donc ne jamais
appeler la transition native BG. La sonde observait l'interface masquée mais
le moteur natif toujours en premier plan (`bg=0`).

Le correctif v3 conserve le constructeur et les branches BG/FG d'origine.
Il autorise une seule transition initiale manquée depuis `lg.t`, sur le thread
principal, une fois le moteur prêt, avec tous les écrans masqués. Un marqueur
pending empêche les doublons ; seul le retour réel après JNI confirme BG.
Aucune visibilité native fictive n'est assignée.

## Construction et intégrité

Sources : `app/build/waze-idle/retained-pause/`.
Une copie des sources et des helpers de construction est aussi conservée dans
`tools/waze-retained-pause-prototype/`, hors des sorties effacées par Gradle.

- Java : `java/build.sh`, `java/RewriteRetainedPause.java`, sources sous
  `java/src/com/byd/waze/pause/` ; 126 vérifications du contrôleur réussies.
- DEX : 21 méthodes épinglées réécrites dans classes5/6/7/11 ; 163 533 autres
  méthodes vérifiées identiques. La reprise après le plantage de VS Code a
  reproduit les quatre DEX byte à byte dans `java/rewritten-dex-v3-resumed/`.
- Helper : classes12.dex, SHA-256
  `8c5c553ff119e7cd1e9982537a212234007422717f783b03c1f1b1cdf026671e`.
- Adaptateur JNI v4 : `libbydwazepause.so`, SHA-256
  `99e682fc640c3a222d77f1bee09e2afddeb00697ff0dd1c927eb998ca821017d`.
  Identité ARM64/ELF/Build ID, treize plages de code, protections mémoire et thread
  vérifiés avant appel des fonctions privées de puissance de Waze.
- Tests natifs hôte avec UBSan réussis. Aucune écriture dans le code de Waze,
  modification de paramètre noyau ou permission de profilage.
- Manifeste et autres contenus conservés ; 12 DEX intègres, bibliothèque stockée
  et alignée à 16 Kio ; signatures v2/v3 vérifiées pour chaque certificat.

Base historique installée sur la voiture avec ses trois splits existants :
`Waze/output/Waze-5.25.5.0-BYD-retained-pause-v4-complete/apks/base.apk`, SHA-256
`660fa1b149102cd7e51a871319faac8e48f23c435fd4f94a2923869f7b23aab0`.
Il utilise le certificat de l'installation précédente, sans ajouter debuggable.
Cette base seule n'est pas un APK distribuable pour une nouvelle installation.

APK VM final : `retained-pause-vm-v4.apk`, SHA-256
`0962a14fe7bfe2b037c6010db08aa14e8d9158a9c70969ac3ac02cfa1756d153`.
Le certificat VM est distinct et ne doit pas servir à mettre à jour la voiture.

## Essais VM

Le cycle en arrière-plan passe avec le vrai moteur ARM64 via le pont de la VM :
`bg=1`, garde native valide, timeout annulé et abonnement puissance retiré.
La désactivation réarme le timeout et remet l'abonnement. La navigation est
injectée uniquement dans la VM par une API de test refusée sur la voiture.

Avec la révision v3, sur quatre fenêtres successives d'environ huit secondes,
dans le même processus :

| État | CPU d'un cœur |
| --- | ---: |
| Prototype désactivé, route inconnue | 6,43 % |
| Rétention seule, route inconnue | 6,28 % |
| Rétention et GPS suspendu après inactivité injectée | 3,18 % |
| GPS repris après navigation injectée | 6,81 % |

Ce sont des relevés courts et instrumentés. La rétention seule ne démontre pas
de gain CPU. Le GPU n'est pas mesuré ; ces chiffres ne prédisent pas le gain
sur la voiture ou la fluidité ressentie.

L'essai d'ouverture puis Home passe aussi : même processus, GPS repris avant
le premier plan, puis GPS suspendu à nouveau après détachement des surfaces.
Les transitions vers le premier plan de la v3 ont pris 1,19 à 1,77 seconde ;
la même vérification avec le registre exact v4 a mesuré 2,13 secondes.
Ces valeurs ne mesurent pas une carte utilisable ni une position GPS fraîche. La VM ne permet
pas de valider la carte authentifiée, le guidage réel ou le cluster.

Résultats dans `runtime/vm-cycle-v3-resumed/`, `runtime/vm-wake-v3-resumed/` et
`runtime/vm-wake-home-v3-resumed/`. Aucun crash, ANR ou VerifyError candidat
observé dans ces fenêtres ; marqueur de préchargement restauré après les sondes.
L'instrumentation peut arrêter le processus en se terminant.
Les tests finaux v4 sont dans `runtime/vm-cycle-v4-exact-registry/` et
`runtime/vm-wake-home-v4-exact-registry/` : retour Home, nouvelle pause GPS et
lecture exacte des callbacks passent. Leurs fenêtres CPU plus courtes ne sont
pas utilisées comme mesure comparative de performance.

## Essai voiture et limites

La voiture a été confirmée à l'arrêt, sans trajet ni projection active, avant
l'essai. L'installation v3 puis v4 est vérifiée par le SHA de la base réellement
installée. Les données et les trois splits ont été conservés. La carte et la
réouverture rapide ont été confirmées par l'utilisateur.

Sur le même processus voiture 28419, sans instrumentation, deux fenêtres
d'environ 30 secondes ont montré 9,24 % d'un cœur avant la pause et 3,46 %
après un vrai démarrage puis arrêt de trajet, suivi de Home. Le thread natif
est passé de 1,91 à 0,56 % et le RenderThread principal de 0,36 à 0,10 %.
Le JIT était encore actif avant la pause : ce n'est pas un A/B contrôlé et
toute la différence ne peut pas être attribuée au seul correctif.

Les logs montrent le vrai callback d'arrêt utilisateur (raison 6), puis
`GPS_SUSPENDED_ENGINE_RETAINED`. Les demandes GPS/réseau de Waze, actives avant
la pause, disparaissent de `dumpsys location` ; seul leur historique reste.
Le PID reste inchangé. Preuves : `runtime/car-after-route-stop-v3/` et
`quiet-background/runtime/retained-pause-car-after-route-stop-v3.json`.
La politique Java de pause est identique dans la révision v4.

### Distinguer inactivité et statistiques

La voiture connectée révèle une initialisation des statistiques après login
que la VM limitée ne reproduit pas. Elle réutilise le drapeau de puissance
initialement appelé `timer` ; sa valeur 1 ne prouve pas un délai de fermeture.
La révision v4 consulte donc le registre réel des callbacks sous trylock,
en distinguant inactivité (`0x2e73e54`) et statistiques (`0x2e74184`).
Un registre occupé donne un état inconnu, pas une fausse absence de timer.
Le réarmement utilise cette présence exacte et conserve son jeton lorsqu'il
ne peut pas encore conclure. Les gardes et tests couvrent l'analytique tardive,
les mutations, le verrou, le singleton/vtable et les protections mémoire.

Les cycles VM v4 de pause/reprise et d'ouverture/Home passent. Sur la voiture,
la sonde v4 sans navigation injectée observe : `guard=ok`, `registry=ok`,
`owned=1`, `bg=1`, `powerFlag=1`, `inactivityRegistered=0`,
`analyticsRegistered=1`, `subscription=0`. Le délai de fermeture est donc
bien retiré tandis que les statistiques restent enregistrées. Aucun crash
candidat n'est observé et le diagnostic temporaire est retiré.
Preuve : `runtime/car-observe-v4-exact-registry/`.

Le relevé de cette sonde, 10,94 % d'un cœur sur 15 secondes juste après
initialisation, est instrumenté et inclut le travail de démarrage. Il ne
constitue pas une référence stabilisée ni une preuve de régression.

### Cycle réel arrêt / réveil validé

Après arrêt/veille/remise en route, sans ouverture manuelle de Waze,
Android a lancé le processus 6415 via
`com.byd.waze.warmup.BootReceiver` à 00:39:01 le 24 octobre. Le service Waze
était au premier plan et l'accueil BYD restait affiché. L'identifiant de boot
Android est resté identique : il s'agit bien du cycle de veille/quickboot BYD,
pas d'un redémarrage complet d'Android. Waze était fermé avant cet essai.

L'ouverture manuelle suivante a utilisé le même processus 6415. L'utilisateur
confirme que Waze se charge nettement plus vite. Les événements Android
mentionnent 4 938 ms pour le lancement de MainActivity : ce n'est pas une
mesure de carte prête ou une comparaison froide/chaude contrôlée.
Preuves : `runtime/car-vehicle-cycle-v4/before.json`, `after.json`,
`process-activity-events.json` et `manual-open.json`.

Retour arrière : remettre en mise à jour le précédent
`app/build/waze-idle/quiet-background/prototype/quiet-background-car.apk`
(SHA-256 `ea298138180cff30f8c50f9fb031c66b6ce44f7ee9a46d5b98f2cfaa160ffadf`).
Ne pas désinstaller Waze ni effacer ses données.

Le prototype n'empêche pas BYD ou Android d'arrêter le processus ; le receiver
de préchargement existant prépare de nouveau le moteur au réveil du véhicule.
Le chemin de lancement Dashcast qui force l'arrêt n'est pas modifié ici.
GPU, voix, position GPS fraîche et cluster doivent encore être validés sur
la voiture. Le cycle réel arrêt/réveil et le préchargement silencieux sont
validés pour cet essai. Aucun menu ou release du patcher ne permet
encore de régénérer ce prototype.
