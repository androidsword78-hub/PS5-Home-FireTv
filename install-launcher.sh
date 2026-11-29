#!/usr/bin/env bash
# Installe le launcher PS5 sur la Fire TV (à lancer dans Git Bash).
# Usage : ./install-launcher.sh [chemin/vers/ps5home.apk]
set -e

APK="${1:-ps5home.apk}"
PKG=tv.dumbtv.home
GUARD="$PKG/$PKG.Guard"

if [ ! -f "$APK" ]; then
  echo "APK introuvable : $APK"
  echo "Mets ps5home.apk dans ce dossier, ou donne son chemin : ./install-launcher.sh /c/Users/.../ps5home.apk"
  exit 1
fi

if ! adb get-state >/dev/null 2>&1; then
  echo "Aucune Fire TV connectée. Fais d'abord : adb connect IP_DE_TA_FIRE_TV:5555"
  exit 1
fi

echo "1/5  Retrait de l'ancien accueil dumbtv..."
adb uninstall "$PKG" >/dev/null 2>&1 || true

echo "2/5  Installation du launcher PS5..."
adb install "$APK"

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
echo "Terminé ! Appuie sur le bouton Accueil de la télécommande pour vérifier."
