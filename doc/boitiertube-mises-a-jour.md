# Mises à jour intégrées BoitierTube — implémentation candidate 0.29.4

## État de validation

**Implémentation à valider, pas une livraison Windows déclarée prête.** Les pushes de ce travail
ne déclenchent actuellement aucune nouvelle CI visible. La tentative de dispatch manuel de `ci.yml`
est refusée avec HTTP 403 « Resource not accessible by integration ». La CI verte du commit
`afcac026e` ne couvre pas les mises à jour ajoutées après lui.

Gradle local a été tenté, mais Java/JAVA_HOME sont absents. Les tests Kotlin, Compose et PowerShell
sont ajoutés au pipeline ; leur présence n’est pas un résultat d’exécution. Les tests Python locaux
et contrôles statiques réussissent. Aucun tag, brouillon ou release officielle créé pendant ce travail.
Les scripts de publication ne sont jamais exécutés par la CI normale.

## Pile et choix technique

Kotlin/JVM, Compose Desktop, Gradle, jpackage. Deux modes : installé par MSI/EXE (par utilisateur)
et portable ZIP. Recette G : lanceur d’origine stable et versions complètes préparées côte à côte.
Ni electron-updater ni plugin Tauri ne sont ajoutés artificiellement à cette pile.

La version source est centralisée dans `buildSrc/src/main/kotlin/ProjectConfig.kt` et passe de
0.29.3 à 0.29.4. La première version équipée doit être installée **manuellement**. Un ancien binaire
ne peut pas obtenir par magie un mécanisme qu’il ne contient pas.

## Utilisation prévue dans Réglages → Mises à jour

- Version courante et état en français.
- Bouton de vérification manuelle, indépendant de la vérification automatique.
- Interrupteur automatique existant conservé, **désactivé par défaut** pour respecter le choix de
  connexion de l’utilisateur. L’activer déclenche une vérification ; aux lancements suivants,
  première vérification après environ 12 secondes, puis toutes les six heures.
- Notification dans l’application lorsqu’une nouvelle version stable compatible est trouvée.
- Bouton « Télécharger X.Y.Z » : aucun téléchargement de package avant ce clic.
- Progression du téléchargement ; pas d’installation au terme du téléchargement.
- Bouton « Fermer et mettre à jour » ouvrant une **seconde confirmation**.
- Refus d’activation tant qu’un téléchargement média est en attente, transfert, assemblage ou conversion.
- Fermeture complète demandée par l’application, sans minimisation dans la zone de notification.

Les mises à jour sont désactivées hors Windows et dans un lancement Gradle/développement normal
(absence d’image packagée avec BoitierTube.exe). Pas de serveur de mise à jour alternatif, pas de
jeton GitHub dans le client. Un dépôt privé nécessitant une connexion ne peut pas servir ce canal
anonyme tel quel : les releases doivent être publiquement accessibles.

## Source et vérification des packages

Endpoint fixe `https://api.github.com/repos/Boitier13/NewPipe/releases/latest`, stable seulement.
La release doit contenir `latest.json` et `BoitierTube-windows-x64.zip`, avec les empreintes SHA-256
fournies par l’API des assets GitHub. Le client :

1. refuse une version non numérique, un downgrade ou un tag différent de `vX.Y.Z` ;
2. exige le schéma de manifeste et le schéma de profil compatibles (tous deux à 1) ;
3. vérifie l’empreinte du manifeste contre l’API GitHub, puis celle du ZIP contre manifeste **et** API ;
4. vérifie taille reçue, limite du package, hôtes HTTPS des redirections, et espace disque disponible ;
5. extrait dans un dossier neuf avec limites de volume/nombre de fichiers, refus de traversée,
   chemins absolus, noms spéciaux Windows, collisions de casse et profils embarqués ;
6. exige le lanceur, sa configuration et le runtime avant de proposer l’activation.

Le domaine de confiance est **GitHub et le contrôle de ce dépôt via HTTPS**, pas une signature
Ed25519 indépendante ni une preuve de non-compromission du compte GitHub. Une empreinte SHA-256
seule ne signe pas un auteur. Une release sans digest API est refusée. Aucun TLS, antivirus ni
réglage de sécurité Windows n’est désactivé ou contourné.

## Installation côte à côte et profils

Les packages complets des deux modes sont identiques à l’image jpackage distribuée dans le ZIP.
L’installation initiale MSI/EXE reste en place comme lanceur ; l’updater **ne réexécute pas le MSI**.
Le programme installé dans Windows peut donc garder le numéro de l’installation initiale dans
« Applications installées », tandis que les réglages de BoitierTube affichent la version active.
Désinstaller le produit retire son lanceur mais ne purge pas automatiquement le cache de versions.

Les versions sont préparées sous :

```text
%LOCALAPPDATA%\BoitierTubeUpdates\<empreinte du lanceur d’origine>\versions\<identifiant unique>\BoitierTube
```

Pour le portable, cette mécanique utilise aussi LOCALAPPDATA : ce n’est pas une mise à jour autonome
sur une clé USB valable pour tous les comptes/PC. Chaque compte prépare sa sélection locale.
L’extraction portable d’origine et son lanceur restent nécessaires. Ne pas démarrer les exécutables
du cache directement. Déplacer l’extraction vers un autre chemin change l’espace de sélection des
mises à jour ; les fichiers de base restent utilisables et une nouvelle vérification sera nécessaire.

