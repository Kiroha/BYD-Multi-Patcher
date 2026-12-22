# Diagnostic Waze par clé USB

Variante temporaire de l'APK complet v4, pas un correctif de reprise. Elle conserve
les optimisations et les données Waze et ajoute une icône **Diagnostic Waze**.
L'installation doit être signée avec la même clé que Waze déjà installé. Ne pas
désinstaller Waze ni effacer ses données.

1. Installer l'APK de diagnostic depuis la clé USB, en mise à jour.
2. Ouvrir Waze normalement une première fois, puis refaire le cycle arrêt/réveil.
3. Si l'icône Waze ne donne aucune fenêtre, ouvrir **Diagnostic Waze** avant de
   forcer l'arrêt de Waze. Le diagnostic fonctionne dans un processus séparé.
4. Appuyer sur **Actualiser le rapport**, puis **Enregistrer dans Téléchargements**.
5. Avec le gestionnaire de fichiers de la voiture, copier le fichier JSON depuis
   **Téléchargements/Waze-diagnostic** sur la clé USB. Le transmettre pour analyse.
6. Waze peut ensuite être arrêté de force et rouvert pour récupérer l'usage normal.

Le rapport contient uniquement les états Java et événements de cette application :
initialisation, récupération de tâche, activités et écrans, état de permissions,
pile Java principale à l'instant demandé. Il ne lit pas le logcat système et
n'inclut ni coordonnées GPS, ni trajets, ni compte, ni contenu des intents.
Une pile Java isolée ne démontre pas à elle seule un blocage. La variante ne fait
aucune récupération automatique et n'active pas le préchargement sur une nouvelle
installation.

Le listener local reste bloqué sans polling et ne réveille pas la tablette. Il
ne démarre que dans le processus principal Waze et exige le même UID aux deux
extrémités. Le diagnostic ne lance ni ne lie de service Waze lorsqu'il n'existe
pas. Si le processus a disparu ou ne répond pas, le rapport conserve l'historique
disponible. Le journal est borné à deux fichiers de 64 Kio et les 300 derniers
événements sont exportés. Le dernier événement peut manquer après un arrêt brutal.
Si Android suspend l'ensemble du processus, le listener ne peut pas répondre non
plus : ce cas n'est pas équivalent à un thread d'interface bloqué. Le rapport
indique alors l'étape et le délai d'échec ; l'historique reste exportable.

L'icône de diagnostic utilise une factory dérivée de CoreComponentFactory qui
retourne une Application Android simple uniquement dans `:byd_diagnostic` ; tous
les autres processus conservent la création originale de Waze. Cela évite de
relancer le constructeur natif de Waze pour diagnostiquer un processus bloqué.
Les deux seuls appels ajoutés dans le code existant observent `WarmupHooks.install`
et `WarmupHooks.event` ; les autres méthodes et bibliothèques sont préservées.

Construction sans signature ni installation :

```sh
python3 tools/waze-usb-diagnostic/build.py --output app/build/waze-idle/usb-diagnostic-new
python3 -m unittest discover -s tools/waze-usb-diagnostic -p 'test_*.py'
```

L'entrée est épinglée au SHA-256 du standalone v4 `ee7ebc…0ffe`. Le script refuse
d'écraser une sortie, vérifie les méthodes DEX non modifiées et les payloads ZIP,
puis aligne les bibliothèques à 16 Kio. La signature et les essais VM sont séparés.
