package it.bluetech.display;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;

/**
 * POS con due schermi: all'accensione, e dopo un aggiornamento dell'app, il monitor si riapre da solo sullo schermo del
 * cliente. Sul tablet non serve: ci pensa la schermata Home. Da Android 10 un'app può aprire una schermata da qui solo
 * se ha il permesso "Mostra sopra altre app", che la configurazione chiede.
 */
public final class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BluetechDisplay";
    private static final int ATTEMPTS = 4;
    private static final long WAIT_MS = 2000;

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action))
            return;
        Prefs prefs = new Prefs(context);
        if (!(prefs.configured() || prefs.demo()) || !prefs.secondScreen())
            return;
        start(context.getApplicationContext(), goAsync(), 1, new Handler(Looper.getMainLooper()));
    }

    /** Lo schermo del cliente può arrivare qualche secondo dopo: si riprova, e senza non si apre (mai sulla cassa). */
    private static void start(Context context, PendingResult pending, int attempt, Handler handler) {
        Display display = Screens.target(context, new Prefs(context).screen());
        if (display == null && attempt < ATTEMPTS) {
            handler.postDelayed(() -> start(context, pending, attempt + 1, handler), WAIT_MS);
            return;
        }
        try {
            if (display == null)
                Log.w(TAG, "Schermo del cliente non trovato: monitor non aperto");
            else
                context.startActivity(Screens.monitor(context), Screens.on(display.getDisplayId()));
        } catch (RuntimeException e) {
            Log.w(TAG, "Monitor non aperto sullo schermo del cliente", e);
        } finally {
            pending.finish();
        }
    }
}
