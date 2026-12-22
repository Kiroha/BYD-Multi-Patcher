# Distinction entre inactivité et analytique — 24 octobre 2026

Audit borné des octets ARM64 de `libwaze.so`, SHA-256
`f8aaf31e583712658d65ca70b7c03d01225bc03008a0c1de4cc87405f12c4696`.
Décodage Capstone/LLVM local, sans exécution ni nouvelle décompilation native
REA. Les précédentes preuves REA Java et l'audit natif exact restent inchangés.
Aucun ADB ou accès à la voiture effectué par cet audit.

## Origine du diagnostic ambigu

Le diagnostic voiture v3 observait `owned=1;timer=1;subscription=0` après
quinze secondes. Le champ `timer` était le byte `0x4813514`. Il n'est pas un
indicateur fiable de présence du callback d'inactivité.

Deux écritures distinctes le mettent à 1 :

- `power_on_background` à `0x2e73f00` inscrit le callback d'inactivité
  `0x2e73e54`, puis écrit ce byte.
- Le callback de connexion `0x2e73da8` appelle `_analytics_timeout`
  (`0x2e74184`), l'inscrit à 300 000 ms, puis écrit le même byte à `0x2e73dd8`.

Le second callback est enregistré par l'initialiseur puissance auprès de
`Realtime_NotifyOnLogin` (`0x2cda6d0`, nom de fonction dans la chaîne à
`0x1e3680`). Il peut donc arriver après ONLINE et la première rétention.
Cela explique de manière cohérente le drapeau réactivé sur une voiture
connectée et son absence dans une VM limitée à l'inscription. L'exécution de
ce callback sur la voiture n'a pas été tracée : ce lien reste une explication
compatible, pas une attribution runtime établie.

## Le callback annulé est bien celui d'inactivité

Les helpers exacts lèvent l'ambiguïté :

```text
0x2e742f4 : x0 = "power.cc" ; x2 = 0x2e73e54 ; ret
0x2e74314 : w2 = w0(timeout) ; x0 = "power.cc" ; x3 = 0x2e73e54 ; ret
```

Le premier précède `RemoveTimer` (`0x2c81c34`) dans
`power_on_foreground`; le second précède `AddTimer` (`0x2c81900`) dans
`power_on_background`. Le cleanup v3 annulait donc bien le callback
d'inactivité, pas l'analytique. Mais son diagnostic et la condition de
réarmement reposaient sur un drapeau partagé : `resume(true)` pouvait croire
à tort que l'inactivité avait déjà été réarmée.

## Correction native v4

La présence est maintenant lue dans la registry d'origine, séparément pour
`0x2e73e54` et `0x2e74184` :

- Singleton déjà construit : garde `0x45f34c0`, objet `0x45f34c8`.
- Vtable attendue : `0x428da88`, cinq premières entrées vérifiées.
- Mutex de la map de callbacks : objet + 8. Le wrapper natif `0x4248510`
  appelle `pthread_mutex_trylock`, retourne bool ; `0x4248534` déverrouille.
- Map de callbacks : objet + `0x58` ; lookup d'origine `0x2c65a08`, avec
  clé `{callbackSansArgument, 0, 0}`. La map des slots à +`0x80` n'est pas utilisée.

La lecture se fait sous trylock, sans attente, sans constructeur/factory et
sans modification des timers. Métadonnées/buckets sont bornés, mappings
vérifiés et la clé du node retourné confirmée avant de conclure sa présence.
Le mutex est toujours libéré avant tout appel de cleanup ou de réarmement.
Un verrou occupé ou une identité incohérente produit un état inconnu, jamais
une absence supposée. Le jeton de réarmement est conservé sur un refus
temporaire de `resume(true)` ; `resume(false)` peut l'abandonner sans réarmer.

Les vérifications de code couvrent désormais treize plages, dont le lookup
entier jusqu'au retour, le hash/comparateur et les wrappers du mutex. La
vtable est vérifiée en RELRO effectif : son PT_LOAD statique est writable,
mais son mapping runtime doit être en lecture seule. Les protections RX/RW
des autres contrôles ne sont pas assouplies.

Le diagnostic distingue `powerFlag`, `inactivityRegistered` et
`analyticsRegistered`. L'analytique et tous les autres callbacks sont conservés.
Le booléen interne `timer_active` de `PowerState` signifie désormais
précisément « callback d'inactivité présent », pas le drapeau brut.

## Validation et artefacts

- Sources et binaire v3 archivés dans `archive-v3/`; `out/` reste intact.
- Nouvelle bibliothèque : `out-v4/arm64-v8a/libbydwazepause.so`.
- SHA-256 : `99e682fc640c3a222d77f1bee09e2afddeb00697ff0dd1c927eb998ca821017d`.
- `python3 generate_guards.py`, `python3 test.py`, `python3 build.py` : PASS.
- Tests UBSan : analytique tardive sans inactivité, reprise avec drapeau partagé
  à 1, aucune duplication, ownership conservé lors de busy, mauvais singleton
  et vtable, layout/mappings/RELRO, premier et dernier octet des treize plages,
  thread incorrect et arrêt explicite.

Ces tests hôte simulent les opérations de registry et n'exécutent pas le code
ARM64 de Waze. Le lookup réel, sa présence après connexion et le comportement
VM/voiture doivent être contrôlés par les essais d'intégration du parent.
La réussite v3 des essais de pause GPS sur la voiture n'est pas remise en
cause par la seule valeur du drapeau partagé.
