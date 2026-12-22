# Reprise de Waze : relevés sur la BYD

Ce collecteur Windows PowerShell lit l'état de la tablette sans modifier Waze ni Android. Il aide à distinguer un processus conservé en mémoire, une relance complète et l'activité CPU en arrière-plan. Il ne mesure pas la charge GPU et ne garantit aucun gain de performances.

Prérequis : ADB déjà installé, débogage USB déjà configuré et ordinateur autorisé sur la tablette. Exécuter uniquement à l'arrêt. Remplacer `SERIAL_BYD` par le numéro affiché dans `adb devices` et adapter le chemin d'ADB si nécessaire. Aucun appareil n'est sélectionné automatiquement.

1. Ouvrir Waze, attendre que la carte soit disponible, puis relever :

```powershell
.\tools\waze-performance\Collect-WazeResume.ps1 -Serial 'SERIAL_BYD' -AdbPath 'C:\Android\platform-tools\adb.exe' -OutputDirectory '.\waze-session' -Label 'waze-visible'
```

2. Revenir à l'accueil avec le bouton Home, sans choisir « Quitter » dans Waze. Attendre environ 30 secondes puis relever :

```powershell
.\tools\waze-performance\Collect-WazeResume.ps1 -Serial 'SERIAL_BYD' -AdbPath 'C:\Android\platform-tools\adb.exe' -OutputDirectory '.\waze-session' -Label 'accueil'
```

3. Rouvrir Waze et relever dès que la carte apparaît :

```powershell
.\tools\waze-performance\Collect-WazeResume.ps1 -Serial 'SERIAL_BYD' -AdbPath 'C:\Android\platform-tools\adb.exe' -OutputDirectory '.\waze-session' -Label 'reprise'
```

Si Waze reste affiché sur le combiné, son fonctionnement doit rester normal : un relevé supplémentaire `accueil-cluster` peut servir à comparer ce cas distinct, sans demander de pause. Le collecteur ne change pas la projection.

On peut répéter avant et après la veille de la voiture, avec des labels `avant-veille` et `apres-veille`. Noter séparément la durée approximative du chargement et la présence du logo Waze.

Si l'icône ne semble plus ouvrir Waze après le réveil, faire un relevé **avant de forcer l'arrêt**, après un seul appui sur l'icône, avec le label `ouverture-bloquee`. Faire ensuite un second relevé `apres-arret-force` après la récupération manuelle. Noter si Dashcast était utilisé et si Waze apparaît encore sur le cluster. Le collecteur ne force pas lui-même l'arrêt.

`startup-log.txt` conserve les événements de préchargement, de récupération de tâche, d'initialisation et de pause, y compris ceux d'un processus déjà terminé. `waze-crash-log.txt` garde uniquement les blocs Java ou natifs attribués à `com.waze` dans le buffer de crash. `window-focus.txt` et `activities.txt` permettent de chercher une tâche Waze restée sur un autre display lorsque la tablette semble ne rien ouvrir. Un fichier de crash vide n'exclut pas un blocage sans crash.

Pour un serveur ADB isolé, ajouter `-AdbServerPort 5041` ; la valeur par défaut reste `5037`. Le port est écrit dans `report.json`. Le collecteur ne redémarre aucun serveur ADB.

Chaque commande crée un sous-dossier unique, sans écraser les relevés précédents. `report.json` indique les commandes manquantes, refusées ou expirées ; une capture partielle renvoie le code 1. Une commande ADB est limitée à 15 secondes, puis le collecteur arrête uniquement son client ADB local. Aucune commande d'installation, de démarrage/arrêt d'application, de réglage, de suppression de logs ou de remise à zéro des statistiques n'est utilisée.

Comparer `boot-id.txt` (redémarrage Android), `waze-pids.txt` et le champ de démarrage de `process-*-stat.txt` (identité du processus ; le PID seul peut être réutilisé). Les fichiers CPU, mémoire, activités et services donnent du contexte. `frames.txt` contient les statistiques Android disponibles, potentiellement cumulées depuis avant le relevé : ce n'est ni une mesure isolée de reprise, ni une mesure GPU. Le relevé `top` contient deux échantillons espacés d'une seconde et ne constitue pas un profilage prolongé.

Les données restent locales. Le résumé de localisation ne conserve que des mentions de Waze et des paramètres de requête, pas les coordonnées ; les logs sont limités aux événements de cycle de vie mentionnant Waze et à des marqueurs précis d'inactivité/arrêt. `native-inactivity-log.txt` cherche aussi ces marqueurs après la disparition du processus ; sans PID actuel, leur attribution à Waze doit être confirmée par le tag et l'heure. Les autres relevés Android peuvent néanmoins contenir des noms d'applications, identifiants ou détails d'activités : vérifier les fichiers avant de les partager. Le relevé lui-même sollicite brièvement ADB et les services de diagnostic.

Vérification locale du parseur PowerShell et du filtre de crash, sans ADB :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\tools\waze-performance\Test-WazeResume.ps1
```
