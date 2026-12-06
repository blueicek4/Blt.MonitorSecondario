package it.bluetech.display;

import android.Manifest;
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
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Il monitor cliente su un tablet Android: la pagina dell'Agent a schermo intero, come il Player su Windows.
 * <ul>
 * <li>si apre su /auth: la prima volta mostra il codice di abbinamento (sei cifre, dell'Agent) da scrivere nel back
 * office (Schermi), poi va da sola su
 * /cliente; il tablet resta abbinato (i cookie restano);</li>
 * <li>schermo sempre acceso, senza barre di sistema, il tasto Indietro non esce;</li>
 * <li>se l'Agent non risponde, "Mi ricollego alla cassa…" e riprova da sola (5 s, poi fino a 60 s);</li>
 * <li>configurazione e uscita protette dal PIN del monitor, scelto da chi installa (l'Agent non lo conosce): cinque
 * tocchi di fila nell'angolo in alto a sinistra;</li>
 * <li>si può scegliere come app della schermata Home: il tablet si accende sul monitor e Home ci torna;</li>
 * <li>si sceglie lo schermo (menu › Schermi): sui POS con due schermi va su quello del cliente e non prende mai il
 * focus, così la tastiera e il lettore di codici a barre restano all'app di cassa; sul vetro funziona solo il pulsante
 * della copia di carta.</li>
 * <li>la modalità demo mostra il monitor con un conto di esempio senza Agent e senza rete: la pagina del cliente è
 * nell'APK (asset demo/, esportati dall'Agent dello stesso commit) e gira come l'anteprima del back office.</li>
 * <li>una notifica fissa nell'elenco delle notifiche (Controls) riavvia il monitor, lo riporta alla pagina iniziale o lo
 * chiude: con due schermi è l'unico modo comodo dalla cassa.</li>
 * <li>lo schermo si può scegliere anche dal back office dell'Agent (Schermi › Sul POS Android): la pagina lo passa all'app
 * (window.BluetechDisplayApp), che si sposta e dice all'Agent dov'è.</li>
 * <li>menu › Trova l'NFC: dove si legge il telefono sullo schermo del monitor (NfcFinder), per lo scontrino via NFC; lo
 * stato dell'NFC e il punto trovato vanno all'Agent con lo schermo.</li>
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
    /** L'indirizzo riservato da Android alle pagine dell'app: non va mai in rete, le risposte sono gli asset demo/. */
    private static final String DEMO_HOST = "appassets.androidplatform.net";
    private static final String DEMO_URL = "https://" + DEMO_HOST + "/cliente.html?anteprima=demo";
    private static final int REQUEST_NOTIFICATIONS = 1;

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
    /** La ricerca dell'antenna NFC in corso (o finita, con il risultato ancora sullo schermo); null se non c'è. */
    private NfcFinder finder;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = new Prefs(this);
        NfcTag.off(this);   // accesa solo durante una ricerca: se l'app si è chiusa a metà, si spegne qui
        if (Controls.CLOSE.equals(getIntent().getAction())) {   // Chiudi dalla notifica con il monitor già chiuso
            close();
            return;
        }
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
        showControls();

        if (prefs.configured() || prefs.demo()) {
            load();
        } else {
            showStatus("Bluetech Display\n\nPrima configurazione");
            handler.post(this::showFirstRun);
        }
        handler.post(this::askNotificationPermission);
    }

    /** I pulsanti della notifica con il monitor già aperto: è una sola schermata (singleTask), quindi arrivano qui. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String action = intent.getAction();
        if (Controls.CLOSE.equals(action))
            close();
        else if (Controls.RESTART.equals(action))
            reopenOn(chosenDisplayId());
        else if (Controls.HOME.equals(action))
            goHome();
    }

    /** Chiude il monitor e toglie la notifica. Si riapre dall'icona e, con due schermi, alla prossima accensione. */
    private void close() {
        Controls.hide(this);
        finishAndRemoveTask();
    }

    /** Home: chiusi i dialoghi, il monitor torna alla pagina iniziale (l'attesa del cliente, o la demo da capo). */
    private void goHome() {
        if (web == null)
            return;
        if (dialog != null && dialog.isShowing())
            dialog.dismiss();
        stopNfcFinder();
        // Dalla notifica Android può portare il monitor sullo schermo della cassa: lo si rimette al suo posto, da capo.
        if (chosenDisplayId() != currentDisplayId() || prefs.secondScreen() != secondScreen) {
            reopenOn(chosenDisplayId());
            return;
        }
        hideSystemBars();
        retrySeconds = 5;
        if (prefs.configured() || prefs.demo()) {
            load();
            return;
        }
        web.loadUrl("about:blank");
        showStatus("Bluetech Display\n\nPrima configurazione");
        showFirstRun();
    }

    /** Lo schermo dove deve stare il monitor: quello scelto in Schermi se è collegato, altrimenti quello dov'è. */
    private int chosenDisplayId() {
        if (!prefs.secondScreen())
            return Display.DEFAULT_DISPLAY;
        Display chosen = Screens.target(this, prefs.screen());
        return chosen == null ? currentDisplayId() : chosen.getDisplayId();
    }

    private void showControls() {
        Controls.show(this, prefs.demo() ? "Modalità demo" : prefs.configured() ? "Agent " + prefs.agent() : "Prima configurazione");
    }

    /**
     * Da Android 13 la notifica con Riavvia, Home e Chiudi compare solo con il permesso delle notifiche. Android chiede
     * al massimo due volte: se lo si nega, il monitor si chiude dal menu (cinque tocchi nell'angolo).
     */
    private void askNotificationPermission() {
        if (isFinishing())
            return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
            return;
        }
        afterNotificationPermission();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_NOTIFICATIONS || isFinishing())
            return;
        showControls();   // concesso: ora compare (prima Android l'aveva scartata)
        afterNotificationPermission();
    }

    /** Un permesso alla volta: dopo quello delle notifiche, "Mostra sopra altre app" per ripartire all'accensione. */
    private void afterNotificationPermission() {
        if (secondScreen && (prefs.configured() || prefs.demo()))
            askOverlayPermission();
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
        web.addJavascriptInterface(new Bridge(), "BluetechDisplayApp");

        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // Solo le pagine dell'Agent (o della demo): un link verso un altro sito non trasforma il monitor in un browser.
                return !(prefs.demo() ? isDemo(request.getUrl()) : sameAgent(request.getUrl()));
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return isDemo(request.getUrl()) ? demoAsset(request.getUrl()) : null;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                mainFrameFailed = false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (mainFrameFailed || "about:blank".equals(url))   // la pagina vuota resta sotto un messaggio
                    return;
                status.setVisibility(View.GONE);
                retrySeconds = 5;
                CookieManager.getInstance().flush();   // l'abbinamento resta anche se il tablet si spegne di colpo
                if (prefs.demo() && isDemo(Uri.parse(url)))
                    startDemo();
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

    /**
     * Il ponte con /cliente (window.BluetechDisplayApp): a ogni configurazione la pagina passa lo schermo scelto dal tecnico
     * nel back office. Lo chiama il thread della WebView: il lavoro lo fa {@link #applyAgentScreen} su quello
     * dell'interfaccia, che controlla anche che la pagina sia dell'Agent.
     */
    private final class Bridge {
        @JavascriptInterface
        public void useScreen(String choice) {
            String value = choice == null ? "" : choice;
            handler.post(() -> applyAgentScreen(value));
        }

        /** "virtuale" se il monitor è su uno schermo che il POS porta al pannello comprimendolo: la pagina cambia le foto con un taglio netto. */
        @JavascriptInterface
        public String screenKind() {
            return Screens.streamed(currentDisplay()) ? "virtuale" : "fisico";
        }
    }

    /**
     * Lo schermo scelto nel back office dell'Agent: "principale", "secondario" o vuoto (lo sceglie il dispositivo, menu ›
     * Schermi). Se la scelta cambia, il monitor si riapre là, una volta sola (se Android non ce lo porta non si riprova);
     * poi la pagina riceve quanti schermi vede l'app e dov'è il monitor, e lo passa all'Agent per il back office. Solo con
     * la pagina dell'Agent aperta, mai nella demo.
     */
    private void applyAgentScreen(String choice) {
        if (isFinishing() || web == null || prefs.demo())
            return;
        String url = web.getUrl();
        if (url == null || !sameAgent(Uri.parse(url)))
            return;
        String agentChoice = Prefs.AGENT_MAIN.equals(choice) || Prefs.AGENT_SECONDARY.equals(choice) ? choice : "";
        if (!agentChoice.equals(prefs.agentScreen()))
            prefs.saveAgentScreen(agentChoice);
        boolean changed = false;
        if (Prefs.AGENT_MAIN.equals(agentChoice) && prefs.secondScreen()) {
            prefs.saveScreen(Prefs.MAIN_SCREEN);
            changed = true;
        } else if (Prefs.AGENT_SECONDARY.equals(agentChoice) && !prefs.secondScreen() && hasSecondScreen()) {
            prefs.saveScreen(Prefs.ANY_SECONDARY);
            changed = true;
        }
        if (changed && (chosenDisplayId() != currentDisplayId() || prefs.secondScreen() != secondScreen)) {
            if (dialog != null && dialog.isShowing())
                dialog.dismiss();
            reopenOn(chosenDisplayId());
            return;
        }
        reportToAgent();
    }

    /**
     * Quello che l'app vede, per il back office dell'Agent: quanti schermi, dov'è il monitor, se lo schermo è virtuale e
     * l'NFC (stato, HCE, il punto trovato). Dopo ogni cfg e dopo una ricerca dell'NFC; solo alla pagina dell'Agent.
     */
    private void reportToAgent() {
        if (isFinishing() || web == null || prefs.demo())
            return;
        String url = web.getUrl();
        if (url == null || !sameAgent(Uri.parse(url)))
            return;
        int screens = Math.min(8, 1 + Screens.secondary(this).size());
        String on = currentDisplayId() == Display.DEFAULT_DISPLAY ? Prefs.AGENT_MAIN : Prefs.AGENT_SECONDARY;
        String nfc = Nfc.report(this, prefs, currentDisplay(), root.getWidth(), root.getHeight()).toString();
        web.evaluateJavascript(String.format(Locale.ROOT,
                "window.btAndroidScreen && window.btAndroidScreen({schermi:%d,su:'%s',virtuale:%b,nfc:%s})", screens, on,
                Screens.streamed(currentDisplay()), nfc), null);
    }

    private void load() {
        handler.removeCallbacks(retry);
        mainFrameFailed = false;
        if (prefs.demo()) {
            if (!demoIncluded()) {
                web.loadUrl("about:blank");
                showStatus("La modalità demo non è in questa build dell'app.\n\nCinque tocchi nell'angolo in alto a sinistra per il menu.");
                return;
            }
            web.loadUrl(DEMO_URL);
            return;
        }
        String agent = prefs.agent();
        if (agent.isEmpty())
            return;
        if (status.getVisibility() != View.VISIBLE)
            showStatus("Collegamento a " + agent + "…");
        web.loadUrl(agent + "/auth");
    }

    private void failed(String description) {
        mainFrameFailed = true;
        showStatus("Mi ricollego alla cassa…\n\n" + (prefs.demo() ? "Modalità demo" : prefs.agent()) + "\n" + description
                + "\n\nNuovo tentativo tra " + retrySeconds + " s");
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

    private static boolean isDemo(Uri url) {
        return "https".equalsIgnoreCase(url.getScheme()) && DEMO_HOST.equalsIgnoreCase(url.getHost());
    }

    private boolean demoIncluded() {
        try (InputStream page = getAssets().open("demo/cliente.html")) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Le pagine della demo dagli asset, con gli stessi percorsi dell'Agent (/cliente.html, /aspetto/tema.js, /fonts/…).
     * Chiamato dal thread della WebView, non da quello dell'interfaccia.
     */
    private WebResourceResponse demoAsset(Uri url) {
        String path = url.getPath();
        if (path != null && path.startsWith("/") && !path.contains("..")) {
            try {
                String type = mimeType(path);
                boolean text = type.startsWith("text/") || type.equals("application/json");
                return new WebResourceResponse(type, text ? "utf-8" : null, getAssets().open("demo" + path));
            } catch (IOException e) {
                // sotto: non c'è
            }
        }
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", Collections.emptyMap(),
                new ByteArrayInputStream(new byte[0]));
    }

    private static String mimeType(String path) {
        if (path.endsWith(".html"))
            return "text/html";
        if (path.endsWith(".js"))
            return "text/javascript";
        if (path.endsWith(".css"))
            return "text/css";
        if (path.endsWith(".woff2"))
            return "font/woff2";
        if (path.endsWith(".json"))
            return "application/json";
        if (path.endsWith(".jpg"))
            return "image/jpeg";
        if (path.endsWith(".png"))
            return "image/png";
        if (path.endsWith(".webp"))
            return "image/webp";
        return "application/octet-stream";
    }

    /**
     * Come l'anteprima del back office: la configurazione d'esempio e il QR finto alla pagina, che poi fa da sé il giro
     * completo (attesa, conto battuto riga per riga, pagamento, Grazie, scontrino digitale con la copia di carta) e lo ripete.
     */
    private void startDemo() {
        String demo;
        try (InputStream in = getAssets().open("demo/demo.json")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; )
                bytes.write(buffer, 0, n);
            demo = bytes.toString(StandardCharsets.UTF_8.name());
        } catch (IOException e) {
            return;   // senza il suo cfg la pagina fa lo stesso il conto finto, con l'aspetto di serie
        }
        web.evaluateJavascript("(function(){var d=" + demo + ";"
                + "window.postMessage(d.cfg,location.origin);"
                + "window.postMessage({t:'demo',qr:d.qr,fase:'auto'},location.origin);})()", null);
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
        boolean menu = false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && event.getX() < dp(CORNER_DP) && event.getY() < dp(CORNER_DP)) {
            long now = SystemClock.elapsedRealtime();
            if (cornerTaps == 0 || now - firstCornerTap > CORNER_WINDOW_MS) {
                cornerTaps = 0;
                firstCornerTap = now;
            }
            if (++cornerTaps >= CORNER_TAPS) {
                cornerTaps = 0;
                menu = true;
            }
        }
        if (finder != null) {
            // Durante la ricerca il telefono appoggiato al vetro può sembrare un tocco: la pagina non riceve niente, i
            // cinque tocchi nell'angolo la interrompono.
            if (menu) {
                stopNfcFinder();
                hideSystemBars();
                Toast.makeText(this, "Ricerca dell'NFC interrotta", Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        if (menu)
            askPin();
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

    private int currentDisplayId() {
        Display display = currentDisplay();
        return display == null ? Display.DEFAULT_DISPLAY : display.getDisplayId();
    }

    /** Lo schermo dov'è il monitor. */
    @SuppressWarnings("deprecation")
    private Display currentDisplay() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? getDisplay() : getWindowManager().getDefaultDisplay();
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
        if (!prefs.hasPin()) {
            showMenu();   // prima configurazione o solo demo: nessun PIN da chiedere
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now < lockedUntil) {
            Toast.makeText(this, "Troppi PIN errati: riprova tra " + ((lockedUntil - now) / 1000 + 1) + " s", Toast.LENGTH_LONG).show();
            return;
        }
        EditText pin = new EditText(this);
        pin.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);   // i PIN di prima possono avere lettere
        pin.setHint("PIN del monitor");
        View content = pin;
        if (secondScreen) {
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.addView(pin);
            column.addView(Keypad.create(this, pin));
            content = column;
        }
        dialog = new AlertDialog.Builder(this)
                .setTitle("Bluetech Display")
                .setView(padded(content))
                .setPositiveButton("Conferma", (d, w) -> {
                    if (prefs.checkPin(pin.getText().toString())) {
                        wrongPins = 0;
                        showMenu();
                    } else if (++wrongPins >= MAX_WRONG_PINS) {
                        wrongPins = 0;
                        lockedUntil = SystemClock.elapsedRealtime() + LOCK_MS;
                        Toast.makeText(this, "Troppi PIN errati: bloccato per 60 s", Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this, "PIN errato", Toast.LENGTH_SHORT).show();
                    }
                    hideSystemBars();
                })
                .setNegativeButton("Annulla", (d, w) -> hideSystemBars())
                .create();
        dialog.show();
    }

    private void showMenu() {
        List<String> items = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        items.add("Indirizzo dell'Agent e PIN");
        actions.add(() -> showSettings(!prefs.hasPin()));
        items.add(hasSecondScreen() ? "Schermi" : "Schermo e dispositivo");
        actions.add(this::showScreens);
        items.add("Trova l'NFC sullo schermo");
        actions.add(this::findNfc);
        items.add(prefs.demo() ? "Spegni la modalità demo" : "Modalità demo, senza Agent");
        actions.add(() -> useDemo(!prefs.demo()));
        items.add("Ricarica la pagina");
        actions.add(() -> {
            retrySeconds = 5;
            load();
        });
        items.add("Scegli l'app della schermata Home");
        actions.add(() -> open(Settings.ACTION_HOME_SETTINGS));
        items.add("Impostazioni di Android");
        actions.add(() -> open(Settings.ACTION_SETTINGS));
        items.add("Esci dall'app");
        actions.add(this::close);
        dialog = new AlertDialog.Builder(this)
                .setTitle("Bluetech Display " + BuildConfig.VERSION_NAME)
                .setItems(items.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .setNegativeButton("Chiudi", (d, w) -> hideSystemBars())
                .create();
        dialog.show();
    }

    /**
     * Prima della ricerca dell'antenna: senza NFC di Android o senza HCE non c'è niente da cercare; con l'NFC spento si
     * va alle impostazioni. Poi si spiega cosa fare e si parte.
     */
    private void findNfc() {
        String state = Nfc.state(this);
        String problem = Nfc.ABSENT.equals(state)
                ? "Android non vede un NFC su questo dispositivo. Se lo schermo ha un lettore, lo usa il POS (o un'app di "
                + "pagamento) per conto suo: lo scontrino via NFC qui non si può fare."
                : Nfc.hce(this) ? null
                : "L'NFC c'è, ma Android non lascia alle app fare da etichetta NFC (HCE): lo scontrino via NFC qui non si "
                + "può fare.";
        if (problem != null) {
            dialog = new AlertDialog.Builder(this)
                    .setTitle("Trova l'NFC sullo schermo")
                    .setMessage(problem)
                    .setPositiveButton("OK", (d, w) -> hideSystemBars())
                    .create();
            dialog.show();
            return;
        }
        if (Nfc.OFF.equals(state)) {
            dialog = new AlertDialog.Builder(this)
                    .setTitle("L'NFC è spento")
                    .setMessage("Accendilo nelle impostazioni di Android, poi torna qui e rifai la ricerca.")
                    .setPositiveButton("Impostazioni NFC", (d, w) -> open(Settings.ACTION_NFC_SETTINGS))
                    .setNegativeButton("Annulla", (d, w) -> hideSystemBars())
                    .create();
            dialog.show();
            return;
        }
        dialog = new AlertDialog.Builder(this)
                .setTitle("Trova l'NFC sullo schermo")
                .setMessage("Serve un telefono Android sbloccato, con l'NFC acceso. Su questo schermo si illuminano dei "
                        + "riquadri, uno alla volta: appoggia il telefono su quello illuminato e seguilo. Dura circa "
                        + NfcFinder.seconds(root.getWidth() >= root.getHeight()) + " secondi e non serve toccare lo schermo."
                        + "\n\nNon farlo durante un pagamento: per la prova il POS fa da etichetta NFC."
                        + "\n\nPer interrompere: cinque tocchi nell'angolo in alto a sinistra, o Home nella notifica.")
                .setPositiveButton("Inizia", (d, w) -> startNfcFinder())
                .setNegativeButton("Annulla", (d, w) -> hideSystemBars())
                .create();
        dialog.show();
    }

    private void startNfcFinder() {
        stopNfcFinder();
        // Un testo, non un link: sul telefono del tecnico non si apre niente a ogni riquadro.
        NfcTag.on(this, Type4Tag.text("Bluetech Display: prova dell'NFC riuscita", "it"));
        finder = new NfcFinder(this, this::nfcFound);
        root.addView(finder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        hideSystemBars();
        finder.start();
    }

    /** Toglie la ricerca dallo schermo e spegne l'etichetta. */
    private void stopNfcFinder() {
        if (finder == null)
            return;
        finder.stop();
        root.removeView(finder);
        finder = null;
        NfcTag.off(this);
    }

    /**
     * La ricerca è finita: il punto resta disegnato e il dialogo, dalla parte opposta, chiede se salvarlo. Se il telefono
     * non si è mai letto, l'antenna può essere nella cornice o nella base: si sceglie il lato.
     */
    private void nfcFound(NfcGrid.Result result) {
        NfcTag.off(this);
        if (isFinishing() || finder == null)
            return;
        if (dialog != null && dialog.isShowing())
            dialog.dismiss();
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setCancelable(false);
        if (result == null) {
            builder.setTitle("NFC non trovato")
                    .setMessage("Il telefono non si è letto su nessun riquadro. Controlla che sia sbloccato e con l'NFC "
                            + "acceso, e rifai. Se l'antenna è nella cornice o nella base, fuori dallo schermo, scegli da che parte.")
                    .setPositiveButton("Rifai", (d, w) -> startNfcFinder())
                    .setNeutralButton("Fuori dallo schermo", (d, w) -> chooseNfcSide())
                    .setNegativeButton("Annulla", (d, w) -> {
                        stopNfcFinder();
                        hideSystemBars();
                    });
        } else {
            Display display = currentDisplay();
            int width = root.getWidth();
            int height = root.getHeight();
            builder.setTitle("NFC trovato")
                    .setMessage(String.format(Locale.ITALY, "Il telefono si legge nel cerchio: %.0f%% da sinistra, %.0f%% dall'alto.",
                            result.x * 100, result.y * 100)
                            + (result.rough ? "\n\nSi legge su gran parte dello schermo (" + result.cells + " riquadri): il "
                            + "punto è indicativo. Rifai tenendo il telefono più staccato dal vetro." : "")
                            + "\n\nSalvalo: lo scontrino via NFC inviterà il cliente ad avvicinare il telefono lì.")
                    .setPositiveButton("Salva", (d, w) -> saveNfcSpot(Nfc.spot(result.x, result.y, result.radius, display, width, height)))
                    .setNeutralButton("Rifai", (d, w) -> startNfcFinder())
                    .setNegativeButton("Annulla", (d, w) -> {
                        stopNfcFinder();
                        hideSystemBars();
                    });
        }
        dialog = builder.create();
        Window window = dialog.getWindow();
        if (window != null && result != null)
            window.setGravity(result.y < 0.5f ? Gravity.BOTTOM : Gravity.TOP);
        dialog.show();
    }

    private void chooseNfcSide() {
        String[] labels = {"Sopra lo schermo", "Sotto lo schermo", "A sinistra dello schermo", "A destra dello schermo"};
        dialog = new AlertDialog.Builder(this)
                .setTitle("Dov'è l'antenna?")
                .setCancelable(false)
                .setItems(labels, (d, which) -> saveNfcSpot(Nfc.side(Nfc.SIDES[which], currentDisplay(), root.getWidth(), root.getHeight())))
                .setNegativeButton("Annulla", (d, w) -> {
                    stopNfcFinder();
                    hideSystemBars();
                })
                .create();
        dialog.show();
    }

    private void saveNfcSpot(org.json.JSONObject spot) {
        prefs.saveNfcSpot(spot);
        stopNfcFinder();
        hideSystemBars();
        Toast.makeText(this, "Posizione dell'NFC salvata", Toast.LENGTH_SHORT).show();
        reportToAgent();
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

    /**
     * Al primo avvio non serve un Agent: si può collegarlo, guardare la demo o scegliere prima lo schermo (sui POS con due
     * schermi si sistema il monitor anche senza rete).
     */
    private void showFirstRun() {
        if (isFinishing())
            return;
        // Schermi solo se Android vede un secondo schermo: con uno solo non c'è niente da scegliere.
        String[] items = hasSecondScreen()
                ? new String[] {"Collega all'Agent", "Modalità demo, senza Agent", "Schermi"}
                : new String[] {"Collega all'Agent", "Modalità demo, senza Agent"};
        dialog = new AlertDialog.Builder(this)
                .setTitle("Bluetech Display " + BuildConfig.VERSION_NAME)
                .setItems(items, (d, which) -> {
                    if (which == 0)
                        showSettings(true);
                    else if (which == 1)
                        useDemo(true);
                    else
                        showScreens();
                })
                .setCancelable(false)
                .create();
        dialog.show();
    }

    /** Un secondo schermo dove il monitor può aprirsi: solo allora c'è uno schermo da scegliere. */
    private boolean hasSecondScreen() {
        return !Screens.secondary(this).isEmpty();
    }

    /** Accende o spegne la demo; spenta senza un Agent configurato, si torna alla prima configurazione. */
    private void useDemo(boolean on) {
        prefs.saveDemo(on);
        showControls();
        hideSystemBars();
        retrySeconds = 5;
        if (on || prefs.configured()) {
            if (!on)
                showStatus("Collegamento a " + prefs.agent() + "…");
            load();
            return;
        }
        web.loadUrl("about:blank");
        showStatus("Bluetech Display\n\nPrima configurazione");
        showFirstRun();
    }

    /** Chiuso un dialogo: senza Agent e senza demo si torna alla scelta della prima configurazione. */
    private void backToStart() {
        hideSystemBars();
        if (!prefs.configured() && !prefs.demo())
            showFirstRun();
    }

    private void showSettings(boolean firstRun) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        TextView help = new TextView(this);
        help.setText("Indirizzo dell'Agent nella rete del locale, per esempio 192.168.1.20 (senza porta vale 5080, quella "
                + "dell'Agent), e un PIN di sole cifre che scegli tu: protegge questo menu, l'Agent non lo conosce.\nPoi lo "
                + "schermo mostra il codice di abbinamento, sei cifre dell'Agent: scrivilo nel back office, in Schermi.");
        EditText agent = new EditText(this);
        agent.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        agent.setHint("192.168.1.20");
        agent.setText(prefs.agent());
        EditText pin = new EditText(this);
        // Solo cifre: sullo schermo del cliente c'è il tastierino, non la tastiera di Android.
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setHint(firstRun ? "PIN del monitor, lo scegli tu (almeno 4 cifre)" : "Nuovo PIN (vuoto = non cambia)");
        EditText confirm = new EditText(this);
        confirm.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        confirm.setHint("Ripeti il PIN");
        form.addView(help);
        form.addView(agent);
        form.addView(pin);
        form.addView(confirm);
        View content = form;
        if (secondScreen) {
            // Sullo schermo del cliente: i campi a sinistra e il tastierino a destra (in verticale, sotto).
            Keypad.allowDots(agent);
            boolean wide = root.getWidth() >= root.getHeight();
            LinearLayout both = new LinearLayout(this);
            both.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            both.addView(form, wide ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            View pad = Keypad.create(this, agent, pin, confirm);
            LinearLayout.LayoutParams padSize = wide ? new LinearLayout.LayoutParams(dp(260), ViewGroup.LayoutParams.WRAP_CONTENT)
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (wide)
                padSize.leftMargin = dp(16);
            both.addView(pad, padSize);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(padded(both));
            content = scroll;
        } else {
            content = padded(form);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(firstRun ? "Bluetech Display — prima configurazione" : "Bluetech Display — configurazione")
                .setView(content)
                .setCancelable(!firstRun)
                .setPositiveButton("Salva", null)
                .setNegativeButton(firstRun ? "Indietro" : "Annulla", (d, w) -> backToStart());
        dialog = builder.create();
        dialog.setOnShowListener(d -> {
            Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setOnClickListener(v -> {
                String address = Prefs.normalize(agent.getText().toString());
                if (address == null) {
                    agent.setError("Indirizzo non valido. Esempio: 192.168.1.20");
                    return;
                }
                String newPin = pin.getText().toString();
                boolean changePin = firstRun || newPin.length() > 0 || confirm.getText().length() > 0;
                if (changePin && (newPin.length() < Prefs.PIN_MIN_LENGTH || !newPin.matches("[0-9]+"))) {
                    pin.setError("Almeno " + Prefs.PIN_MIN_LENGTH + " cifre, solo cifre");
                    return;
                }
                if (changePin && !newPin.equals(confirm.getText().toString())) {
                    confirm.setError("I due PIN non coincidono");
                    return;
                }
                if (!address.equals(prefs.agent()))
                    prefs.saveAgentScreen("");   // un altro Agent: lo schermo lo dirà lui, se lo sceglie
                prefs.save(address, changePin ? newPin : null);
                prefs.saveDemo(false);   // collegato l'Agent, il monitor mostra le sue casse
                showControls();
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
        // Scelto dal back office: qui non si cambia, all'Agent collegato tornerebbe subito com'era.
        String byAgent = prefs.demo() || !prefs.configured() ? "" : prefs.agentScreen();
        boolean choice = hasSecondScreen() && byAgent.isEmpty();
        boolean several = hasSecondScreen();
        for (Display display : Screens.all(this)) {
            boolean main = display.getDisplayId() == Display.DEFAULT_DISPLAY;
            if (!choice) {
                // Un solo schermo: si vede com'è, ma non c'è niente da scegliere.
                TextView line = new TextView(this);
                line.setText(describe(display, here) + (Screens.canHost(display) ? "" : "\nPrivato (di un'altra app)"));
                line.setPadding(0, dp(6), 0, dp(6));
                group.addView(line);
                continue;
            }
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
        if (choice && !current.isEmpty() && chosen == null) {
            // La scelta resta anche se lo schermo ora non c'è: al prossimo avvio con lo schermo collegato il monitor ci va.
            RadioButton missing = new RadioButton(this);
            missing.setId(View.generateViewId());
            missing.setText((Prefs.ANY_SECONDARY.equals(current) ? "Schermo secondario" : current) + "\nscelto, ora non collegato");
            missing.setTag(current);
            group.addView(missing);
            group.check(missing.getId());
        }
        TextView help = new TextView(this);
        if (!byAgent.isEmpty())
            help.setText("Lo schermo del monitor lo sceglie il back office dell'Agent, in Schermi: "
                    + (Prefs.AGENT_SECONDARY.equals(byAgent) ? "il secondo schermo, del cliente." : "lo schermo principale.")
                    + (Prefs.AGENT_SECONDARY.equals(byAgent) && !several ? " Android però ne vede uno solo: il monitor resta qui." : "")
                    + "\n\nPer sceglierlo da qui, nel back office metti \"Lo sceglie il dispositivo\".");
        else if (choice)
            help.setText("Il monitor sta su un solo schermo, quello scelto. Su uno schermo diverso dal principale non prende mai "
                    + "la tastiera né il lettore di codici a barre, e sul vetro funziona solo il pulsante della copia di carta. "
                    + "Uno schermo senza un'app sua mostra una copia del principale.");
        else
            help.setText("Android vede un solo schermo: la scelta compare quando ne vede due. Se il dispositivo ha un secondo "
                    + "schermo e qui non c'è, lo copia a livello hardware: va cercata un'impostazione del produttore, di "
                    + "solito \"Estendi\" invece di \"Duplica\"."
                    + (current.isEmpty() ? "" : "\n\nEra stato scelto uno schermo secondario, ora non collegato: il monitor "
                    + "resta su questo, senza tastiera e con il solo pulsante della copia. \"Usa lo schermo principale\" "
                    + "lo riporta come su un tablet."));
        help.setPadding(0, dp(12), 0, dp(12));
        TextView device = new TextView(this);
        device.setText(deviceInfo());
        form.addView(group);
        form.addView(help);
        form.addView(device);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(padded(form));

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(several ? "Schermi" : "Schermo e dispositivo")
                .setView(scroll)
                .setNegativeButton("Chiudi", (d, w) -> backToStart())
                .setOnCancelListener(d -> backToStart());
        if (choice)
            builder.setPositiveButton("Usa questo schermo", null);
        else if (!current.isEmpty() && byAgent.isEmpty())
            builder.setPositiveButton("Usa lo schermo principale", null);
        dialog = builder.create();
        dialog.setOnShowListener(d -> {
            Button use = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (use == null)
                return;
            use.setOnClickListener(v -> {
                if (!choice) {
                    useScreen(Prefs.MAIN_SCREEN);
                    return;
                }
                View checked = group.findViewById(group.getCheckedRadioButtonId());
                if (checked != null)
                    useScreen((String) checked.getTag());
            });
        });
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
                backToStart();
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
        backToStart();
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
        if (Screens.streamed(display))
            text.append("\nVirtuale: lo porta al pannello il POS, le foto dell'attesa cambiano con un taglio netto");
        return text.toString();
    }

    /** Quello che serve sapere di un POS per il monitor e per il pagamento con Nexi sullo stesso dispositivo. */
    private String deviceInfo() {
        StringBuilder text = new StringBuilder("Dispositivo: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append("\nAndroid ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(')');
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q)
            text.append(": per due app su due schermi serve Android 10");
        text.append('\n').append(Nfc.describe(this, prefs, currentDisplay(), root.getWidth(), root.getHeight()))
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
        stopNfcFinder();
        if (dialog != null)
            dialog.dismiss();
        if (web != null)
            web.destroy();
        super.onDestroy();
    }
}
