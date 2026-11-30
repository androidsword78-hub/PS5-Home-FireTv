#!/usr/bin/env bash
# Installe Neon Home sur la Fire TV (à lancer dans Git Bash).
# Usage : ./install-launcher.sh [chemin/vers/neonhome.apk]
set -e

APK="${1:-neonhome.apk}"
PKG=tv.dumbtv.home
GUARD="$PKG/$PKG.Guard"

if [ ! -f "$APK" ]; then
  echo "APK introuvable : $APK"
  echo "Mets neonhome.apk dans ce dossier, ou donne son chemin : ./install-launcher.sh /c/Users/.../neonhome.apk"
  exit 1
fi

if ! adb get-state >/dev/null 2>&1; then
  echo "Aucune Fire TV connectée. Fais d'abord : adb connect IP_DE_TA_FIRE_TV:5555"
  exit 1
fi

echo "1/5  Installation de Neon Home..."
# Mise à jour en gardant les réglages (clé Gemini, favoris…) si c'est déjà notre launcher,
# sinon on retire l'ancien accueil dumbtv (signature différente) et on installe.
if ! adb install -r "$APK" 2>/dev/null | grep -q "Success"; then
  echo "     Remplacement de l'ancien accueil..."
  adb uninstall "$PKG" >/dev/null 2>&1 || true
  echo "2/5  Installation..."
  adb install "$APK"
else
  echo "2/5  Mise à jour faite (réglages conservés)"
fi

echo "3/5  Activation du gardien d'accueil..."
cur=$(adb shell settings get secure enabled_accessibility_services | tr -d '\r')
others=$(printf '%s' "$cur" | tr ':' '\n' | grep -v -e "^$PKG/" -e '^null$' -e '^$' | paste -sd: - || true)
if [ -n "$others" ]; then new="$others:$GUARD"; else new="$GUARD"; fi
adb shell settings delete secure enabled_accessibility_services >/dev/null 2>&1 || true
sleep 1
adb shell settings put secure enabled_accessibility_services "$new"
adb shell settings put secure accessibility_enabled 1

echo "4/5  Réglages..."
adb shell dumpsys deviceidle whitelist +$PKG >/dev/null 2>&1 || true
adb shell cmd package set-home-activity "$PKG/.Home" >/dev/null 2>&1 || true

echo "5/5  Lancement..."
adb shell am start -W -n "$PKG/.Home" >/dev/null

echo
IP=$(adb shell ip -f inet addr show wlan0 2>/dev/null | tr -d '\r' | grep -o 'inet [0-9.]*' | cut -d' ' -f2)
[ -z "$IP" ] && IP=$(adb shell ip -f inet addr show eth0 2>/dev/null | tr -d '\r' | grep -o 'inet [0-9.]*' | cut -d' ' -f2)
echo "Terminé ! Appuie sur le bouton Accueil de la télécommande pour vérifier."
[ -n "$IP" ] && echo "Appli téléphone : ouvre la carte « Téléphone » sur la télé et scanne le QR code (http://$IP:8080)."
