package it.bluetech.display;

/**
 * La ricerca dell'antenna NFC sullo schermo, senza Android: una griglia di riquadri (4 × 3 in orizzontale, 3 × 4 in
 * verticale), per ognuno quante volte il telefono era nel campo mentre era appoggiato lì. Il punto è la media dei centri
 * pesata da quelle letture; il raggio copre i riquadri dove si legge. Si prova sul PC (NfcGridTest).
 */
final class NfcGrid {
    final int columns;
    final int rows;
    private final int[] hits;
    private final int[] samples;

    NfcGrid(boolean landscape) {
        columns = landscape ? 4 : 3;
        rows = landscape ? 3 : 4;
        hits = new int[columns * rows];
        samples = new int[columns * rows];
    }

    int cells() {
        return columns * rows;
    }

    /**
     * I riquadri si seguono per righe, a serpentina (la prima da sinistra a destra, la seconda all'indietro): il telefono
     * si sposta sempre sul riquadro accanto.
     */
    float centerX(int cell) {
        int column = cell % columns;
        if ((cell / columns) % 2 == 1)
            column = columns - 1 - column;
        return (column + 0.5f) / columns;
    }

    float centerY(int cell) {
        return (cell / columns + 0.5f) / rows;
    }

    /** Un controllo mentre il telefono è sul riquadro: letto o no. */
    void sample(int cell, boolean read) {
        samples[cell]++;
        if (read)
            hits[cell]++;
    }

    /** La parte del tempo in cui il telefono su quel riquadro si leggeva, da 0 a 1. */
    float weight(int cell) {
        return samples[cell] == 0 ? 0f : (float) hits[cell] / samples[cell];
    }

    /** Il punto per una finestra di quella misura in pixel, null se il telefono non si è mai letto. */
    Result result(int width, int height) {
        float total = 0f;
        float x = 0f;
        float y = 0f;
        int read = 0;
        for (int i = 0; i < cells(); i++) {
            float w = weight(i);
            if (w <= 0f)
                continue;
            read++;
            total += w;
            x += w * centerX(i) * width;
            y += w * centerY(i) * height;
        }
        if (total <= 0f)
            return null;
        x /= total;
        y /= total;
        float spread = 0f;
        for (int i = 0; i < cells(); i++) {
            float w = weight(i);
            float dx = centerX(i) * width - x;
            float dy = centerY(i) * height - y;
            spread += w * (dx * dx + dy * dy);
        }
        spread = (float) Math.sqrt(spread / total);
        float shorter = Math.min(width, height);
        float half = Math.min((float) width / columns, (float) height / rows) / 2f;
        float radius = Math.min(shorter / 2f, Math.max(half, spread));
        return new Result(x / width, y / height, radius / shorter, read, read > cells() / 3);
    }

    /**
     * Il punto trovato: centro in frazioni della larghezza e dell'altezza, raggio in frazione del lato corto. Se il
     * telefono si legge su più di un terzo dei riquadri, il punto è solo indicativo (rough).
     */
    static final class Result {
        final float x;
        final float y;
        final float radius;
        final int cells;
        final boolean rough;

        Result(float x, float y, float radius, int cells, boolean rough) {
            this.x = x;
            this.y = y;
            this.radius = radius;
            this.cells = cells;
            this.rough = rough;
        }
    }
}
