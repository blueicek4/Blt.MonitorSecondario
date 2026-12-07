package it.bluetech.display;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.nfc.NfcAdapter;
import android.nfc.cardemulation.CardEmulation;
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
    /** Per la diagnostica sullo schermo della ricerca: quante APDU, l'ultima con la risposta, quante volte il telefono è andato via. */
    private static volatile int requests;
    private static volatile String lastRequest = "";
    private static volatile int losses;

    @Override
    public byte[] processCommandApdu(byte[] apdu, Bundle extras) {
        present = true;
        lastSeen = SystemClock.elapsedRealtime();
        byte[] answer = TAG.process(apdu);
        requests++;
        lastRequest = hex(apdu, 8) + " → " + hex(answer.length >= 2 ? new byte[] {answer[answer.length - 2], answer[answer.length - 1]} : answer, 2);
        return answer;
    }

    @Override
    public void onDeactivated(int reason) {
        // Un'altra applicazione scelta dal telefono (DESELECTED) non vuol dire che si sia allontanato.
        if (reason == DEACTIVATION_LINK_LOSS) {
            present = false;
            losses++;
        }
        TAG.reset();
    }

    static int requests() {
        return requests;
    }

    static String lastRequest() {
        return lastRequest;
    }

    static int losses() {
        return losses;
    }

    private static String hex(byte[] bytes, int max) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < Math.min(bytes.length, max); i++)
            text.append(String.format(java.util.Locale.ROOT, "%02X", bytes[i]));
        return bytes.length > max ? text.append('…').toString() : text.toString();
    }

    /** Il componente dell'etichetta, per Android. */
    static ComponentName component(Context context) {
        return new ComponentName(context, NfcTag.class);
    }

    /**
     * Android manda a questa etichetta le richieste dell'applicazione NDEF: è registrata e nessun'altra app sul POS le
     * prende al suo posto. Null se non si sa (niente NFC o niente HCE).
     */
    static Boolean routed(Context context) {
        try {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(context);
            if (adapter == null)
                return null;
            return CardEmulation.getInstance(adapter).isDefaultServiceForAid(component(context), AID);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Finché la schermata è aperta, questa etichetta vince su altre app del POS che rispondono alla stessa applicazione
     * NDEF. Vale solo con la schermata in primo piano e con l'etichetta già registrata: false se non si può ancora.
     */
    static boolean prefer(Activity activity) {
        try {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(activity);
            return adapter != null && CardEmulation.getInstance(adapter).setPreferredService(activity, component(activity));
        } catch (RuntimeException e) {
            return false;
        }
    }

    static void unprefer(Activity activity) {
        try {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(activity);
            if (adapter != null)
                CardEmulation.getInstance(adapter).unsetPreferredService(activity);
        } catch (RuntimeException e) {
            // niente da togliere
        }
    }

    /** L'applicazione NDEF come la scrive Android. */
    static final String AID = "D2760000850101";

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
        requests = 0;
        lastRequest = "";
        losses = 0;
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
        ComponentName component = component(context);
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
