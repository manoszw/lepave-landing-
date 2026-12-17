package fr.mano.salon;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/** Le bouton ⚙️ ouvrait le panneau de l'accueil Google : sans lui, on ouvre les Paramètres. */
public class KeyService extends AccessibilityService {

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            // Visible avec : adb logcat -s Salon
            Log.i("Salon", "touche " + event.getKeyCode() + " " + KeyEvent.keyCodeToString(event.getKeyCode()));
        }
        // La télécommande TCL envoie NOTIFICATION pour le bouton ⚙️ (le panneau de l'accueil Google).
        int code = event.getKeyCode();
        if (code != KeyEvent.KEYCODE_SETTINGS && code != KeyEvent.KEYCODE_NOTIFICATION) return false;
        if (event.getAction() == KeyEvent.ACTION_UP) {
            try {
                // Nouvelle tâche à chaque fois : une instance déjà ouverte reste sinon cachée
                // derrière l'image d'une entrée HDMI.
                startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            } catch (Exception e) {
                Log.w("Salon", "Paramètres impossibles à ouvrir", e);
            }
        }
        return true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
