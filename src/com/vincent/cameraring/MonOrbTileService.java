package com.vincent.cameraring;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Tuile Quick Settings MonOrb (1.8.7, action au choix 1.9.8) :
 * l'action du tap se choisit dans Comportement ("qsTileAction") :
 * 0 afficher/masquer le Monocle (défaut, comportement historique :
 * même pref "enabled" que l'interrupteur de l'appli), 1 ouvrir/
 * fermer le Board, 2 afficher les applis favorites. Les actions
 * Board/Favorites passent par le contrôleur d'accessibilité en
 * cours ; sans service actif, la tuile l'indique et ne fait rien
 * (sauf l'action 0, dont la bascule reste mémorisée : MonOrb
 * s'allumera dès que le service démarrera). Le libellé et l'état
 * de la tuile suivent l'action choisie. Aucune permission
 * nouvelle. L'option "Tuile MonOrb dans les réglages rapides"
 * active/désactive le composant lui-même ; la pref
 * "qsTileEnabled" est revérifiée ici par sécurité.
 */
public class MonOrbTileService extends TileService {

    static final int ACTION_MONOCLE = 0;
    static final int ACTION_BOARD = 1;
    static final int ACTION_FAVORITES = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private SharedPreferences prefs() {
        return Prefs.get(this);
    }

    private int action(SharedPreferences prefs) {
        return Prefs.intValue(prefs, "qsTileAction", ACTION_MONOCLE);
    }

    @Override public void onTileAdded() { updateTile(); }

    @Override public void onStartListening() { updateTile(); }

    @Override public void onClick() {
        SharedPreferences prefs = prefs();
        if (!Prefs.boolValue(prefs, "qsTileEnabled", true)) {
            updateTile();
            return;
        }
        int action = action(prefs);
        if (action == ACTION_MONOCLE) {
            boolean enabled = Prefs.boolValue(prefs, "enabled", false);
            prefs.edit().putBoolean("enabled", !enabled).apply();
        } else {
            RingController controller = RingController.activeInstance();
            if (controller != null) {
                controller.performQsTileAction(action);
            }
            // Favorites from a closed Board opens in two beats
            // (panel, then favorites once laid out): re-read the
            // state shortly after so the tile tells the truth.
            handler.postDelayed(this::updateTile, 450);
        }
        updateTile();
    }

    private void updateTile() {
        L.init(this);
        Tile tile = getQsTile();
        if (tile == null) return;
        SharedPreferences prefs = prefs();
        boolean tileEnabled = Prefs.boolValue(prefs, "qsTileEnabled", true);
        boolean enabled = Prefs.boolValue(prefs, "enabled", false);
        boolean serviceActive = RingAccessibilityService.active;
        int action = action(prefs);
        RingController controller = RingController.activeInstance();
        boolean boardVisible = controller != null
                && controller.isBoardVisible();
        boolean favoritesVisible = controller != null
                && controller.isFavoritesVisible();
        boolean briefEnabled = Prefs.boolValue(prefs, "briefEnabled", true);

        String label;
        String subtitle;
        int state;
        if (!tileEnabled) {
            label = "MonOrb";
            subtitle = L.t("Tuile désactivée");
            state = Tile.STATE_UNAVAILABLE;
        } else if (action == ACTION_BOARD) {
            label = "MonOrb · Board";
            if (!serviceActive || controller == null) {
                subtitle = L.t("Service inactif");
                state = Tile.STATE_UNAVAILABLE;
            } else if (!briefEnabled && !boardVisible) {
                subtitle = L.t("Board désactivé");
                state = Tile.STATE_UNAVAILABLE;
            } else {
                subtitle = boardVisible ? L.t("Board ouvert") : L.t("Board fermé");
                state = boardVisible
                        ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
            }
        } else if (action == ACTION_FAVORITES) {
            label = "MonOrb · Favorites";
            if (!serviceActive || controller == null) {
                subtitle = L.t("Service inactif");
                state = Tile.STATE_UNAVAILABLE;
            } else if (!briefEnabled && !favoritesVisible) {
                subtitle = L.t("Board désactivé");
                state = Tile.STATE_UNAVAILABLE;
            } else {
                subtitle = favoritesVisible
                        ? L.t("Favorites affichées") : L.t("Favorites masquées");
                state = favoritesVisible
                        ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
            }
        } else {
            label = "MonOrb";
            subtitle = !serviceActive ? L.t("Service inactif")
                    : enabled ? L.t("Activé") : L.t("Désactivé");
            state = enabled && serviceActive
                    ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        }
        tile.setLabel(label);
        tile.setState(state);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            tile.setSubtitle(subtitle);
        }
        tile.updateTile();
    }
}
