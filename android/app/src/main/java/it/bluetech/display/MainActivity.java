package it.bluetech.display;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.nfc.NfcAdapter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Il monitor cliente su un tablet Android: la pagina dell'Agent a schermo intero, come il Player su Windows.
 * <ul>
 * <li>si apre su /auth: la prima volta mostra il codice da scrivere nel back office (Schermi), poi va da sola su
 * /cliente; il tablet resta abbinato (i cookie restano);</li>
 * <li>schermo sempre acceso, senza barre di sistema, il tasto Indietro non esce;</li>
 * <li>se l'Agent non risponde, "Mi ricollego alla cassa…" e riprova da sola (5 s, poi fino a 60 s);</li>
 * <li>configurazione e uscita protette da codice: cinque tocchi di fila nell'angolo in alto a sinistra;</li>
 * <li>si può scegliere come app della schermata Home: il tablet si accende sul monitor e Home ci torna;</li>
 * <li>si sceglie lo schermo (menu › Schermi): sui POS con due schermi va su quello del cliente e non prende mai il
 * focus, così la tastiera e il lettore di codici a barre restano all'app di cassa; sul vetro funziona solo il pulsante
 * della copia di carta.</li>
 * </ul>
 */
public final class MainActivity extends Activity {
    private static final int CORNER_DP = 96;
    private static final int CORNER_TAPS = 5;
    private static final long CORNER_WINDOW_MS = 3000;
    private static final int MAX_WRONG_PINS = 5;
    private static final long LOCK_MS = 60_000;
    /** Il monitor è già stato spostato una volta: se Android lo rimette altrove non si riprova (niente giri infiniti). */
    private static final String EXTRA_MOVED = "it.bluetech.display.MOVED";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable retry = this::load;