Le profil installé reste `%APPDATA%\BoitierTube`. Le profil portable reste dans le **dossier portable
d’origine** `data/profiles/<empreinte de compte>` ; la variable de racine est transmise au nouveau
processus. Ni base, ni réglages, ni Documents, ni profils NewPipe ne sont copiés, déplacés ou restaurés
par le helper. La création d’historiques lors de l’utilisation normale reste évidemment possible.

## Activation et retour arrière

Le helper PowerShell livré avec la version courante est copié dans une session de cache unique.
Il prend un verrou d’activation, annonce qu’il attend la fermeture, puis attend le PID courant
(maximum cinq minutes). Si la politique Windows empêche son démarrage, l’application reste ouverte
et affiche une erreur ; **aucun `ExecutionPolicy Bypass` n’est utilisé**.

Il démarre le nouvel exécutable et attend sa confirmation, pendant deux minutes au maximum.
La confirmation est émise après affichage de l’interface, accès réussi à la base et délai de dix
secondes. Ce n’est pas une validation exhaustive de la lecture, du réseau ou de tous les formats.
Après confirmation seulement, la sélection `active.json` est publiée atomiquement ; la précédente
sélection et tous les anciens exécutables sont conservés. Le lanceur initial lit cette sélection
aux prochains lancements.

Sans confirmation, le nouveau processus est arrêté, la sélection précédente n’est pas modifiée et
l’ancien exécutable est relancé. Il ne s’agit pas d’un retour arrière de la base utilisateur.
Les futures versions avec migration incompatible doivent utiliser un autre `profileSchema` et
être **refusées par ce client** jusqu’à conception d’une procédure sûre.

Une panne de courant, un échec du helper ou un arrêt du système peuvent demander de relancer
manuellement le lanceur initial. L’ancienne version n’est jamais supprimée. Le timeout ne permet
pas de distinguer parfaitement un démarrage lent d’un blocage : deux minutes sont une limite de
sécurité, pas une mesure de performance sur le Dell. Les versions et téléchargements interrompus
ne sont pas purgés automatiquement ; prévoir plusieurs fois la taille du ZIP en espace libre.
Les journaux d’état se trouvent dans `update.log` et les diagnostics du helper dans sa session
`helper.log` ; pas d’URL signée, cookie ou jeton ajouté aux journaux applicatifs.

## Préparation et publication (non effectuée)

La CI doit produire ZIP, MSI/EXE, rapports et un artefact `boitiertube-update-manifest` contenant
`latest.json`. Le manifeste est calculé sur le ZIP exact, pas sur l’enveloppe GitHub Actions.

Le script `scripts/publish-windows-release.ps1` exige :

- un run CI conclu avec succès sur **exactement le commit checkouté** ;
- une version strictement supérieure aux versions de release connues ;
- les trois packages récupérés et le contrôle de confidentialité du ZIP ;
- la confirmation opérateur explicite `PUBLIER BOITIERTUBE`.

Il prépare d’abord une release **brouillon**, y charge ZIP, MSI, EXE et `latest.json`, puis ne la rend
publique qu’après contrôle des fichiers requis. En cas d’échec elle reste brouillon. Aucun secret
n’est inclus dans le code ; la publication utilise l’authentification GitHub de l’opérateur.
**L’accord de publication n’est pas donné par ce document.** Ne pas exécuter le script avant cet
accord et la validation de bout en bout.

## Tests et protocole de bout en bout

Tests ajoutés : cinq JVM sur versions/manifestes/extraction, deux tests Compose sur les deux
consentements, quatre scénarios PowerShell du vrai helper avec exécutables factices (installé et
portable, succès et échec), quatre tests Python sur le manifeste. Les scénarios PowerShell vérifient
la sélection, la relance précédente et un fichier de profil sentinelle inchangé. Ils ne prouvent
pas qu’une vraie application Compose s’ouvre sur Windows 10.

Avant une publication finale :

1. Obtenir une CI verte sur cette révision et inspecter les nouveaux résultats.
2. Sur Windows 10, installer manuellement A (la première version équipée), vérifier des données
   BoitierTube propres, puis fermer et sauvegarder explicitement son profil par précaution.
3. Après accord, publier une version B **strictement supérieure** avec manifeste et packages exacts.
   Aucun tag/réutilisation d’ancienne version pour simuler une mise à jour.
4. Dans A, vérifier : notification seule, téléchargement seulement au clic, progression, puis attente
   d’une seconde confirmation. Annuler cette confirmation doit laisser A ouverte.
5. Confirmer, vérifier fermeture complète, lancement de B, version affichée, historique/recherches/
   abonnements/réglages/médias inchangés ; relancer depuis le raccourci ou le CMD d’origine.
6. Refaire pour le portable et vérifier que son profil est toujours celui de l’extraction d’origine.
7. Tester refus de manifeste absent/incompatible, digest/taille invalides, coupure réseau, espace
   insuffisant, tâche média active, et blocage du helper **sans changer la politique Windows**.
8. Dans un environnement de test avec fixtures, tester un nouveau binaire qui échoue avant
   confirmation : sélection précédente et ancien binaire doivent être conservés et relancés.

Tant que ces validations sont indisponibles, ne pas présenter la mise à jour intégrée comme une
fonction livrée/testée sur le PC utilisateur et ne pas remplacer les anciens liens de téléchargement
par ceux d’un run qui n’existe pas.
