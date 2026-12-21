# Règles R8 pour le build release (build-release.sh).
# Les règles générées par aapt2 (--proguard) couvrent déjà les classes
# déclarées dans le manifest ; celles-ci sont une ceinture de sécurité.
# Aucune réflexion n'est utilisée dans le code : rien d'autre à garder.

-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.accessibilityservice.AccessibilityService
-keep public class * extends android.service.quicksettings.TileService

# Ne pas renommer les classes du package : les noms apparaissent dans le
# manifest et dans les diagnostics. L'obfuscation des membres reste active.
-keepnames class com.vincent.cameraring.**
