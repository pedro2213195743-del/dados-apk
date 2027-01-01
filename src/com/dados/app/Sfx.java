package com.dados.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Build;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.Random;

/** Sonidos de baja latencia (SoundPool, con paneo estéreo) y vibración háptica. */
final class Sfx {
    private final SoundPool pool;
    private final int[] wood = new int[3];
    private final int[] clack = new int[2];
    private final int land, whoosh, chime, jackpot, tick;
    private final Vibrator vibrator;
    private final Random rnd = new Random();
    private long lastVibe;
    boolean soundOn = true;

    Sfx(Context c) {
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        pool = new SoundPool.Builder().setMaxStreams(16).setAudioAttributes(aa).build();
        wood[0] = pool.load(c, R.raw.wood1, 1);
        wood[1] = pool.load(c, R.raw.wood2, 1);
        wood[2] = pool.load(c, R.raw.wood3, 1);
        clack[0] = pool.load(c, R.raw.clack1, 1);
        clack[1] = pool.load(c, R.raw.clack2, 1);
        land = pool.load(c, R.raw.land, 1);
        whoosh = pool.load(c, R.raw.whoosh, 1);
        chime = pool.load(c, R.raw.chime, 1);
        jackpot = pool.load(c, R.raw.jackpot, 1);
        tick = pool.load(c, R.raw.tick, 1);
        vibrator = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
    }

    /** pan: -1 izquierda … 1 derecha. */
    private void play(int id, float vol, float pan, float rate) {
        if (!soundOn || id == 0) return;
        vol = Math.max(0f, Math.min(1f, vol));
        pan = Math.max(-1f, Math.min(1f, pan));
        float l = vol * (1f - Math.max(0f, pan) * 0.7f);
        float r = vol * (1f - Math.max(0f, -pan) * 0.7f);
        pool.play(id, l, r, 1, 0, rate);
    }

    private float vary() { return 0.9f + rnd.nextFloat() * 0.25f; }

    void wood(float vol, float pan)  { play(wood[rnd.nextInt(3)], vol, pan, vary()); }
    void clack(float vol, float pan) { play(clack[rnd.nextInt(2)], vol, pan, vary()); }
    void land(float vol, float pan)  { play(land, vol, pan, vary()); }
    void whoosh()  { play(whoosh, 0.7f, 0f, vary()); }
    void chime()   { play(chime, 0.8f, 0f, 1f); }
    void jackpot() { play(jackpot, 0.9f, 0f, 1f); }
    void tick()    { play(tick, 0.6f, 0f, 1f); }

    void haptic(int ms, int amp) {
        long now = SystemClock.uptimeMillis();
        if (now - lastVibe < 45 || vibrator == null || !vibrator.hasVibrator()) return;
        lastVibe = now;
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createOneShot(ms, Math.max(1, Math.min(255, amp))));
        } else {
            vibrator.vibrate(ms);
        }
    }

    void celebrate() {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        long[] t = {0, 40, 70, 40, 70, 90};
        if (Build.VERSION.SDK_INT >= 26) {
            int[] a = {0, 180, 0, 180, 0, 255};
            vibrator.vibrate(VibrationEffect.createWaveform(t, a, -1));
        } else {
            vibrator.vibrate(t, -1);
        }
    }

    void release() { pool.release(); }
}
