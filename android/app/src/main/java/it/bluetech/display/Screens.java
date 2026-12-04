package it.bluetech.display;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.view.Display;

import java.util.ArrayList;
import java.util.List;

/**
 * I POS con due schermi: l'app di cassa sullo schermo principale, il monitor su quello del cliente. Da Android 10 le
 * due app restano attive insieme, una per schermo. Uno schermo senza un'app sua copia il principale.
 */
final class Screens {
    private Screens() {
    }

    /** Tutti gli schermi che Android vede, il principale per primo. */
    static Display[] all(Context context) {
        DisplayManager manager = context.getSystemService(DisplayManager.class);
        return manager == null ? new Display[0] : manager.getDisplays();
    }

    /**
     * Gli schermi secondari dove si può aprire il monitor: non il principale e non quelli privati (di un'altra app).
     * Prima quelli che Android segna "per presentazioni", tipici degli schermi del cliente.
     */
    static List<Display> secondary(Context context) {
        List<Display> presentation = new ArrayList<>();
        List<Display> others = new ArrayList<>();
        for (Display display : all(context)) {
            if (!canHost(display) || display.getDisplayId() == Display.DEFAULT_DISPLAY)
                continue;
            ((display.getFlags() & Display.FLAG_PRESENTATION) != 0 ? presentation : others).add(display);
        }
        presentation.addAll(others);
        return presentation;
    }

    /** Il monitor ci si può aprire: il principale, o uno secondario non privato. */
    static boolean canHost(Display display) {
        return display.getDisplayId() == Display.DEFAULT_DISPLAY || (display.getFlags() & Display.FLAG_PRIVATE) == 0;
    }

    /**
     * Lo schermo secondario scelto in configurazione ({@link Prefs#screen()}): quello con quel nome, altrimenti il primo
     * che c'è (il nome può cambiare con un aggiornamento del sistema). Null per lo schermo principale o se non ce ne sono.
     */
    static Display target(Context context, String choice) {
        if (choice.isEmpty())
            return null;
        List<Display> candidates = secondary(context);
        for (Display display : candidates)
            if (choice.equals(display.getName()))
                return display;
        return candidates.isEmpty() ? null : candidates.get(0);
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
