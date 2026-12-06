package it.bluetech.display;

import android.content.Context;
import android.text.Editable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

/**
 * Il tastierino dei dialoghi sullo schermo del cliente: lì Android non apre la tastiera, nemmeno sullo schermo della
 * cassa. Cifre, la cancellazione (tenuta premuta svuota il campo) e il punto solo per l'indirizzo dell'Agent (la porta
 * 5080 si aggiunge da sola, Prefs.normalize). Scrive nel campo che ha il cursore; un tocco su un campo lo sceglie.
 */
final class Keypad {
    private Keypad() {
    }

    /** I campi a cui serve anche il punto (l'indirizzo). */
    private static final Object DOTS = new Object();
    private static final int MAX_LENGTH = 64;

    /** Segna il campo dell'indirizzo: il tastierino mostra anche il punto quando lo si scrive. */
    static void allowDots(EditText field) {
        field.setTag(DOTS);
    }

    /** Il tastierino per questi campi; i campi non aprono più la tastiera di sistema (una fisica funziona lo stesso). */
    static View create(Context context, EditText... fields) {
        LinearLayout pad = new LinearLayout(context);
        pad.setOrientation(LinearLayout.VERTICAL);
        Button dot = key(context, ".");
        String[][] rows = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}};
        for (String[] row : rows) {
            LinearLayout line = line(context);
            for (String digit : row) {
                Button key = key(context, digit);
                key.setOnClickListener(v -> type(target(fields), digit));
                line.addView(key, cell());
            }
            pad.addView(line);
        }
        LinearLayout last = line(context);
        dot.setOnClickListener(v -> type(target(fields), "."));
        Button zero = key(context, "0");
        zero.setOnClickListener(v -> type(target(fields), "0"));
        Button delete = key(context, "⌫");
        delete.setContentDescription("Cancella");
        delete.setOnClickListener(v -> erase(target(fields)));
        delete.setOnLongClickListener(v -> {
            EditText field = target(fields);
            if (field != null)
                field.setText("");
            return true;
        });
        last.addView(dot, cell());
        last.addView(zero, cell());
        last.addView(delete, cell());
        pad.addView(last);

        for (EditText field : fields) {
            field.setShowSoftInputOnFocus(false);
            field.setOnFocusChangeListener((v, focused) -> {
                if (focused)
                    showDot(dot, field);
            });
        }
        if (fields.length > 0)
            showDot(dot, target(fields));
        return pad;
    }

    private static void showDot(Button dot, EditText field) {
        dot.setVisibility(field != null && field.getTag() == DOTS ? View.VISIBLE : View.INVISIBLE);
    }

    /** Il campo con il cursore, o il primo vuoto, o il primo. */
    private static EditText target(EditText[] fields) {
        for (EditText field : fields)
            if (field.hasFocus())
                return field;
        for (EditText field : fields)
            if (field.length() == 0)
                return field;
        return fields.length == 0 ? null : fields[0];
    }

    private static void type(EditText field, String text) {
        if (field == null || field.length() >= MAX_LENGTH || (".".equals(text) && field.getTag() != DOTS))
            return;
        field.requestFocus();
        Editable value = field.getText();
        int start = Math.max(0, Math.min(field.getSelectionStart(), field.getSelectionEnd()));
        int end = Math.max(0, Math.max(field.getSelectionStart(), field.getSelectionEnd()));
        value.replace(start, end, text);
        field.setError(null);
    }

    private static void erase(EditText field) {
        if (field == null)
            return;
        field.requestFocus();
        Editable value = field.getText();
        int start = Math.min(field.getSelectionStart(), field.getSelectionEnd());
        int end = Math.max(field.getSelectionStart(), field.getSelectionEnd());
        if (start < 0)
            start = end = value.length();
        if (start != end)
            value.delete(start, end);
        else if (start > 0)
            value.delete(start - 1, start);
    }

    private static LinearLayout line(Context context) {
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER);
        return line;
    }

    private static Button key(Context context, String label) {
        Button key = new Button(context);
        key.setText(label);
        key.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        key.setAllCaps(false);
        key.setMinHeight(dp(context, 56));
        key.setMinimumHeight(dp(context, 56));
        return key;
    }

    private static LinearLayout.LayoutParams cell() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
