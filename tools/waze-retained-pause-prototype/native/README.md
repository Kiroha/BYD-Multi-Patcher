# Adaptateur natif de rétention Waze, prototype

Mise à jour du 24 octobre : la version native v4 distingue la présence exacte
du callback d'inactivité du drapeau partagé avec l'analytique. Voir
[flag-audit-24.md](flag-audit-24.md). Les sources et binaires v3 sont archivés
dans `archive-v3/`; les nouveaux résultats sont dans `out-v4/`.

23 octobre 2026. Ce dossier fournit uniquement le petit adaptateur JNI ARM64. Il
n'installe aucun APK et n'effectue aucun accès ADB. Le moteur Waze et les
applications de projection ne sont pas modifiés par cette compilation.

## Contrat Java

Classe : `com.byd.waze.pause.NativePower`. Bibliothèque : `bydwazepause`.
Les quatre méthodes JNI privées attendues sont :

```java
private static native boolean bindCurrentThreadNative();
private static native boolean pauseNative();
private static native boolean resumeNative(boolean allowBackgroundRearm);
private static native String diagnosticNative();
```

Les wrappers Java gèrent un échec de chargement en conservant Waze actif.
`bindCurrentThreadNative` doit être appelé sur le dispatcher natif dans le hook
`onNativeLooperPrepared`. Il lie une seule fois le TID ; les opérations d'un
autre thread sont refusées. Il ne résout ni n'appelle Waze lors de cette liaison.
Les autres méthodes doivent passer par ce même dispatcher, sans appeler une
factory susceptible de créer une nouvelle instance de `NativeManager`.

`pauseNative` ne met pas tout le moteur en sommeil et ne dépend pas de l'état
GPS. Il annule le timeout d'inactivité et l'abonnement localisation du seul
sous-système de puissance natif, au moyen de sa fonction existante
`power_on_foreground`. Cette fonction interne ne change pas le drapeau global
de visibilité et ne remplace pas l'appel JNI de passage au premier plan.

Le mode conserve un jeton seulement lorsqu'il a effectivement annulé un timer
ou un abonnement. Un nouveau passage en arrière-plan peut les recréer : une
nouvelle invocation de `pauseNative` les annule de nouveau. Le code ne renvoie
pas aveuglément un ancien résultat positif.

`resumeNative(true)` réarme le mécanisme d'arrière-plan uniquement avec ce
jeton, si Waze est encore en arrière-plan, initialisé, sans arrêt en cours, et
si le timer n'est pas déjà actif. Un abonnement restant sans timer est refusé
pour éviter une duplication. `resumeNative(false)` abandonne le jeton sans
réarmer ; il sert avant le passage réel au premier plan ou lors de la sortie.
L'arrêt explicite n'est jamais intercepté, modifié ni contourné.

Le diagnostic est une chaîne de 191 caractères maximum, construite sans
modifier l'état, après les mêmes contrôles de thread, identité et mémoire.
Exemple :

```text
guard=ok;registry=ok;bound=1;thread=ok;owned=1;init=1;bg=1;powerFlag=1;inactivityRegistered=0;analyticsRegistered=1;subscription=0;shutdown=0
```

Les refus précisent `wrong_thread`, `unsupported_abi`, `library_missing`,
`library_ambiguous`, `maps_unreadable` ou `identity_or_mapping_mismatch`.
Le code natif n'émet pas de logs à chaque réveil. `registry_busy` ou une registry
non vérifiable affiche une présence inconnue, sans la considérer absente.

## Identité et accès mémoire

Le générateur refuse tout artefact différent de
`app/build/waze-camera-points/libwaze.so`, SHA-256
`f8aaf31e583712658d65ca70b7c03d01225bc03008a0c1de4cc87405f12c4696`.
Au runtime, `dl_iterate_phdr` doit retrouver une seule `libwaze.so` ARM64.
L'adaptateur contrôle les neuf en-têtes ELF, le Build ID GNU
`15e0bd1361e7a60d71635e1312035936`, treize plages de code exactes, et les
protections effectives RX/RW dans `/proc/self/maps`. Tous les offsets sont
relatifs au biais de chargement ELF. Une plage absente ou modifiée fait échouer
l'opération, avant lecture des champs ou appel de fonction.

Aucun octet de code de Waze n'est écrit. Les seules mutations d'état de Waze
sont celles de ses deux fonctions existantes. Aucun timer global, paramètre
noyau, service système, réglage de profiling ou permission n'est changé.

## Origine des offsets

Les audits existants `app/build/waze-idle/native-audit.json`,
`native-power-complete.asm` et `deep-sleep-native/root-audit.json` portent sur
l'artefact exact. Les lectures complémentaires bornées avec LLVM objdump du
NDK confirment :

- `power_on_foreground` : `0x2e73de4` ; `power_on_background` : `0x2e73f00`.
- Initialisation : `0x4813510` ; timer actif : `0x4813514`.
- Abonnement puissance : les 16 octets à `0x4813560` ; le cleanup
  `0x3da9b38` appelle `0x3da9b7c`, qui remet ces deux mots à zéro avant release.
- Drapeau global arrière-plan : `0x45f2bd0`.
- Arrêt en cours : `0x45f3d50`, lu par `main_start_exit` à `0x2c81ccc` et
  positionné par la séquence à `0x2c81d94`.

Ce sont des constats statiques, non des appels observés sur la voiture.
Le provider REA natif n'est pas configuré dans la session de ce sous-agent ;
aucune nouvelle décompilation native REA n'est prétendue. L'audit réutilise les
preuves REA Java et le décodage natif exact déjà conservés par l'investigation.

## Construction et contrôles

```sh
python3 app/build/waze-idle/retained-pause/native/generate_guards.py
python3 app/build/waze-idle/retained-pause/native/test.py
python3 app/build/waze-idle/retained-pause/native/build.py
```

NDK 26.1.10909125, C++17, API 24, ARM64, alignement 16 Kio, RELRO/NOW et pile
non exécutable. Pas de dépendance externe à `libc++_shared.so`. Le résultat est
`out-v4/arm64-v8a/libbydwazepause.so`; son SHA et les paramètres effectifs sont dans
`out-v4/build.json`. Le relevé ELF complet est `out-v4/arm64-readelf.txt`.

Les tests hôte utilisent UBSan, des opérations natives et une registry simulées, et une image
ARM64 synthétique mappée. Ils couvrent possession/réarmement, notifications
répétées, premier plan, arrêt explicite, mutations des treize plages de code,
identité ELF/Build ID, protections réelles des mappings et du RELRO, recherche de
bibliothèque ambiguë et rejet des autres threads. Ils n'exécutent jamais le
code ARM64 Waze. Résultat dans `out-v4/host-tests.json`.

## Limites avant un déploiement

Le bon fonctionnement sur la VM avec pont ARM dépend de la visibilité des
bibliothèques dans `dl_iterate_phdr`; un refus doit laisser GPS et moteur
actifs. Une réussite des tests hôte ne constitue pas une validation de ce pont.
La coordination Java doit restaurer les abonnements GPS lorsqu'une pause
native échoue et préserver les sorties explicites et les surfaces Dashcast.
L'adaptateur suppose le cycle habituel où `libwaze.so` reste chargée pendant
l'exécution du dispatcher natif ; il ne permet pas de déchargement concurrent
ou de remplacement dynamique du moteur.

Aucune validation VM/voiture ni réduction CPU/GPU n'est revendiquée par ces
fichiers. L'arrêt des abonnements GPS/capteurs, les conditions de trajet et de
visibilité, le préchargement et les tests de reprise appartiennent au helper
Java et aux essais d'intégration séparés.
