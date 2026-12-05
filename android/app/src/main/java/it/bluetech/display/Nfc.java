package it.bluetech.display;

import android.content.Context;
import android.content.pm.PackageManager;
import android.nfc.AvailableNfcAntenna;
import android.nfc.NfcAdapter;
import android.nfc.NfcAntennaInfo;
import android.os.Build;
import android.view.Display;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * L'NFC del dispositivo per lo scontrino digitale: c'è, è acceso, Android lascia all'app fare da etichetta (HCE), dove
 * dice Android che sta l'antenna (solo da Android 14, e quasi nessun produttore lo compila) e dove l'ha trovata la
 * ricerca a griglia sullo schermo del monitor (NfcFinder).
 */
final class Nfc {
    private Nfc() {
    }

    static final String ABSENT = "assente";
    static final String OFF = "spento";
    static final String ON = "attivo";

    /** I lati dello schermo, se l'antenna non è dietro lo schermo ma nella cornice o nella base. */
    static final String[] SIDES = {"sopra", "sotto", "sinistra", "destra"};

    static String state(Context context) {
        NfcAdapter adapter = NfcAdapter.getDefaultAdapter(context);
        return adapter == null ? ABSENT : adapter.isEnabled() ? ON : OFF;
    }

    /** Android lascia alle app fare da etichetta NFC: senza, il link dello scontrino non si passa. */
    static boolean hce(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION);
    }

    /** Le righe per menu › Schermi. */
    static String describe(Context context, Prefs prefs, Display display, int width, int height) {
        String state = state(context);
        StringBuilder text = new StringBuilder("NFC di Android: ");
        if (ABSENT.equals(state))
            return text.append("assente").toString();
        text.append(ON.equals(state) ? "presente e attivo" : "presente, spento")
                .append(hce(context) ? ", l'app può fare da etichetta (HCE)" : ", senza emulazione di etichetta (HCE)");
        text.append("\nAntenna secondo Android: ").append(antenna(context));
        JSONObject spot = spotHere(prefs, display, width, height);
        text.append("\nAntenna sullo schermo del monitor: ");
        if (spot == null)
            text.append(prefs.nfcSpot() == null ? "non cercata (menu › Trova l'NFC)" : "cercata su un altro schermo o in un altro verso");
        else if (spot.has("lato"))
            text.append("fuori dallo schermo, ").append(spot.optString("lato"));
        else
            text.append(String.format(Locale.ITALY, "%.0f%% da sinistra, %.0f%% dall'alto",
                    spot.optDouble("x") * 100, spot.optDouble("y") * 100));
        return text.toString();
    }

    /**
     * Dove sono le antenne secondo Android 14 (NfcAntennaInfo, in millimetri dall'angolo in alto a sinistra del
     * dispositivo in verticale). Riguarda il dispositivo principale, non uno schermo del cliente collegato.
     */
    private static String antenna(Context context) {
        if (Build.VERSION.SDK_INT < 34)
            return "non la dice (serve Android 14)";
        NfcAdapter adapter = NfcAdapter.getDefaultAdapter(context);
        NfcAntennaInfo info;
        try {
            info = adapter == null ? null : adapter.getNfcAntennaInfo();
        } catch (RuntimeException e) {
            info = null;
        }
        if (info == null)
            return "non la dice";
        List<AvailableNfcAntenna> antennas = info.getAvailableNfcAntennas();
        if (antennas.isEmpty())
            return "non la dice";
        StringBuilder text = new StringBuilder();
        for (AvailableNfcAntenna antenna : antennas)
            text.append(text.length() == 0 ? "" : "; ").append(antenna.getLocationX()).append(" × ").append(antenna.getLocationY()).append(" mm");
        return text.append(" dall'angolo in alto a sinistra di un dispositivo di ").append(info.getDeviceWidth()).append(" × ")
                .append(info.getDeviceHeight()).append(" mm").toString();
    }

    /** Il punto trovato, da salvare: centro e raggio in frazioni della finestra del monitor, e lo schermo dove vale. */
    static JSONObject spot(float x, float y, float radius, Display display, int width, int height) {
        JSONObject spot = place(display, width, height);
        try {
            spot.put("x", round(x)).put("y", round(y)).put("r", round(radius));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return spot;
    }

    /** L'antenna fuori dallo schermo, da quel lato. */
    static JSONObject side(String side, Display display, int width, int height) {
        JSONObject spot = place(display, width, height);
        try {
            spot.put("lato", side);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return spot;
    }

    private static JSONObject place(Display display, int width, int height) {
        JSONObject spot = new JSONObject();
        try {
            spot.put("schermo", display == null ? "" : display.getName()).put("orizzontale", width >= height);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return spot;
    }

    /**
     * Il punto salvato, se vale per lo schermo e il verso del monitor di adesso: cercato su un altro schermo (il monitor è
     * stato spostato) o con lo schermo girato, non dice più niente.
     */
    static JSONObject spotHere(Prefs prefs, Display display, int width, int height) {
        JSONObject spot = prefs.nfcSpot();
        if (spot == null || display == null || width <= 0 || height <= 0)
            return null;
        if (!spot.optString("schermo").equals(display.getName()) || spot.optBoolean("orizzontale") != (width >= height))
            return null;
        return spot;
    }

    /** Quello che va all'Agent per il back office: stato, HCE e il punto (o il lato) se vale qui. */
    static JSONObject report(Context context, Prefs prefs, Display display, int width, int height) {
        JSONObject report = new JSONObject();
        try {
            report.put("stato", state(context)).put("hce", hce(context));
            JSONObject spot = spotHere(prefs, display, width, height);
            if (spot != null && spot.has("lato"))
                report.put("lato", spot.getString("lato"));
            else if (spot != null)
                report.put("punto", new JSONObject().put("x", spot.getDouble("x")).put("y", spot.getDouble("y")).put("r", spot.getDouble("r")));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return report;
    }

    private static double round(float value) {
        return Math.round(Math.max(0f, Math.min(1f, value)) * 1000) / 1000.0;
    }
}
