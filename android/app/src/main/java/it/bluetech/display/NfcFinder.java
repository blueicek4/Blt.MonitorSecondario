package it.bluetech.display;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;

/**
 * La ricerca dell'antenna NFC sullo schermo del monitor, sopra la pagina: i riquadri della griglia (NfcGrid) si
 * illuminano uno alla volta, il tecnico ci appoggia un telefono Android con l'NFC acceso e lo segue. Il POS intanto fa da
 * etichetta (NfcTag): dove il telefono la legge, lì c'è l'antenna. Non serve toccare lo schermo (quello del cliente spesso
 * non è touch), tutto va avanti da solo. Alla fine il punto trovato resta disegnato e la schermata chiede cosa farne.
 */
@SuppressLint("ViewConstructor")
final class NfcFinder extends View {
    interface Done {
        /** La ricerca è finita: il punto, o null se il telefono non si è mai letto. */
        void finished(NfcGrid.Result result);
    }

    static final int INTRO_SECONDS = 12;
    static final int CELL_SECONDS = 3;
    private static final long INTRO_MS = INTRO_SECONDS * 1000L;
    private static final long CELL_MS = CELL_SECONDS * 1000L;
    /** Il primo secondo su un riquadro serve a spostare il telefono: non si conta. */
    private static final long MOVE_MS = 1000;
    private static final long TICK_MS = 100;
    /** Una lettura appena fatta conta anche se il collegamento è già caduto (il telefono al limite del campo). */
    private static final long RECENT_MS = 300;

    private static final int INK = Color.argb(246, 11, 16, 23);
    private static final int ACCENT = Color.rgb(47, 111, 228);
    private static final int READ = Color.rgb(52, 199, 89);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Done done;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private NfcGrid grid;
    private long started;
    private boolean over;
    private NfcGrid.Result result;
    /** Android manda all'etichetta le richieste del telefono (null = non si sa), controllato ogni secondo. */
    private Boolean routed;
    private boolean preferred;
    private long checkedAt;
    /** Il riquadro scritto nell'etichetta (-1 la prova prima di partire): cambia quando se ne illumina un altro. */
    private int labelled = -2;

    NfcFinder(Context context, Done done) {
        super(context);
        this.done = done;
        line.setStyle(Paint.Style.STROKE);
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
    }

    /** Parte appena la schermata ha la sua misura. */
    void start() {
        over = false;
        result = null;
        grid = null;
        labelled = -2;
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    void stop() {
        over = true;
        handler.removeCallbacks(tick);
        if (preferred && getContext() instanceof Activity)
            NfcTag.unprefer((Activity) getContext());
        preferred = false;
    }

    /** Ogni secondo: l'etichetta è registrata e scelta da Android? Appena si può, la si mette davanti alle altre app. */
    private void check(long now) {
        if (now - checkedAt < 1000)
            return;
        checkedAt = now;
        if (!preferred && getContext() instanceof Activity)
            preferred = NfcTag.prefer((Activity) getContext());
        routed = NfcTag.routed(getContext());
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (over)
                return;
            long now = SystemClock.elapsedRealtime();
            if (grid == null) {
                if (getWidth() <= 0 || getHeight() <= 0) {
                    handler.postDelayed(this, TICK_MS);
                    return;
                }
                grid = new NfcGrid(getWidth() >= getHeight());
                started = now;
            }
            long elapsed = now - started - INTRO_MS;
            check(now);
            label(elapsed < 0 ? -1 : (int) Math.min(grid.cells() - 1, elapsed / CELL_MS));
            if (elapsed >= 0) {
                int cell = (int) (elapsed / CELL_MS);
                if (cell >= grid.cells()) {
                    over = true;
                    result = grid.result(getWidth(), getHeight());
                    invalidate();
                    done.finished(result);
                    return;
                }
                if (elapsed % CELL_MS >= MOVE_MS)
                    grid.sample(cell, read(now));
            }
            invalidate();
            handler.postDelayed(this, TICK_MS);
        }
    };

