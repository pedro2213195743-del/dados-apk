package com.dados.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Random;

/** App de dados simple: elige 1-3 dados y toca para tirarlos. */
public class MainActivity extends Activity {

    private final Random random = new Random();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private LinearLayout diceRow;
    private TextView totalText;
    private TextView countText;
    private DieView[] dice = new DieView[0];
    private int count = 2;
    private boolean rolling = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        float d = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(Color.parseColor("#1B5E20"));
        root.setPadding((int) (16 * d), (int) (48 * d), (int) (16 * d), (int) (32 * d));

        TextView title = new TextView(this);
        title.setText("🎲 Dados");
        title.setTextColor(Color.WHITE);
        title.setTextSize(32);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        // Selector de cantidad de dados
        LinearLayout countRow = new LinearLayout(this);
        countRow.setGravity(Gravity.CENTER);
        countRow.setPadding(0, (int) (16 * d), 0, 0);
        Button minus = smallButton("−");
        Button plus = smallButton("+");
        countText = new TextView(this);
        countText.setTextColor(Color.WHITE);
        countText.setTextSize(20);
        countText.setPadding((int) (20 * d), 0, (int) (20 * d), 0);
        minus.setOnClickListener(v -> setCount(count - 1));
        plus.setOnClickListener(v -> setCount(count + 1));
        countRow.addView(minus);
        countRow.addView(countText);
        countRow.addView(plus);
        root.addView(countRow);

        // Zona de dados (ocupa el espacio central, tocar = tirar)
        diceRow = new LinearLayout(this);
        diceRow.setGravity(Gravity.CENTER);
        diceRow.setOrientation(LinearLayout.HORIZONTAL);
        diceRow.setOnClickListener(v -> roll());
        root.addView(diceRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        totalText = new TextView(this);
        totalText.setTextColor(Color.WHITE);
        totalText.setTextSize(26);
        totalText.setTypeface(Typeface.DEFAULT_BOLD);
        totalText.setGravity(Gravity.CENTER);
        totalText.setPadding(0, 0, 0, (int) (16 * d));
        root.addView(totalText);

        Button rollBtn = new Button(this);
        rollBtn.setText("TIRAR");
        rollBtn.setTextSize(22);
        rollBtn.setTextColor(Color.WHITE);
        rollBtn.setBackgroundColor(Color.parseColor("#E53935"));
        rollBtn.setOnClickListener(v -> roll());
        root.addView(rollBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (64 * d)));

        setContentView(root);
        setCount(count);
    }

    private Button smallButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(22);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.parseColor("#2E7D32"));
        float d = getResources().getDisplayMetrics().density;
        b.setLayoutParams(new LinearLayout.LayoutParams((int) (56 * d), (int) (48 * d)));
        return b;
    }

    private void setCount(int n) {
        if (rolling) return;
        count = Math.max(1, Math.min(3, n));
        countText.setText(count + (count == 1 ? " dado" : " dados"));
        diceRow.removeAllViews();
        dice = new DieView[count];
        float d = getResources().getDisplayMetrics().density;
        int size = (int) ((count == 1 ? 180 : count == 2 ? 140 : 100) * d);
        for (int i = 0; i < count; i++) {
            dice[i] = new DieView(this);
            dice[i].value = 1 + random.nextInt(6);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMargins((int) (8 * d), 0, (int) (8 * d), 0);
            diceRow.addView(dice[i], lp);
        }
        totalText.setText("Toca para tirar");
    }

    private void roll() {
        if (rolling) return;
        rolling = true;
        totalText.setText("…");
        final int frames = 12;
        for (int f = 0; f <= frames; f++) {
            final int frame = f;
            handler.postDelayed(() -> {
                int total = 0;
                for (DieView die : dice) {
                    die.value = 1 + random.nextInt(6);
                    die.setRotation(frame == frames ? 0 : random.nextInt(40) - 20);
                    die.invalidate();
                    total += die.value;
                }
                if (frame == frames) {
                    totalText.setText(count > 1 ? "Total: " + total : "Resultado: " + total);
                    rolling = false;
                }
            }, f * 60L);
        }
    }

    /** Vista que dibuja un dado con sus puntos. */
    static class DieView extends View {
        int value = 1;
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        DieView(Context c) {
            super(c);
            body.setColor(Color.WHITE);
            dot.setColor(Color.parseColor("#212121"));
            shadow.setColor(Color.parseColor("#55000000"));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            float pad = s * 0.04f;
            float r = s * 0.16f;
            rect.set(pad + s * 0.03f, pad + s * 0.03f, s - pad + s * 0.03f, s - pad + s * 0.03f);
            canvas.drawRoundRect(rect, r, r, shadow);
            rect.set(pad, pad, s - pad, s - pad);
            canvas.drawRoundRect(rect, r, r, body);

            float a = s * 0.27f, m = s * 0.5f, b = s * 0.73f;
            float dr = s * 0.08f;
            switch (value) {
                case 1: dots(canvas, dr, m, m); break;
                case 2: dots(canvas, dr, a, a, b, b); break;
                case 3: dots(canvas, dr, a, a, m, m, b, b); break;
                case 4: dots(canvas, dr, a, a, b, a, a, b, b, b); break;
                case 5: dots(canvas, dr, a, a, b, a, m, m, a, b, b, b); break;
                default: dots(canvas, dr, a, a, b, a, a, m, b, m, a, b, b, b); break;
            }
        }

        private void dots(Canvas c, float r, float... xy) {
            for (int i = 0; i < xy.length; i += 2) c.drawCircle(xy[i], xy[i + 1], r, dot);
        }
    }
}
