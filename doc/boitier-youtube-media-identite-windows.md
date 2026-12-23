# Boitier Youtube Media — identité Windows permanente (0.29.6)

## Demande appliquée

Nom affiché exact : **Boitier Youtube Media**. Icône : image PNG RGBA fournie par l’utilisateur,
conservée dans `assets/boitiertube/boitier-youtube-media-source.png`. Pas de nouvelle génération IA,
pas de redessin, pas de modification des couleurs ou du lettrage du visuel.

L’icône Windows ICO comprend 16, 20, 24, 32, 40, 48, 64, 128 et 256 pixels, à partir de l’original
transparent. La version PNG 512 est identique pour la fenêtre, la zone de notification et le logo
Compose. L’image est forcément réduite aux petites tailles : sa lisibilité à 16 pixels est à
vérifier visuellement sur Windows et n’est pas garantie par son seul rendu en grand format.

Reproduction : créer un environnement Python, installer `scripts/requirements-icons.txt`, exécuter
`scripts/build-windows-icon.py`. Les empreintes des sources et sorties sont conservées dans
`assets/boitiertube/windows-icon-provenance.json` et contrôlées automatiquement. L’ancien SVG
historique est conservé mais n’est pas l’icône Windows utilisée par cette version.

## Installation et affichage

Le nom de package jpackage, le groupe du menu Démarrer, le fournisseur déclaré, la fenêtre, le
menu de notification, À propos et les messages de présentation utilisent le nouveau nom.
L’exécutable natif s’appelle **`Boitier Youtube Media.exe`**. Le MSI/EXE crée les raccourcis avec le
nouveau nom ; le choix du dossier, l’installation par utilisateur, la licence et la création des
raccourcis restent activés. Le numéro est incrémenté à **0.29.6**, code 1020.

Le MSI et le MSI embarqué dans l’EXE sont inspectés : ProductName doit être exactement le nouveau
nom et le payload doit contenir le nouvel exécutable. Les contrôles de confidentialité des packages
sont conservés. Une compilation réussie n’est pas une installation interactive Windows 10 testée.

Le même UpgradeCode BoitierTube indépendant de NewPipe est conservé pour identifier la même famille
de produit : `2e637c78-4bbc-4c83-8db5-0ec02e83a5e7`. Il ne faut pas le régénérer à chaque renommage.
Aucun ancien dossier de profil ou de médias n’est supprimé, déplacé ou migré pour modifier la marque.
Les crédits/copyrights/licences NewPipe et dépendances restent intégralement conservés.

## Compatibilité des profils et mises à jour

Les chemins techniques **restent stables** : `%APPDATA%\BoitierTube`, `data/profiles/<compte>` et
Documents\BoitierTube\Vidéos / Audios. Les clés de réglages, le schéma SQLite, les formats de
sauvegarde, l’identité du dépôt et l’environnement `BOITIERTUBE_PORTABLE_ROOT` ne sont pas renommés.
Cette stabilité évite de perdre l’historique légitime ou d’ouvrir un autre profil. NewPipe reste isolé.

Le ZIP garde le contrat technique `BoitierTube-windows-x64.zip`, avec une racine `BoitierTube`, car
les clients 0.29.4/0.29.5 ont déjà ce nom en dur. Il contient :

- `Boitier Youtube Media.exe` et sa configuration native ;
- un alias binaire `BoitierTube.exe` avec sa configuration correspondante pour les anciens clients ;
- **`Start-Boitier-Youtube-Media-Portable.cmd`**, lanceur portable recommandé ;
- l’ancien CMD compatible, les guides et la provenance de version.

Le runtime de mise à jour reconnaît les deux noms, privilégie le nouveau et accepte la confirmation
de démarrage lorsqu’une ancienne version a lancé l’alias. Le helper conserve le même comportement
de retour arrière et n’autorise ces noms que dans le répertoire de version attendu.

Une mise à jour gérée côte à côte ne recrée pas les raccourcis de l’ancienne installation MSI : pour
renommer aussi les raccourcis et l’entrée « Applications installées », utiliser une fois le nouvel
installateur. Ne pas effacer le profil pour cela. Le cycle complet d’upgrade d’une ancienne
installation sur le PC réel est à essayer ; aucun résultat interactif n’est inventé.

## Limites et essai conseillé

Les packages ne deviennent pas signés Authenticode simplement parce qu’ils portent une nouvelle
icône. Aucun certificat ni signature d’éditeur n’est revendiqué ici. Windows peut encore afficher
un avertissement de réputation. Ne pas désactiver SmartScreen ou l’antivirus pour le contourner.
Le nom choisi ne signifie pas une affiliation officielle avec YouTube/Google.

Après validation CI : fermer complètement l’ancienne application, lancer un seul des installateurs
MSI/EXE 0.29.6, vérifier nom, icône bureau/menu Démarrer/fenêtre/tray et version dans les réglages.
Contrôler les historiques, abonnements et destinations sans restaurer de sauvegarde ni supprimer
de données. Tester séparément le ZIP neuf avec son nouveau CMD. Un raccourci épinglé peut conserver
l’ancien cache d’icône de Windows : vérifier d’abord le nouvel exécutable et le raccourci créé par
l’installateur ; ne pas purger aveuglément des dossiers système.

Aucune release officielle publiée par ce travail. `dev` et les branches existantes ne sont pas
modifiées/supprimées. La preuve exacte du commit, de la CI et des artefacts est donnée dans le bilan.
