package it.bluetech.display;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;

/**
 * La notifica fissa del monitor nell'elenco delle notifiche, con Riavvia, Home e Chiudi. Con due schermi è il modo
 * semplice per raggiungere il monitor dalla cassa: sullo schermo del cliente non prende tastiera né tocchi e non sta tra
 * le app recenti. I pulsanti riaprono {@link MainActivity} (una sola, singleTask) con la loro azione: un'app non può
 * aprire una schermata passando da un receiver lanciato da una notifica.
 */
final class Controls {
    static final String RESTART = "it.bluetech.display.RIAVVIA";
    static final String HOME = "it.bluetech.display.HOME";
    static final String CLOSE = "it.bluetech.display.CHIUDI";
    private static final String CHANNEL = "comandi";
    private static final int ID = 1;

    private Controls() {
    }

    /**
     * Mostra o aggiorna la notifica. Da Android 13 serve il permesso delle notifiche: senza, Android la scarta in silenzio
     * e il monitor si chiude solo dal menu (cinque tocchi nell'angolo).
     */
    static void show(Context context, String text) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null)
            return;
        // Importanza bassa: nessun suono, nessun banner sopra la cassa, solo la riga nell'elenco.
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Comandi del monitor", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("La notifica fissa con Riavvia, Home e Chiudi");
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notifica)
                .setContentTitle("Bluetech Display " + BuildConfig.VERSION_NAME)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(action(context, RESTART, "Riavvia", 1))
                .addAction(action(context, HOME, "Home", 2))
                .addAction(action(context, CLOSE, "Chiudi", 3))
                .build();
        manager.notify(ID, notification);
    }

    static void hide(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null)
            manager.cancel(ID);
    }

    private static Notification.Action action(Context context, String what, String title, int requestCode) {
        Intent intent = new Intent(context, MainActivity.class).setAction(what).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pending = PendingIntent.getActivity(context, requestCode, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_notifica), title, pending).build();
    }
}