    private Prefs prefs;
    /** Il modo con cui è stata aperta questa schermata: cambiandolo, la si riapre. */
    private boolean secondScreen;
    private boolean tapPossible;
    private float tapX;
    private float tapY;
    private FrameLayout root;
    private WebView web;
    private TextView status;
    private int retrySeconds = 5;
    private boolean mainFrameFailed;
    private int cornerTaps;
    private long firstCornerTap;
    private int wrongPins;
    private long lockedUntil;
    private AlertDialog dialog;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = new Prefs(this);
        secondScreen = prefs.secondScreen();
        if (secondScreen && moveToChosenScreen())
            return;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (secondScreen) {
            // Il monitor non diventa mai la finestra attiva: un tocco del cliente non toglie la tastiera (e il lettore
            // di codici a barre, che scrive come una tastiera) all'app di cassa sull'altro schermo.
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            hideFromRecents();
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(11, 16, 23));
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(32), dp(32), dp(32), dp(32));
        status.setBackgroundColor(Color.rgb(14, 17, 23));
        createWebView();
        root.addView(status, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        if (prefs.configured()) {
            load();
            if (secondScreen)
                handler.post(this::askOverlayPermission);
        } else {
            showStatus("Bluetech Display\n\nPrima configurazione");
            handler.post(() -> showSettings(true));
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void createWebView() {
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(11, 16, 23));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);   // i video delle vetrine partono da soli
        settings.setTextZoom(100);                              // la dimensione del testo di Android non sposta il layout
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        // La pagina riconosce l'app e non propone di installarla come PWA.
        settings.setUserAgentString(settings.getUserAgentString() + " BluetechDisplayAndroid/" + BuildConfig.VERSION_NAME);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);

        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // Solo le pagine dell'Agent: un link verso un altro sito non trasforma il monitor in un browser.
                return !sameAgent(request.getUrl());
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                mainFrameFailed = false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (mainFrameFailed)
                    return;
                status.setVisibility(View.GONE);
                retrySeconds = 5;
                CookieManager.getInstance().flush();   // l'abbinamento resta anche se il tablet si spegne di colpo
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame())
                    failed(String.valueOf(error.getDescription()));
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame() && response.getStatusCode() >= 500)
                    failed("HTTP " + response.getStatusCode());
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler sslHandler, SslError error) {
                // Mai accettare un certificato non valido in silenzio: nella rete del locale si usa http://, oppure si
                // installa sul tablet il certificato dell'Agent.
                sslHandler.cancel();
                failed("certificato HTTPS non valido per questo tablet: usa l'indirizzo http:// dell'Agent o installa il suo certificato");
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // Il motore della pagina si è chiuso: se ne crea uno nuovo invece di chiudere l'app.
                root.removeView(web);
                web.destroy();
                createWebView();
                load();
                return true;
            }
        });
        root.addView(web, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void load() {
        handler.removeCallbacks(retry);
        String agent = prefs.agent();
        if (agent.isEmpty())
            return;
        mainFrameFailed = false;
        if (status.getVisibility() != View.VISIBLE)
            showStatus("Collegamento a " + agent + "…");
        web.loadUrl(agent + "/auth");
    }

    private void failed(String description) {
        mainFrameFailed = true;
        showStatus("Mi ricollego alla cassa…\n\n" + prefs.agent() + "\n" + description + "\n\nNuovo tentativo tra " + retrySeconds + " s");
        handler.removeCallbacks(retry);
        handler.postDelayed(retry, retrySeconds * 1000L);
        retrySeconds = Math.min(60, retrySeconds * 2);
    }

    private void showStatus(String text) {
        status.setText(text);
        status.setVisibility(View.VISIBLE);
    }

    private boolean sameAgent(Uri url) {
        Uri agent = Uri.parse(prefs.agent());
        return agent.getHost() != null
                && agent.getHost().equalsIgnoreCase(url.getHost())
                && String.valueOf(agent.getScheme()).equalsIgnoreCase(url.getScheme())
                && port(agent) == port(url);
    }

    private static int port(Uri uri) {
        if (uri.getPort() > 0)
            return uri.getPort();
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    /**
     * Cinque tocchi di fila nell'angolo in alto a sinistra aprono la configurazione. Sul tablet la pagina riceve i tocchi
     * lo stesso; con due schermi no (vedi {@link #shieldTap}).
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && event.getX() < dp(CORNER_DP) && event.getY() < dp(CORNER_DP)) {
            long now = SystemClock.elapsedRealtime();
            if (cornerTaps == 0 || now - firstCornerTap > CORNER_WINDOW_MS) {
                cornerTaps = 0;
                firstCornerTap = now;
            }
            if (++cornerTaps >= CORNER_TAPS) {
                cornerTaps = 0;
                askPin();
            }
        }
        if (!secondScreen)
            return super.dispatchTouchEvent(event);
        shieldTap(event);
        return true;
    }

    /**
     * Con due schermi la pagina non riceve i tocchi, come con lo schermo di vetro del Player Windows: un tocco semplice
     * diventa un clic nel punto toccato (window.btTap di /cliente), che agisce solo su un pulsante attivo, cioè la copia
     * di carta. Niente scorrimenti, trascinamenti, pizzichi o tocchi lunghi sul resto dello schermo.
     */
    private void shieldTap(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tapPossible = true;
                tapX = event.getX();
                tapY = event.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(event.getX() - tapX, event.getY() - tapY) > ViewConfiguration.get(this).getScaledTouchSlop())
                    tapPossible = false;
                break;
            case MotionEvent.ACTION_UP:
                if (tapPossible)
                    tap(event.getX(), event.getY());
                tapPossible = false;
                break;
            default:   // un secondo dito o un gesto annullato: non è un tocco semplice
                tapPossible = false;
                break;
        }
    }

    private void tap(float x, float y) {
        if (web == null || status.getVisibility() == View.VISIBLE)
            return;
        int[] at = new int[2];
        web.getLocationInWindow(at);
        // In pixel della WebView: btTap li divide per devicePixelRatio, come per il Player.
        web.evaluateJavascript(String.format(Locale.ROOT, "window.btTap && window.btTap(%d, %d)",
                Math.round(x - at[0]), Math.round(y - at[1])), null);
    }

    /**
     * Il monitor va sullo schermo scelto in Schermi. Se Android lo apre sulla cassa (dall'icona, per esempio), lo si
     * riapre là. Una volta sola: se non ci va, resta dov'è e lo dice.
     */
    private boolean moveToChosenScreen() {
        Display chosen = Screens.target(this, prefs.screen());
        if (chosen == null || chosen.getDisplayId() == currentDisplayId())
            return false;
        if (getIntent().getBooleanExtra(EXTRA_MOVED, false)) {
            Toast.makeText(this, "Android non apre il monitor sullo schermo scelto: resta qui", Toast.LENGTH_LONG).show();
            return false;
        }
        reopenOn(chosen.getDisplayId());
        return true;
    }

    /**
     * Riapre il monitor sullo schermo indicato. Prima si chiude questo: con un'unica schermata (singleTask) Android
     * riporterebbe avanti questa, sullo schermo dov'è.
     */
    private void reopenOn(int displayId) {
        Context app = getApplicationContext();
        Intent intent = Screens.monitor(app).putExtra(EXTRA_MOVED, true);
        finishAndRemoveTask();
        try {
            app.startActivity(intent, Screens.on(displayId));
        } catch (RuntimeException e) {
            app.startActivity(intent);   // schermo non disponibile: meglio qui che da nessuna parte
        }
    }

    @SuppressWarnings("deprecation")
    private int currentDisplayId() {
        Display display = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? getDisplay() : getWindowManager().getDefaultDisplay();
        return display == null ? Display.DEFAULT_DISPLAY : display.getDisplayId();
    }

    /** Con due schermi il monitor non sta tra le app recenti: dalla cassa non lo si chiude per sbaglio. */
    private void hideFromRecents() {
        ActivityManager manager = getSystemService(ActivityManager.class);
        if (manager == null)
            return;
        for (ActivityManager.AppTask task : manager.getAppTasks())
            task.setExcludeFromRecents(true);
    }

    /**
     * All'accensione il monitor si riapre da solo sullo schermo del cliente (BootReceiver), ma Android lo consente solo
     * alle app con "Mostra sopra altre app". Il monitor non disegna niente sopra le altre app: serve solo a ripartire.
     */
    private void askOverlayPermission() {
        if (Settings.canDrawOverlays(this) || isFinishing() || (dialog != null && dialog.isShowing()))
            return;
        dialog = new AlertDialog.Builder(this)
                .setTitle("Avvio con il POS")
                .setMessage("Perché il monitor si riapra da solo sullo schermo del cliente quando il POS si accende, "
                        + "consenti a Bluetech Display \"Mostra sopra altre app\".")
                .setPositiveButton("Consenti", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    } catch (RuntimeException e) {
                        open(Settings.ACTION_SETTINGS);
                    }
                })
                .setNegativeButton("Non ora", (d, w) -> hideSystemBars())
                .create();
        dialog.show();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Monitor del cliente: Indietro non esce e non torna alla pagina prima.
    }

    private void askPin() {
        if (dialog != null && dialog.isShowing())
            return;
        long now = SystemClock.elapsedRealtime();
        if (now < lockedUntil) {
            Toast.makeText(this, "Troppi codici errati: riprova tra " + ((lockedUntil - now) / 1000 + 1) + " s", Toast.LENGTH_LONG).show();
            return;
        }
        EditText pin = new EditText(this);
        pin.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pin.setHint("Codice di accesso");
        dialog = new AlertDialog.Builder(this)
                .setTitle("Bluetech Display")
                .setView(padded(pin))
                .setPositiveButton("Conferma", (d, w) -> {
                    if (prefs.checkPin(pin.getText().toString())) {
                        wrongPins = 0;
                        showMenu();
                    } else if (++wrongPins >= MAX_WRONG_PINS) {
                        wrongPins = 0;
                        lockedUntil = SystemClock.elapsedRealtime() + LOCK_MS;
                        Toast.makeText(this, "Troppi codici errati: bloccato per 60 s", Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this, "Codice errato", Toast.LENGTH_SHORT).show();
                    }
                    hideSystemBars();
                })
                .setNegativeButton("Annulla", (d, w) -> hideSystemBars())
                .create();
        dialog.show();
    }

    private void showMenu() {
        String[] items = {
                "Indirizzo dell'Agent e codice",
                "Schermi",
                "Ricarica la pagina",
                "Scegli l'app della schermata Home",
                "Impostazioni di Android",
                "Esci dall'app",
        };
        dialog = new AlertDialog.Builder(this)
                .setTitle("Bluetech Display " + BuildConfig.VERSION_NAME)
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0:
                            showSettings(false);
                            break;
                        case 1:
                            showScreens();
                            break;
                        case 2:
                            retrySeconds = 5;
                            load();
                            break;
                        case 3:
                            open(Settings.ACTION_HOME_SETTINGS);
                            break;
                        case 4:
                            open(Settings.ACTION_SETTINGS);
                            break;
                        default:
                            finishAndRemoveTask();
                            break;
                    }
                })
                .setNegativeButton("Chiudi", (d, w) -> hideSystemBars())
                .create();
        dialog.show();
    }

    /** Una pagina delle impostazioni di Android; alcuni tablet non hanno quella della schermata Home. */
    private void open(String action) {
        try {
            startActivity(new Intent(action));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(this, "Impostazioni di Android non disponibili", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void showSettings(boolean firstRun) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        TextView help = new TextView(this);
        help.setText("Indirizzo dell'Agent nella rete del locale, per esempio 192.168.1.20:5080. Poi lo schermo mostra un codice: "
                + "scrivilo nel back office, in Schermi.");
        EditText agent = new EditText(this);
        agent.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        agent.setHint("192.168.1.20:5080");
        agent.setText(prefs.agent());
        EditText pin = new EditText(this);
        pin.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pin.setHint(firstRun ? "Codice di accesso (almeno 4 caratteri)" : "Nuovo codice (vuoto = non cambia)");
        EditText confirm = new EditText(this);
        confirm.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        confirm.setHint("Conferma il codice");
        form.addView(help);
        form.addView(agent);
        form.addView(pin);
        form.addView(confirm);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(firstRun ? "Bluetech Display — prima configurazione" : "Bluetech Display — configurazione")
                .setView(padded(form))
                .setCancelable(!firstRun)
                .setPositiveButton("Salva", null);
        if (!firstRun)
            builder.setNegativeButton("Annulla", (d, w) -> hideSystemBars());
        dialog = builder.create();
        dialog.setOnShowListener(d -> {
            Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setOnClickListener(v -> {
                String address = Prefs.normalize(agent.getText().toString());
                if (address == null) {
                    agent.setError("Indirizzo non valido. Esempio: 192.168.1.20:5080");
                    return;
                }
                String newPin = pin.getText().toString();
                boolean changePin = firstRun || newPin.length() > 0 || confirm.getText().length() > 0;
                if (changePin && newPin.length() < Prefs.PIN_MIN_LENGTH) {
                    pin.setError("Almeno " + Prefs.PIN_MIN_LENGTH + " caratteri");
                    return;
                }
                if (changePin && !newPin.equals(confirm.getText().toString())) {
                    confirm.setError("I due codici non coincidono");
                    return;
                }
                prefs.save(address, changePin ? newPin : null);
                dialog.dismiss();
                hideSystemBars();
                retrySeconds = 5;
                load();
            });
        });
        dialog.show();
    }

    /**
     * Gli schermi che Android vede, con la scelta di quello del monitor, e qualche dato del dispositivo utile per i POS
     * con due schermi. Il monitor sta su un solo schermo: uno schermo senza un'app sua mostra una copia del principale.
     */
    private void showScreens() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        RadioGroup group = new RadioGroup(this);
        String current = prefs.screen();
        Display chosen = Screens.target(this, current);
        int here = currentDisplayId();
        for (Display display : Screens.all(this)) {
            boolean main = display.getDisplayId() == Display.DEFAULT_DISPLAY;
            if (!Screens.canHost(display)) {
                TextView line = new TextView(this);
                line.setText(describe(display, here) + "\nPrivato (di un'altra app): il monitor qui non si apre");
                line.setEnabled(false);
                line.setPadding(dp(32), dp(6), 0, dp(6));
                group.addView(line);
                continue;
            }
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(describe(display, here));
            option.setTag(main ? Prefs.MAIN_SCREEN : display.getName());
            option.setPadding(option.getPaddingLeft(), dp(6), 0, dp(6));
            group.addView(option);
            if (main ? current.isEmpty() : chosen != null && chosen.getDisplayId() == display.getDisplayId())
                group.check(option.getId());
        }
        if (!current.isEmpty() && chosen == null) {
            // La scelta resta anche se lo schermo ora non c'è: al prossimo avvio con lo schermo collegato il monitor ci va.
            RadioButton missing = new RadioButton(this);
            missing.setId(View.generateViewId());
            missing.setText((Prefs.ANY_SECONDARY.equals(current) ? "Schermo secondario" : current) + "\nscelto, ora non collegato");
            missing.setTag(current);
            group.addView(missing);
            group.check(missing.getId());
        }
        TextView help = new TextView(this);
        help.setText("Il monitor sta su un solo schermo, quello scelto. Su uno schermo diverso dal principale non prende mai "
                + "la tastiera né il lettore di codici a barre, e sul vetro funziona solo il pulsante della copia di carta. "
                + "Uno schermo senza un'app sua mostra una copia del principale.");
        help.setPadding(0, dp(12), 0, dp(12));
        TextView device = new TextView(this);
        device.setText(deviceInfo());
        form.addView(group);
        form.addView(help);
        form.addView(device);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(padded(form));

        dialog = new AlertDialog.Builder(this)
                .setTitle("Schermi")
                .setView(scroll)
                .setPositiveButton("Usa questo schermo", null)
                .setNegativeButton("Chiudi", (d, w) -> hideSystemBars())
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            View checked = group.findViewById(group.getCheckedRadioButtonId());
            if (checked != null)
                useScreen((String) checked.getTag());
        }));
        dialog.show();
    }

    /** Salva lo schermo scelto e, se cambia lo schermo o il modo (focus, tocchi), riapre il monitor là. */
    private void useScreen(String choice) {
        int target = Display.DEFAULT_DISPLAY;
        if (!choice.isEmpty()) {
            Display display = Screens.target(this, choice);
            if (display == null) {
                if (!choice.equals(prefs.screen()))
                    Toast.makeText(this, "Lo schermo scelto non è collegato", Toast.LENGTH_LONG).show();
                dialog.dismiss();
                hideSystemBars();
                return;
            }
            target = display.getDisplayId();
        }
        prefs.saveScreen(choice);
        dialog.dismiss();
        if (target != currentDisplayId() || choice.isEmpty() == secondScreen) {
            reopenOn(target);
            return;
        }
        hideSystemBars();
    }

    @SuppressWarnings("deprecation")
    private String describe(Display display, int here) {
        StringBuilder text = new StringBuilder("Schermo ").append(display.getDisplayId());
        if (display.getDisplayId() == Display.DEFAULT_DISPLAY)
            text.append(" · principale");
        if (display.getDisplayId() == here)
            text.append(" · c'è il monitor");
        Display.Mode mode = display.getMode();
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        text.append('\n').append(display.getName())
                .append('\n').append(mode.getPhysicalWidth()).append(" × ").append(mode.getPhysicalHeight())
                .append(", ").append(metrics.densityDpi).append(" dpi, ").append(Math.round(mode.getRefreshRate())).append(" Hz, ");
        switch (display.getState()) {
            case Display.STATE_ON:
                text.append("acceso");
                break;
            case Display.STATE_OFF:
                text.append("spento");
                break;
            default:
                text.append("in risparmio");
                break;
        }
        if ((display.getFlags() & Display.FLAG_PRESENTATION) != 0)
            text.append(", per presentazioni");
        return text.toString();
    }

    /** Quello che serve sapere di un POS per il monitor e per il pagamento con Nexi sullo stesso dispositivo. */
    private String deviceInfo() {
        StringBuilder text = new StringBuilder("Dispositivo: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append("\nAndroid ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(')');
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q)
            text.append(": per due app su due schermi serve Android 10");
        NfcAdapter nfc = NfcAdapter.getDefaultAdapter(this);
        text.append("\nNFC di Android: ").append(nfc == null ? "assente" : nfc.isEnabled() ? "presente e attivo" : "presente, spento")
                .append("\nPlay Store: ").append(installed("com.android.vending") ? "sì" : "no")
                .append("\nServizi Google: ").append(installed("com.google.android.gms") ? "sì" : "no")
                .append("\nNexi POS: ").append(installed("it.nexi.mpos") || installed("it.nexi.mpos.enterprise") ? "installata" : "non installata");
        return text.toString();
    }

    @SuppressWarnings("deprecation")
    private boolean installed(String packageName) {
        try {
            getPackageManager().getPackageInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private View padded(View view) {
        FrameLayout frame = new FrameLayout(this);
        frame.setPadding(dp(24), dp(12), dp(24), dp(4));
        frame.addView(view);
        return frame;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus)
            hideSystemBars();
    }

    /** Schermo intero: le barre di sistema compaiono solo con uno scorrimento dal bordo, e poi spariscono da sole. */
    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }

    // web è null solo se la schermata si è chiusa subito per riaprirsi sullo schermo del cliente.
    @Override
    protected void onResume() {
        super.onResume();
        if (web != null)
            web.onResume();
        hideSystemBars();
    }

    @Override
    protected void onPause() {
        if (web != null)
            web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (dialog != null)
            dialog.dismiss();
        if (web != null)
            web.destroy();
        super.onDestroy();
    }
}