    /**
     * Nell'etichetta c'è il numero del riquadro illuminato: un telefono che mostra le etichette (o un'app come NFC Tools)
     * dice al tecnico dove l'ha letta. Il punto non dipende da questo: il POS sa da sé quando il telefono l'ha letta, nel
     * momento stesso, e quale riquadro era acceso. Il file letto non cambia a metà lettura (Type4Tag).
     */
    private void label(int cell) {
        if (cell == labelled)
            return;
        labelled = cell;
        NfcTag.TAG.setMessage(Type4Tag.text(cell < 0 ? "Bluetech Display: prova dell'NFC riuscita"
                : "Bluetech Display: NFC letto sul riquadro " + (cell + 1) + " di " + grid.cells(), "it"));
    }

    private static boolean read(long now) {
        long last = NfcTag.lastSeen();
        return NfcTag.present() || (last > 0 && now - last <= RECENT_MS);
    }

    /** Quanto dura tutta la ricerca, per dirlo prima. */
    static int seconds(boolean landscape) {
        return INTRO_SECONDS + new NfcGrid(landscape).cells() * CELL_SECONDS;
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(INK);
        if (grid == null)
            return;
        int width = getWidth();
        int height = getHeight();
        float shorter = Math.min(width, height);
        float cellWidth = (float) width / grid.columns;
        float cellHeight = (float) height / grid.rows;
        float gap = shorter / 120f;
        long now = SystemClock.elapsedRealtime();
        long elapsed = now - started - INTRO_MS;
        int current = over ? grid.cells() : elapsed < 0 ? -1 : (int) (elapsed / CELL_MS);
        boolean phone = read(now);

        for (int i = 0; i < grid.cells(); i++) {
            float x = grid.centerX(i) * width;
            float y = grid.centerY(i) * height;
            box.set(x - cellWidth / 2 + gap, y - cellHeight / 2 + gap, x + cellWidth / 2 - gap, y + cellHeight / 2 - gap);
            float corner = shorter / 60f;
            if (i == current) {
                double pulse = Math.sin(now / 180.0);
                fill.setColor(ACCENT);
                fill.setAlpha((int) (150 + 60 * pulse));
                canvas.drawRoundRect(box, corner, corner, fill);
                line.setColor(phone ? READ : Color.WHITE);
                line.setStrokeWidth(shorter / 90f);
                canvas.drawRoundRect(box, corner, corner, line);
                drawCellText(canvas, i, phone);
                float progress = (float) (elapsed % CELL_MS) / CELL_MS;
                fill.setColor(Color.WHITE);
                fill.setAlpha(200);
                float bar = shorter / 70f;
                canvas.drawRect(box.left + corner, box.bottom - bar * 2, box.left + corner + (box.width() - corner * 2) * progress, box.bottom - bar, fill);
                continue;
            }
            if (i < current) {
                float w = grid.weight(i);
                if (w > 0f) {
                    fill.setColor(READ);
                    fill.setAlpha((int) (50 + 180 * w));
                    canvas.drawRoundRect(box, corner, corner, fill);
                }
            }
            line.setColor(Color.WHITE);
            line.setAlpha(i < current ? 70 : 40);
            line.setStrokeWidth(shorter / 400f);
            canvas.drawRoundRect(box, corner, corner, line);
        }

        if (current < 0)
            drawIntro(canvas, width, height, elapsed, phone);
        else if (over && result != null)
            drawResult(canvas, width, height);
        drawDiagnosis(canvas, width, height, phone);
    }

    /**
     * In basso, piccolo: cosa vede Android. Se il telefono legge "qualcosa" ma qui le richieste restano a zero, quello che
     * legge non è l'etichetta dell'app (un adesivo nel display, un altro lettore) o Android la manda a un'altra app.
     */
    private void drawDiagnosis(Canvas canvas, int width, int height, boolean phone) {
        float shorter = Math.min(width, height);
        String text = "Android: " + (routed == null ? "non si sa se l'etichetta è attiva" : routed ? "etichetta attiva ✓" : "etichetta NON attiva")
                + (preferred ? " · prioritaria ✓" : "")
                + " · richieste dal telefono: " + NfcTag.requests()
                + (NfcTag.requests() > 0 ? " (ultima " + NfcTag.lastRequest() + ")" : "")
                + " · allontanamenti: " + NfcTag.losses()
                + (phone ? " · telefono nel campo" : "");
        this.text.setTextAlign(Paint.Align.CENTER);
        this.text.setFakeBoldText(false);
        this.text.setTextSize(shorter / 42f);
        float y = height - shorter / 50f;
        fill.setColor(INK);
        fill.setAlpha(230);
        float half = Math.min(width / 2f, this.text.measureText(text) / 2f + shorter / 40f);
        box.set(width / 2f - half, y - this.text.getTextSize() * 1.3f, width / 2f + half, y + this.text.getTextSize() * 0.5f);
        canvas.drawRoundRect(box, shorter / 80f, shorter / 80f, fill);
        canvas.drawText(text, width / 2f, y, this.text);
    }

