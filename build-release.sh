#!/usr/bin/env bash
# MonOrb — build release signé, séparé de build.sh (debug/sideload, inchangé).
#
# Signature : uniquement via variables d'environnement, jamais en dur,
# jamais affichées (apksigner les lit via env:..., pas en argument) :
#   MONORB_KEYSTORE            chemin du keystore release (hors du dépôt)
#   MONORB_KEY_ALIAS           alias de la clé
#   MONORB_KEYSTORE_PASSWORD   mot de passe du keystore
#   MONORB_KEY_PASSWORD        mot de passe de la clé (défaut : celui du keystore)
# Exemple (saisie sans écho, rien ne reste dans l'historique du shell) :
#   export MONORB_KEYSTORE="$HOME/.monorb/release.keystore"
#   export MONORB_KEY_ALIAS=monorb
#   read -rs MONORB_KEYSTORE_PASSWORD; export MONORB_KEYSTORE_PASSWORD
#   ./build-release.sh
#
# Options :
#   MONORB_VERSION_CODE / MONORB_VERSION_NAME
#       Défaut : relus depuis build.sh (source unique, pas de bump ici).
#       Un avertissement est émis si le nom contient beta/debug.
#   MONORB_TARGET_SDK   Défaut 35. TODO Play : passer à 36 dès que la
#       plateforme android-36 est installée dans le SDK (absente au
#       2026-12-19 : seul android-35 est présent) — le script échoue
#       proprement si la plateforme demandée n'existe pas. Tester alors
#       le comportement Android 16 avant de publier (voir RELEASE.md).
#   MONORB_BUILD_TOOLS  Défaut 35.0.0.
#   MONORB_OUTPUT       Défaut MonOrb-<version>-release.apk à la racine.
#   MONORB_ALLOW_NO_R8=1  Échappatoire explicite si r8.jar est introuvable :
#       retombe sur d8 sans shrinking/obfuscation, avec avertissement.
#       Par défaut, absence de R8 = échec propre, pas de release silencieuse.
#
# R8 : cherché dans $SDK/cmdline-tools/latest/lib/r8.jar (présent au
# 2026-12-19, sans manifest principal : invoqué par sa classe
# com.android.tools.r8.R8). Surchargeable via R8_JAR.
# Pas de shrinking de ressources (pas d'AGP) et pas d'AAB ici : voir
# RELEASE.md pour la voie Play (bundletool).
set -euo pipefail
cd "$(dirname "$0")"

fail() { echo "build-release: ERREUR — $*" >&2; exit 1; }

# --- Validation d'abord : aucun build ne démarre sans signature complète.
[ -n "${MONORB_KEYSTORE:-}" ] || fail "MONORB_KEYSTORE non défini (chemin du keystore release, hors dépôt). Voir l'en-tête de ce script et RELEASE.md."
[ -f "$MONORB_KEYSTORE" ] || fail "keystore introuvable : $MONORB_KEYSTORE"
[ -n "${MONORB_KEY_ALIAS:-}" ] || fail "MONORB_KEY_ALIAS non défini."
[ -n "${MONORB_KEYSTORE_PASSWORD:-}" ] || fail "MONORB_KEYSTORE_PASSWORD non défini (saisie sans écho recommandée, voir en-tête)."
export MONORB_KEY_PASSWORD="${MONORB_KEY_PASSWORD:-$MONORB_KEYSTORE_PASSWORD}"

export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk17}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_SDK_ROOT:-$HOME/workspace/tools/android-sdk}"
BT="$SDK/build-tools/${MONORB_BUILD_TOOLS:-35.0.0}"
[ -d "$BT" ] || fail "build-tools introuvables : $BT (MONORB_BUILD_TOOLS pour surcharger)."

