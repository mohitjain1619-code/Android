package com.mohit.camverz;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Vibrator;
import android.util.Log;

/**
 * Production-grade audio ringtone and dial-tone manager.
 * Guarantees zero ghost ringing: immediately silences ringers when a call
 * is cancelled, answered, rejected, or disconnected across all Android OEMs.
 */
public class CallRingtoneManager {
    private static final String TAG = "CallRingtoneManager";

    private static volatile CallRingtoneManager instance;
    private Ringtone incomingRingtone;
    private ToneGenerator outgoingToneGenerator;
    private Vibrator vibrator;
    private boolean isPlaying = false;
    private final android.os.Handler autoStopHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable autoStopRunnable = this::stop;

    private CallRingtoneManager() {}

    public static CallRingtoneManager getInstance() {
        if (instance == null) {
            synchronized (CallRingtoneManager.class) {
                if (instance == null) {
                    instance = new CallRingtoneManager();
                }
            }
        }
        return instance;
    }

    /**
     * Start incoming call ringing and vibration.
     */
    public synchronized void startIncomingRinging(Context context) {
        if (context == null) return;
        try {
            stop(); // Clean slate — always allow fresh incoming call to ring loudly

            // Ensure AudioManager is not stuck in MODE_IN_COMMUNICATION from a previous call
            try {
                if (!CallManager.isCallActive()) {
                    AudioManager am = (AudioManager) context.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
                    if (am != null && am.getMode() != AudioManager.MODE_NORMAL) {
                        am.setMode(AudioManager.MODE_NORMAL);
                    }
                }
            } catch (Exception ignored) {}

            Uri ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (ringtoneUri == null) {
                ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            }

            incomingRingtone = RingtoneManager.getRingtone(context.getApplicationContext(), ringtoneUri);
            autoStopHandler.removeCallbacks(autoStopRunnable);

            if (incomingRingtone != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    AudioAttributes attributes = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .setFlags(AudioAttributes.FLAG_AUDIBILITY_ENFORCED)
                            .build();
                    incomingRingtone.setAudioAttributes(attributes);
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    incomingRingtone.setLooping(true);
                }
                incomingRingtone.play();
            }

            vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                long[] pattern = {0, 1000, 500, 1000, 500, 1000};
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(android.os.VibrationEffect.createWaveform(pattern, 0));
                } else {
                    vibrator.vibrate(pattern, 0);
                }
            }

            isPlaying = true;
            autoStopHandler.removeCallbacks(autoStopRunnable);
            autoStopHandler.postDelayed(autoStopRunnable, 25000); // 25s auto silence
            Log.d(TAG, "🔔 Incoming call ringtone started (looping loud ringtone with 25s timeout)");
        } catch (Exception e) {
            Log.e(TAG, "Error starting incoming ringtone: " + e.getMessage());
        }
    }

    /**
     * Start outgoing dial tone while waiting for receiver to pick up.
     */
    public synchronized void startOutgoingRinging() {
        if (isPlaying) return;
        try {
            stop();
            outgoingToneGenerator = new ToneGenerator(AudioManager.STREAM_VOICE_CALL, 80);
            outgoingToneGenerator.startTone(ToneGenerator.TONE_SUP_RINGTONE);
            isPlaying = true;
            Log.d(TAG, "📞 Outgoing ringing tone started");
        } catch (Exception e) {
            Log.w(TAG, "Unable to start ToneGenerator: " + e.getMessage());
        }
    }

    /**
     * Instantly silence any active ringtone, vibration, or dial-tone.
     */
    public synchronized void stop() {
        try {
            autoStopHandler.removeCallbacks(autoStopRunnable);

            if (incomingRingtone != null) {
                if (incomingRingtone.isPlaying()) {
                    incomingRingtone.stop();
                }
                incomingRingtone = null;
            }

            if (outgoingToneGenerator != null) {
                outgoingToneGenerator.stopTone();
                outgoingToneGenerator.release();
                outgoingToneGenerator = null;
            }

            if (vibrator != null) {
                vibrator.cancel();
                vibrator = null;
            }

            Log.d(TAG, "🔕 Ringtone and vibration stopped cleanly");
        } catch (Exception e) {
            Log.e(TAG, "Error stopping ringtone: " + e.getMessage());
        } finally {
            isPlaying = false;
        }
    }

    public boolean isPlaying() {
        return isPlaying;
    }
}

