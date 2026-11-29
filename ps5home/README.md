# PS5Home — launcher façon PS5 pour Fire TV

Écran d'accueil pour Fire TV Stick 4K Max (Fire OS 8), à utiliser après **dumbtv**.

- Une ligne d'applis : la sélectionnée en grand avec halo pulsé et reflet lumineux
- Fond flou aux couleurs de l'appli, qui respire, avec fondu enchaîné et particules
- Heure, date et météo (Open-Meteo, sans compte ni pub)
- Bouton ☰ ou appui long sur OK : déplacer, masquer, infos de l'appli
- Tuile « Réglages de l'accueil » : ville météo, applis masquées, ordre, accueil Amazon

Il garde le nom de paquet `tv.dumbtv.home`, donc `restore.sh` de dumbtv continue de tout annuler.

## Compiler
Chaque `git push` sur `main` lance la compilation (onglet **Actions**).
Télécharge l'artefact `ps5home-apk`, puis dézippe-le : il contient `ps5home.apk`.

## Installer (Git Bash)
```bash
adb connect IP_DE_TA_FIRE_TV:5555
./install-launcher.sh ps5home.apk
```

## Revenir à l'accueil dumbtv
```bash
adb uninstall tv.dumbtv.home
cd ~/dumbtv && ./scripts/launcher.sh -y
```
