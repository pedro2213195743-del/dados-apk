package com.dados.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Dados premium: agita el teléfono, desliza o toca para lanzar. */
public class MainActivity extends Activity implements SensorEventListener {

    private TableView table;
    private TextView countText, soundBtn;
    private Sfx sfx;
    private SharedPreferences prefs;
    private SensorManager sensors;
    private Sensor accel;

    private final float[] gravity = new float[3];
    private boolean gravityInit;
    private long lastTs;
    private float d;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        d = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("dados", MODE_PRIVATE);

        Window w = getWindow();
        w.setStatusBarColor(0xFF2B1A10);
        w.setNavigationBarColor(0xFF140B06);
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        sfx = new Sfx(this);
        sfx.soundOn = prefs.getBoolean("sound", true);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        accel = sensors != null ? sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF2B1A10, 0xFF1C110A, 0xFF140B06}));

        // ---- barra superior
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(px(20), px(12), px(16), px(4));
        final TextView title = new TextView(this);
        title.setText("DADOS");
        title.setTextSize(28);
        title.setLetterSpacing(0.3f);
        title.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        title.setTextColor(0xFFF2C14E);
        title.setShadowLayer(10 * d, 0, 2 * d, 0x99000000);
        title.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                title.getPaint().setShader(new LinearGradient(0, 0, 0, b - t,
                        new int[]{0xFFFFF6D5, 0xFFF2C14E, 0xFFB8860B}, null, Shader.TileMode.CLAMP)));
        top.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        soundBtn = circleButton("");
        updateSoundIcon();
        soundBtn.setOnClickListener(v -> {
            sfx.soundOn = !sfx.soundOn;
            prefs.edit().putBoolean("sound", sfx.soundOn).apply();
            updateSoundIcon();
            sfx.tick();
        });
        top.addView(soundBtn);
        root.addView(top);

        // ---- mesa
        table = new TableView(this);
        table.setSfx(sfx);
        table.setCount(prefs.getInt("count", 2));
        root.addView(table, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- controles inferiores
        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(px(16), px(6), px(16), px(18));

        TextView minus = circleButton("−");
        TextView plus = circleButton("+");
        countText = new TextView(this);
        countText.setTextColor(0xFFF5EBD0);
        countText.setTextSize(16);
        countText.setGravity(Gravity.CENTER);
        countText.setMinWidth(px(74));
        minus.setOnClickListener(v -> changeCount(-1));
        plus.setOnClickListener(v -> changeCount(1));
        bottom.addView(minus);
        bottom.addView(countText);
        bottom.addView(plus);

        TextView roll = new TextView(this);
        roll.setText("LANZAR");
        roll.setTextSize(20);
        roll.setLetterSpacing(0.2f);
        roll.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        roll.setTextColor(0xFF3E2410);
        roll.setGravity(Gravity.CENTER);
        GradientDrawable gold = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFFFF1B8, 0xFFF2C14E, 0xFFB8860B});
        gold.setCornerRadius(px(30));
        gold.setStroke(px(1), 0xFFFFF6D5);
        roll.setBackground(gold);
        roll.setElevation(px(6));
        roll.setOnClickListener(v -> table.throwDice());
        pressEffect(roll);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(58), 1f);
        lp.setMargins(px(14), 0, 0, 0);
        bottom.addView(roll, lp);
        root.addView(bottom);

        setContentView(root);
        updateCount();
    }

    private TextView circleButton(String text) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(22);
        b.setTextColor(0xFFF2C14E);
        b.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0x22FFE0B2);
        bg.setStroke(px(1.5f), 0xFFB8860B);
        b.setBackground(bg);
        b.setLayoutParams(new LinearLayout.LayoutParams(px(46), px(46)));
        pressEffect(b);
        return b;
    }

    private void pressEffect(View v) {
        v.setOnTouchListener((view, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start();
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP
                    || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            }
            return false;
        });
    }

    private void updateSoundIcon() {
        soundBtn.setText(sfx.soundOn ? "🔊" : "🔇");
        soundBtn.setTextSize(18);
        soundBtn.setContentDescription(sfx.soundOn ? "Silenciar" : "Activar sonido");
    }

    private void changeCount(int delta) {
        int n = Math.max(1, Math.min(6, table.getCount() + delta));
        if (n == table.getCount()) return;
        table.setCount(n);
        prefs.edit().putInt("count", n).apply();
        sfx.tick();
        updateCount();
    }

    private void updateCount() {
        int n = table.getCount();
        countText.setText(n + (n == 1 ? " dado" : " dados"));
    }

    private int px(float dp) { return Math.round(dp * d); }

    // ---------------------------------------------------------------- sensor (agitar)

    @Override
    protected void onResume() {
        super.onResume();
        gravityInit = false;
        lastTs = 0;
        if (accel != null) sensors.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensors != null) sensors.unregisterListener(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        sfx.release();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float dt = lastTs == 0 ? 0.02f : Math.min(0.05f, (e.timestamp - lastTs) / 1e9f);
        lastTs = e.timestamp;
        if (!gravityInit) {
            System.arraycopy(e.values, 0, gravity, 0, 3);
            gravityInit = true;
            return;
        }
        // filtro pasa-altos: separa la gravedad del movimiento de la mano
        float lx, ly, lz;
        gravity[0] = 0.85f * gravity[0] + 0.15f * e.values[0];
        gravity[1] = 0.85f * gravity[1] + 0.15f * e.values[1];
        gravity[2] = 0.85f * gravity[2] + 0.15f * e.values[2];
        lx = e.values[0] - gravity[0];
        ly = e.values[1] - gravity[1];
        lz = e.values[2] - gravity[2];
        float mag = (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
        // ejes del sensor → pantalla (x derecha, y hacia abajo), orientación vertical
        table.shake(-lx, ly, mag, dt);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}
