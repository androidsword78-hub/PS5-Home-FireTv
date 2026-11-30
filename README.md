# Neon Home — écran d'accueil néon + IA pour Fire TV

Écran d'accueil pour Fire TV Stick 4K Max (Fire OS 8), à utiliser après **dumbtv**.

## Ce qu'il fait
- **Fonds néon animés** générés en code : Ville néon (pluie, voitures volantes), Synthwave, Aurore boréale, Galaxie
- **Horloge, date et météo** (Open-Meteo, sans compte)
- **Raccourcis** : Assistant IA, Reprendre la lecture, Décor suivant, Wi-Fi invités (QR code), Téléphone, Réglages
- **Favoris** en grandes cartes, puis **toutes les applis** en icônes
- **Assistant IA** (Gemini) avec des commandes rapides instantanées : « ouvre Netflix », « décor suivant »,
  « météo de demain », « Wi-Fi invités », « reprends »… L'IA peut aussi ouvrir des applis toute seule.
- **Appli téléphone** (page web servie par la télé, port 8080) : télécommande, applis, assistant avec dictée, réglages

Bouton ☰ ou appui long sur OK sur une appli : ajouter/retirer des favoris, déplacer, masquer, infos.

## Compiler
Chaque `git push` sur `main` lance la compilation (onglet **Actions**) → artefact `neonhome-apk`.

## Installer / mettre à jour (Git Bash)
```bash
adb connect IP_DE_TA_FIRE_TV:5555
./install-launcher.sh neonhome.apk
```
Les mises à jour gardent les réglages (clé Gemini, favoris, Wi-Fi invités).

## Premier lancement
1. Sur la télé : carte **Téléphone** → scanne le QR code avec ton téléphone.
2. Sur le téléphone : onglet **Réglages** → colle ta clé Gemini (aistudio.google.com/apikey),
   ta ville et le Wi-Fi invités.

## Revenir à l'accueil dumbtv
```bash
adb uninstall tv.dumbtv.home
cd ~/dumbtv && ./scripts/launcher.sh -y
```
