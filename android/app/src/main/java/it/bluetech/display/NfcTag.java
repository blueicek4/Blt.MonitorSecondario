package it.bluetech.display;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.nfc.cardemulation.HostApduService;
import android.os.Bundle;
import android.os.SystemClock;

/**
 * Il POS fa da etichetta NFC (emulazione di carta, HCE): il telefono avvicinato all'antenna legge quello che c'è in
 * {@link #TAG}. È spento di serie (android:enabled="false" nel manifest) e si accende solo quando serve: ora durante la
 * ricerca dell'antenna (NfcFinder). Così un telefono avvicinato al POS non trova niente, e di solito non c'è niente tra
 * il POS e Nexi. Un'app che legge le carte con la modalità lettore di Android (enableReaderMode, come fanno di norma i
 * SoftPOS) spegne l'emulazione mentre legge.
 * <p>
 * Le APDU arrivano sul thread principale dell'app, lo stesso della schermata: lo stato si legge da lì.
 */
public final class NfcTag extends HostApduService {
    static final Type4Tag TAG = new Type4Tag();

    /** Un telefono è nel campo dell'antenna: dalla prima APDU finché il collegamento si perde. */
    private static volatile boolean present;
    /** L'ultima APDU ricevuta (SystemClock.elapsedRealtime), 0 se nessuna. */
    private static volatile long lastSeen;

    @Override
    public byte[] processCommandApdu(byte[] apdu, Bundle extras) {
        present = true;
        lastSeen = SystemClock.elapsedRealtime();
        return TAG.process(apdu);
    }

    @Override
    public void onDeactivated(int reason) {
        // Un'altra applicazione scelta dal telefono (DESELECTED) non vuol dire che si sia allontanato.
        if (reason == DEACTIVATION_LINK_LOSS)
            present = false;
        TAG.reset();
    }

    static boolean present() {
        return present;
    }

    static long lastSeen() {
        return lastSeen;
    }

    /** Accende l'etichetta con questo messaggio NDEF. Android la registra in un attimo (un secondo o due). */
    static void on(Context context, byte[] message) {
        TAG.setMessage(message);
        TAG.reset();
        present = false;
        lastSeen = 0;
        enable(context, true);
    }

    /** Spegne l'etichetta: il telefono non trova più niente. */
    static void off(Context context) {
        enable(context, false);
        TAG.setMessage(null);
        TAG.reset();
        present = false;
    }

    private static void enable(Context context, boolean on) {
        ComponentName component = new ComponentName(context, NfcTag.class);
        int state = on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        PackageManager manager = context.getPackageManager();
        try {
            if (manager.getComponentEnabledSetting(component) != state)
                manager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP);
        } catch (RuntimeException e) {
            // Senza NFC o con un sistema che non lo concede: l'etichetta resta com'era (spenta di serie).
        }
    }
}