TARGET_SDK="${MONORB_TARGET_SDK:-35}"
ANDROID_JAR="$SDK/platforms/android-$TARGET_SDK/android.jar"
[ -f "$ANDROID_JAR" ] || fail "plateforme android-$TARGET_SDK absente du SDK ($SDK/platforms). TODO : installer platforms;android-$TARGET_SDK (et build-tools assortis), puis relancer. En attendant, MONORB_TARGET_SDK=35."
if [ "$TARGET_SDK" -lt 36 ]; then
  echo "build-release: NOTE — targetSdk $TARGET_SDK. Play exigera 36 : voir TODO dans RELEASE.md." >&2
fi

# Version : relue depuis build.sh sauf surcharge explicite (pas de bump ici).
VERSION_CODE="${MONORB_VERSION_CODE:-$(grep -oE -- '--version-code [0-9]+' build.sh | grep -oE '[0-9]+' | head -1)}"
VERSION_NAME="${MONORB_VERSION_NAME:-$(grep -oE -- '--version-name [^ ]+' build.sh | awk '{print $2}' | head -1)}"
[ -n "$VERSION_CODE" ] && [ -n "$VERSION_NAME" ] || fail "version illisible dans build.sh ; définir MONORB_VERSION_CODE et MONORB_VERSION_NAME."
case "$VERSION_NAME" in
  *beta*|*debug*|*alpha*)
    echo "build-release: AVERTISSEMENT — version-name '$VERSION_NAME' ressemble à une pré-release. Surcharger via MONORB_VERSION_NAME pour une release publique." >&2 ;;
esac

R8_JAR="${R8_JAR:-$SDK/cmdline-tools/latest/lib/r8.jar}"
USE_R8=1
if [ ! -f "$R8_JAR" ]; then
  if [ "${MONORB_ALLOW_NO_R8:-0}" = "1" ]; then
    USE_R8=0
    echo "build-release: AVERTISSEMENT — r8.jar introuvable ($R8_JAR), MONORB_ALLOW_NO_R8=1 : build d8 sans shrinking/obfuscation." >&2
  else
    fail "r8.jar introuvable : $R8_JAR. Installer cmdline-tools dans le SDK ou définir R8_JAR. Échappatoire explicite : MONORB_ALLOW_NO_R8=1 (sans shrinking)."
  fi
fi

OUT=build-release
OUTPUT="${MONORB_OUTPUT:-MonOrb-$VERSION_NAME-release.apk}"
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

# Resources + manifest -> base APK, R.java et règles keep aapt2 (manifest)
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml --java "$OUT/gen" \
  --proguard "$OUT/aapt-rules.pro" \
  --min-sdk-version 26 --target-sdk-version "$TARGET_SDK" \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  "$OUT/res.zip"

# Java sources
find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"

# Dex : R8 (shrinking + obfuscation des membres) ou d8 en échappatoire
if [ "$USE_R8" = "1" ]; then
  java -cp "$R8_JAR" com.android.tools.r8.R8 --release \
    --lib "$ANDROID_JAR" --min-api 26 \
    --pg-conf proguard-rules.pro --pg-conf "$OUT/aapt-rules.pro" \
    --pg-map-output "$OUT/mapping.txt" \
    --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
else
  "$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
fi

# Assemble + align
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# Signature release : mots de passe lus depuis l'environnement par apksigner
"$BT/apksigner" sign --ks "$MONORB_KEYSTORE" --ks-key-alias "$MONORB_KEY_ALIAS" \
  --ks-pass env:MONORB_KEYSTORE_PASSWORD --key-pass env:MONORB_KEY_PASSWORD \
  --out "$OUTPUT" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$OUTPUT" | head -5
ls -lh "$OUTPUT"
sha256sum "$OUTPUT"
echo "build-release: OK — $OUTPUT (targetSdk $TARGET_SDK, version $VERSION_NAME/$VERSION_CODE, R8=$USE_R8). Mapping R8 : $OUT/mapping.txt (à archiver hors dépôt, jamais publié)."