    private void drawCellText(Canvas canvas, int cell, boolean phone) {
        float size = Math.min(box.width(), box.height()) / 5f;
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        text.setTextSize(size);
        canvas.drawText("Telefono qui", box.centerX(), box.centerY() - size * 0.2f, text);
        text.setFakeBoldText(false);
        text.setTextSize(size * 0.6f);
        canvas.drawText((cell + 1) + " di " + grid.cells() + (phone ? " · letto ✓" : ""), box.centerX(), box.centerY() + size * 0.8f, text);
    }

    private void drawIntro(Canvas canvas, int width, int height, long elapsed, boolean phone) {
        float shorter = Math.min(width, height);
        long left = Math.max(1, (-elapsed + 999) / 1000);
        String body = "Prendi un telefono Android sbloccato, con l'NFC acceso.\n"
                + "Appoggialo con il dorso sul riquadro che si illumina e tienilo fermo; quando si accende il successivo, "
                + "spostalo lì. Sono " + grid.cells() + " riquadri, " + CELL_SECONDS + " secondi l'uno.\n\n"
                + (phone ? "Telefono letto ✓" : "Per provare il telefono, avvicinalo allo schermo: quando lo leggo lo scrivo qui.")
                + "\n\nSi parte tra " + left + " s";
        drawBlock(canvas, "Dov'è l'NFC di questo schermo?", body, width, height, shorter);
    }

    private void drawResult(Canvas canvas, int width, int height) {
        float shorter = Math.min(width, height);
        float x = result.x * width;
        float y = result.y * height;
        float radius = result.radius * shorter;
        fill.setColor(ACCENT);
        fill.setAlpha(110);
        canvas.drawCircle(x, y, radius, fill);
        line.setColor(Color.WHITE);
        line.setAlpha(255);
        line.setStrokeWidth(shorter / 120f);
        canvas.drawCircle(x, y, radius, line);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        text.setTextSize(Math.max(shorter / 22f, radius / 3f));
        canvas.drawText("NFC", x, y + text.getTextSize() / 3f, text);
        text.setFakeBoldText(false);
    }

    private void drawBlock(Canvas canvas, String title, String body, int width, int height, float shorter) {
        int wrap = (int) Math.min(width * 0.84f, shorter * 1.5f);
        text.setTextAlign(Paint.Align.LEFT);
        text.setFakeBoldText(true);
        text.setTextSize(shorter / 13f);
        StaticLayout head = StaticLayout.Builder.obtain(title, 0, title.length(), new TextPaint(text), wrap)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).build();
        text.setFakeBoldText(false);
        text.setTextSize(shorter / 24f);
        StaticLayout lines = StaticLayout.Builder.obtain(body, 0, body.length(), new TextPaint(text), wrap)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 1.15f).build();
        float space = shorter / 25f;
        float total = head.getHeight() + space + lines.getHeight();
        float top = (height - total) / 2f;
        float padding = shorter / 20f;
        fill.setColor(INK);
        fill.setAlpha(235);
        box.set((width - wrap) / 2f - padding, top - padding, (width + wrap) / 2f + padding, top + total + padding);
        canvas.drawRoundRect(box, shorter / 40f, shorter / 40f, fill);
        canvas.save();
        canvas.translate((width - wrap) / 2f, top);
        head.draw(canvas);
        canvas.translate(0, head.getHeight() + space);
        lines.draw(canvas);
        canvas.restore();
    }
}
