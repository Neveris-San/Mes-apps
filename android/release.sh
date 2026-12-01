#!/bin/bash
# Compile l'APK, le publie dans apk/ (téléchargé par l'appli) et met à jour version.json
set -e; cd "$(dirname "$0")"
VC=$(grep -o "versionCode [0-9]*" app/build.gradle | grep -o "[0-9]*"); VN=$(grep -o "versionName '[^']*'" app/build.gradle | cut -d"'" -f2)
cp ../ma-tournee.html app/src/main/assets/ma-tournee.html
gradle --no-daemon -q assembleRelease
mkdir -p ../apk; cp app/build/outputs/apk/release/app-release.apk ../apk/MaTournee.apk
printf '{"versionCode":%s,"versionName":"%s","url":"https://neveris-san.github.io/Mes-apps/apk/MaTournee.apk","note":"%s"}\n' "$VC" "$VN" "${1:-}" > ../apk/version.json
