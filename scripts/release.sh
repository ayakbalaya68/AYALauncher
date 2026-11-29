#!/usr/bin/env bash
# Yeni sürüm yayınlar: release APK'yı derler ve GitHub'da "vX.Y.Z" sürümü olarak yükler.
# TV'lerdeki AYA Launcher bu sürümü Ayarlar → Güncelleme'den (ya da 6 saatte bir kendiliğinden) bulur.
# Önce app/build.gradle.kts içinde versionCode'u artır ve versionName'i değiştir.
# APK bu Mac'teki ~/.android/debug.keystore ile imzalanır; başka anahtarla imzalanan güncellemeyi Android reddeder,
# bu yüzden sürümleri hep bu bilgisayardan yayınla (GitHub Actions çıktısını yayınlama).
set -euo pipefail
cd "$(dirname "$0")/.."
REPO=ayakbalaya68/AYALauncher
VER=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
[ -n "$VER" ] || { echo "versionName bulunamadı"; exit 1; }
if gh release view "v$VER" --repo "$REPO" >/dev/null 2>&1; then echo "v$VER zaten yayınlanmış; önce sürümü artır."; exit 1; fi
GRADLE=${GRADLE:-$(ls -d ~/.gradle/wrapper/dists/gradle-8.14.3-bin/*/gradle-8.14.3 | head -1)/bin/gradle}
JAVA_HOME=${JAVA_HOME:-$(/usr/libexec/java_home -v 21)} "$GRADLE" --offline -q :app:assembleRelease
gh release create "v$VER" APK/AYALauncher-release.apk --repo "$REPO" --title "AYA Launcher $VER" --notes "${NOTES:-AYA Launcher $VER}"
echo "Yayınlandı: https://github.com/$REPO/releases/tag/v$VER"
