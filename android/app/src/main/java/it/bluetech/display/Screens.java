package it.bluetech.display;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.view.Display;

/**
 * I POS con due schermi: l'app di cassa sullo schermo principale, il monitor su quello del cliente. Da Android 10 le
 * due app restano attive insieme, una per schermo.
 */
final class Screens {
    private Screens() {
    }

    /** Lo schermo del cliente: il primo schermo di presentazione diverso dal principale. Null se non c'è. */
    static Display customer(Context context) {
        DisplayManager manager = context.getSystemService(DisplayManager.class);
        if (manager == null)
            return null;
        for (Display display : manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION))
            if (display.getDisplayId() != Display.DEFAULT_DISPLAY)
                return display;
        return null;
    }

    /** L'intent che apre il monitor, anche da fuori da una schermata (all'accensione). */
    static Intent monitor(Context context) {
        return new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Le opzioni per aprirlo su quello schermo. */
    static Bundle on(int displayId) {
        return ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle();
    }
}
