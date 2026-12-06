package it.bluetech.display;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.security.spec.KeySpec;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * La configurazione dell'app: l'indirizzo dell'Agent e il PIN del monitor (come il codice di accesso del Player Windows:
 * senza PIN non si cambia niente e non si esce; lo sceglie chi installa, l'Agent non lo conosce), lo schermo del monitor
 * e la modalità demo. Il PIN si salva come hash con il suo sale, mai in chiaro.
 */
final class Prefs {
    static final int PIN_MIN_LENGTH = 4;
    /** La porta dell'Agent di serie: si aggiunge da sola se il tecnico scrive solo l'indirizzo (192.168.1.20). */
    static final int AGENT_PORT = 5080;
    private static final int ITERATIONS = 20000;

    private final SharedPreferences store;

    Prefs(Context context) {
        store = context.getSharedPreferences("bluetech-display", Context.MODE_PRIVATE);
    }

    /** L'indirizzo dell'Agent, senza la pagina: http://192.168.1.20:5080 */
    String agent() {
        return store.getString("agent", "");
    }

    /** Lo schermo principale: il monitor sta lì, come su un tablet. */
    static final String MAIN_SCREEN = "";
    /** Il primo schermo secondario che c'è, qualunque nome abbia. */
    static final String ANY_SECONDARY = "*";

    /**
     * Lo schermo del monitor: {@link #MAIN_SCREEN}, {@link #ANY_SECONDARY} o il nome di uno schermo secondario (gli id
     * degli schermi Android li assegna a ogni avvio, il nome resta).
     */
    String screen() {
        String value = store.getString("screen", null);
        if (value != null)
            return value;
        return store.getBoolean("secondScreen", false) ? ANY_SECONDARY : MAIN_SCREEN;   // la spunta della 1.1.0
    }

    /** Su uno schermo secondario il monitor non prende mai il focus e sul vetro conta solo il pulsante della copia. */
    boolean secondScreen() {
        return !screen().isEmpty();
    }

    void saveScreen(String screen) {
        store.edit().putString("screen", screen).remove("secondScreen").apply();
    }

    /** Lo schermo scelto dal tecnico nel back office dell'Agent. */
    static final String AGENT_MAIN = "principale";
    static final String AGENT_SECONDARY = "secondario";

    /**
     * La scelta del back office dell'Agent (Schermi): {@link #AGENT_MAIN}, {@link #AGENT_SECONDARY} o vuoto se lo sceglie
     * il dispositivo. Vince su quella fatta qui a ogni collegamento: il menu Schermi lo dice.
     */
    String agentScreen() {
        return store.getString("agentScreen", "");
    }

    void saveAgentScreen(String choice) {
        store.edit().putString("agentScreen", choice).apply();
    }

    /**
     * Dove la ricerca a griglia ha trovato l'antenna NFC sullo schermo del monitor (Nfc.spot o Nfc.side), null se non
     * l'ha mai cercata.
     */
    JSONObject nfcSpot() {
        String value = store.getString("nfcSpot", "");
        if (value.isEmpty())
            return null;
        try {
            return new JSONObject(value);
        } catch (JSONException e) {
            return null;
        }
    }

    void saveNfcSpot(JSONObject spot) {
        store.edit().putString("nfcSpot", spot == null ? "" : spot.toString()).apply();
    }

    boolean configured() {
        return agent().length() > 0 && hasPin();
    }

    /** Senza codice (prima configurazione, o solo demo) il menu si apre senza chiederlo: non c'è niente da proteggere. */
    boolean hasPin() {
        return store.getString("pinHash", "").length() > 0;
    }

    /** La modalità demo: il monitor con un conto di esempio, dall'APK, senza Agent e senza rete. */
    boolean demo() {
        return store.getBoolean("demo", false);
    }

    void saveDemo(boolean on) {
        store.edit().putBoolean("demo", on).apply();
    }

    void save(String agent, String newPin) {
        SharedPreferences.Editor editor = store.edit().putString("agent", agent);
        if (newPin != null) {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            editor.putString("pinSalt", Base64.encodeToString(salt, Base64.NO_WRAP))
                    .putString("pinHash", hash(newPin, salt));
        }
        editor.apply();
    }

    boolean checkPin(String pin) {
        String saltText = store.getString("pinSalt", "");
        String expected = store.getString("pinHash", "");
        if (saltText.isEmpty() || expected.isEmpty())
            return false;
        String actual = hash(pin, Base64.decode(saltText, Base64.NO_WRAP));
        // Confronto a tempo costante: la lunghezza è sempre la stessa.
        int diff = actual.length() ^ expected.length();
        for (int i = 0; i < Math.min(actual.length(), expected.length()); i++)
            diff |= actual.charAt(i) ^ expected.charAt(i);
        return diff == 0;
    }

    private static String hash(String pin, byte[] salt) {
        try {
            KeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256);
            byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
            return Base64.encodeToString(key, Base64.NO_WRAP);
        } catch (Exception e) {
            throw new IllegalStateException("PBKDF2 non disponibile", e);
        }
    }

    /**
     * L'indirizzo scritto dal tecnico, ripulito: "192.168.1.20:5080", "http://pc-cassa:5080/auth" o ".../cliente"
     * diventano "http://192.168.1.20:5080" e "http://pc-cassa:5080". Senza http:// e senza porta vale la porta
     * dell'Agent ("192.168.1.20" → "http://192.168.1.20:5080": sullo schermo del cliente il tastierino non ha i due
     * punti); con http:// scritto, la porta di serie del protocollo. Null se non è un indirizzo.
     */
    static String normalize(String text) {
        if (text == null)
            return null;
        String value = text.trim();
        if (value.isEmpty())
            return null;
        boolean bare = !value.contains("://");
        if (bare)
            value = "http://" + value;
        Uri uri = Uri.parse(value);
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (host == null || host.isEmpty() || scheme == null
                || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")))
            return null;
        StringBuilder result = new StringBuilder(scheme.toLowerCase()).append("://").append(host);
        if (uri.getPort() > 0)
            result.append(':').append(uri.getPort());
        else if (bare)
            result.append(':').append(AGENT_PORT);
        return result.toString();
    }
}
