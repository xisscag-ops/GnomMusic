package com.musicgnom.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.exoplayer.ExoPlayer;
import android.media.VolumeProvider;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public class MediaPlaybackService extends Service {
    public static final String CHANNEL_ID = "music_gnom_playback";
    public static final int NOTIFICATION_ID = 1042;

    public static final String ACTION_UPDATE_STATE = "com.musicgnom.app.ACTION_UPDATE_STATE";
    public static final String ACTION_SYNC_QUEUE = "com.musicgnom.app.ACTION_SYNC_QUEUE";
    public static final String ACTION_PLAY_NATIVE = "com.musicgnom.app.ACTION_PLAY_NATIVE";
    public static final String ACTION_PAUSE_NATIVE = "com.musicgnom.app.ACTION_PAUSE_NATIVE";
    public static final String ACTION_SEEK_NATIVE = "com.musicgnom.app.ACTION_SEEK_NATIVE";
    public static final String ACTION_SET_EQ = "com.musicgnom.app.ACTION_SET_EQ";
    public static final String ACTION_SET_SPEED = "com.musicgnom.app.ACTION_SET_SPEED";
    public static final String ACTION_PLAY_PAUSE = "com.musicgnom.app.ACTION_PLAY_PAUSE";
    public static final String ACTION_NEXT = "com.musicgnom.app.ACTION_NEXT";
    public static final String ACTION_PREV = "com.musicgnom.app.ACTION_PREV";

    private static final long FADE_IN_MS = 1000L;
    private static final long FADE_OUT_MS = 1000L;
    private static final long RESUME_MICRO_FADE_MS = 220L;
    private static final float FADE_MIN_GAIN = 0.05f;
    private static final float DUCK_FACTOR = 0.25f;

    public static class QueueItem {
        public String id;
        public String path;
        public String contentUri;
        public String title;
        public long durationMs;
    }

    // Снимок состояния для синхронизации UI при возврате из фона
    public static volatile boolean isPlayingNow = false;
    public static volatile boolean isUsingNativePlayer = false;
    public static volatile boolean volumeKeyControlsEnabled = true;
    public static volatile String activeTrackId = "";
    public static volatile String activeTitle = "";
    private static final String KEY_WIDGET_TRACK = "widget_track_id";
    private long lastWidgetRefresh;
    public static volatile int activeQueueIndex = -1;
    public static volatile long activePositionMs = 0L;
    public static volatile long activeDurationMs = 0L;
    public static volatile String activeQueueIdsJson = "[]";
    public static volatile float activePlaybackSpeed = 1.0f;
    public static volatile int[] activeEqBands = new int[EqualizerBands.COUNT];
    public static volatile boolean isForegroundActive = false;
    private static volatile MediaPlaybackService runningInstance = null;

    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private PowerManager.WakeLock transitionWakeLock;
    private MediaSession mediaSession;
    private ExoPlayer mediaPlayer;
    public static volatile List<QueueItem> uiQueue;
    private void readUiQueue(Intent intent) {
        List<QueueItem> next = uiQueue;
        if (intent.getBooleanExtra("nativeQueue", false) && next != null) {
            queue.clear();
            queue.addAll(next);
            queueIndex = Math.max(0, Math.min(queue.size() - 1, intent.getIntExtra("activeIndex", 0)));
            activeQueueIndex = queueIndex;
            activeQueueIdsJson = buildQueueIdsJson();
        }
    }
    private DynamicsProcessing nativeDynamics;
    private Equalizer nativeEqualizer;
    private int attachedEqSessionId = 0;
    private int lastAppliedEqSessionId = 0;
    private final int[] lastAppliedEqBands = new int[EqualizerBands.COUNT];
    private boolean hasLastAppliedEq = false;
    private PendingIntent cachedContentPi;
    private Notification.Action cachedPrevAction;
    private Notification.Action cachedPlayAction;
    private Notification.Action cachedPauseAction;
    private Notification.Action cachedNextAction;

    private final List<QueueItem> queue = new ArrayList<>();
    private int queueIndex = -1;
    private boolean repeatMode = false;
    private boolean shuffleMode = false;

    private boolean hasAudioFocus = false;
    private boolean pausedByTransientFocus = false;
    private boolean isDucked = false;
    private boolean screenIsOff = false;

    private String currentSourceKey = null;
    private String currentTrackId = "";
    private String currentTitle = "Music Gnom";
    private String currentArtist = "Music Gnom";
    private String currentTrackPath = "";
    private String currentTrackUri = "";
    private Player.Listener trackListener;
    private boolean foregroundStarted;
    private boolean playWhenPrepared;
    private volatile String currentArtKey = "";
    private volatile Bitmap currentArtBitmap = null;
    private final java.util.concurrent.ExecutorService artWorker = java.util.concurrent.Executors.newSingleThreadExecutor();
    private long currentDurationMs = 0L;
    private long currentPositionMs = 0L;
    private int[] currentEqBands = new int[EqualizerBands.COUNT];
    private float currentPlaybackSpeed = 1.0f;
    private float targetPlaybackSpeed = 1.0f;
    private long lastSpeedRampUptime = 0L;

    // Плавный fade-in (1с в начале) и fade-out (1с в конце)
    private float currentFadeGain = 1.0f;
    private long resumeMicroFadeStartUptime = 0L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int lastVolDir = 0;
    private long holdStartTime = 0L;
    private long lastVolEventTime = 0L;
    private long lastOppositeEventTime = 0L;
    private int rapidRepeatCount = 0;
    private int volStepsAppliedDuringHold = 0;
    private long lastSkipActionTime = 0L;
    private Runnable pendingSingleStepRunnable = null;

    // Тикер прогресса — работает только пока играет и экран включён
    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            if (!screenIsOff && isUsingNativePlayer && mediaPlayer != null && isPlayingNow) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        currentPositionMs = mediaPlayer.getCurrentPosition();
                        if (currentDurationMs <= 0) currentDurationMs = Math.max(0L, mediaPlayer.getDuration());
                        activePositionMs = currentPositionMs;
                        activeDurationMs = currentDurationMs;
                        if (!screenIsOff) {
                            if (PlaybackEvents.isVisible()) {
                                PlaybackEvents.dispatchProgress(currentPositionMs, currentDurationMs, true);
                            }
                            long now = SystemClock.elapsedRealtime();
                            if (now - lastWidgetRefresh >= 5000L) {
                                lastWidgetRefresh = now;
                                MusicWidgetProvider.refreshProgress(MediaPlaybackService.this);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
                if (PlaybackEvents.isVisible() || MusicWidgetProvider.hasActiveWidgets()) {
                    mainHandler.postDelayed(this, PlaybackEvents.isVisible() ? 450L : 5000L);
                }
            }
        }
    };

    // Энергоэффективный тикер плавного нарастания и затухания (активен ТОЛЬКО в 1-ю и последнюю секунду!)
    private final Runnable fadeTicker = new Runnable() {
        @Override
        public void run() {
            if (!isUsingNativePlayer || mediaPlayer == null || !isPlayingNow) return;
            try {
                if (!mediaPlayer.isPlaying()) return;
                long pos = Math.max(0L, mediaPlayer.getCurrentPosition());
                long dur = mediaPlayer.getDuration();
                if (dur > 0) currentDurationMs = dur;
                currentPositionMs = pos;
                activePositionMs = pos;
                activeDurationMs = currentDurationMs;

                float gain = computeFadeGain(pos, currentDurationMs);
                applyEffectiveNativeVolume(gain);

                // Определяем, когда нужен следующий шаг fade
                long nowUptime = SystemClock.uptimeMillis();
                boolean inMicroFade = resumeMicroFadeStartUptime > 0L
                    && (nowUptime - resumeMicroFadeStartUptime) < RESUME_MICRO_FADE_MS;
                boolean inFadeIn = (currentDurationMs <= 0L || currentDurationMs > 2400L) && pos < FADE_IN_MS + 60L;
                boolean inFadeOut = currentDurationMs > 2400L && (currentDurationMs - pos) <= FADE_OUT_MS + 160L;

                if (inMicroFade || inFadeIn || inFadeOut) {
                    mainHandler.postDelayed(this, 36L);
                } else if (currentDurationMs > 2400L) {
                    // В середине песни полностью спим до момента за 1.15 сек до конца (0% CPU!)
                    long targetWakePos = currentDurationMs - FADE_OUT_MS - 140L;
                    long delay = targetWakePos - pos;
                    if (delay > 36L) {
                        mainHandler.postDelayed(this, delay);
                    } else {
                        mainHandler.postDelayed(this, 36L);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    };

    private float smoothstep(float t) {
        float c = Math.max(0f, Math.min(1f, t));
        return c * c * (3f - 2f * c);
    }

    private float computeFadeGain(long posMs, long durMs) {
        float gain = 1.0f;

        if (durMs <= 0L || durMs > 2400L) {
            if (posMs < FADE_IN_MS) {
                float t = posMs / (float) FADE_IN_MS;
                gain = Math.min(gain, FADE_MIN_GAIN + (1.0f - FADE_MIN_GAIN) * smoothstep(t));
            }
            if (durMs > 2400L) {
                long rem = Math.max(0L, durMs - posMs);
                if (rem <= FADE_OUT_MS) {
                    float t = rem / (float) FADE_OUT_MS;
                    gain = Math.min(gain, FADE_MIN_GAIN + (1.0f - FADE_MIN_GAIN) * smoothstep(t));
                }
            }
        }

        if (resumeMicroFadeStartUptime > 0L) {
            long elapsed = SystemClock.uptimeMillis() - resumeMicroFadeStartUptime;
            if (elapsed < RESUME_MICRO_FADE_MS) {
                float t = elapsed / (float) RESUME_MICRO_FADE_MS;
                float micro = 0.2f + 0.8f * smoothstep(t);
                gain = Math.min(gain, micro);
            } else {
                resumeMicroFadeStartUptime = 0L;
            }
        }

        return Math.max(0.0f, Math.min(1.0f, gain));
    }

    private void applyEffectiveNativeVolume(float fadeGain) {
        currentFadeGain = Math.max(0.0f, Math.min(1.0f, fadeGain));
        float finalVol = currentFadeGain * eqGain * (isDucked ? DUCK_FACTOR : 1.0f);
        if (mediaPlayer != null) {
            try {
                mediaPlayer.setVolume(finalVol);
            } catch (Throwable ignored) {
            }
        }
    }

    // Independent of the track envelope and audio focus. All callbacks run on mainHandler.
    private float eqGain = 1f;
    private float eqStartGain = 1f;
    private long eqRampStart;
    private boolean eqAttaching;
    private boolean eqHoldingSilence;
    private boolean eqMorphing;
    private final float[] eqRenderedBands = new float[EqualizerBands.COUNT];
    private final float[] eqStartBands = new float[EqualizerBands.COUNT];
    private final float[] eqTargetBands = new float[EqualizerBands.COUNT];
    private static final long EQ_ATTACH_DOWN_MS = 85L, EQ_ATTACH_HOLD_MS = 28L, EQ_MORPH_MS = 220L;

    private boolean isEqAttachedToCurrentSession() {
        if (mediaPlayer == null) return false;
        try {
            int sid = mediaPlayer.getAudioSessionId();
            return sid > 0 && attachedEqSessionId == sid && (nativeDynamics != null || nativeEqualizer != null);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void changeEqualizer(int[] bands) {
        if (java.util.Arrays.equals(currentEqBands, bands)) return;
        currentEqBands = bands;
        activeEqBands = bands.clone();
        for (int i = 0; i < EqualizerBands.COUNT; i++) eqTargetBands[i] = bands[i];

        if (!isUsingNativePlayer || !isPlayingNow || mediaPlayer == null) {
            cancelEqFade();
            for (int i = 0; i < EqualizerBands.COUNT; i++) eqRenderedBands[i] = bands[i];
            // The latest settings are applied before start() on prepare/resume.
            return;
        }

        boolean targetHasNonZero = false;
        for (int db : bands) {
            if (db != 0) {
                targetHasNonZero = true;
                break;
            }
        }
        boolean attached = isEqAttachedToCurrentSession();
        if (!attached && !targetHasNonZero) {
            cancelEqFade();
            for (int i = 0; i < EqualizerBands.COUNT; i++) eqRenderedBands[i] = 0f;
            return;
        }

        // If already fading to silence to attach DSP, keep fading with the updated target bands.
        if (eqAttaching) return;

        mainHandler.removeCallbacks(eqFadeStep);
        hasLastAppliedEq = false;
        for (int i = 0; i < EqualizerBands.COUNT; i++) eqStartBands[i] = eqRenderedBands[i];
        eqRampStart = SystemClock.uptimeMillis();
        if (!attached) {
            // Attach DSP once during brief silence so Android AudioFlinger never clicks/pops
            eqAttaching = true;
            eqHoldingSilence = false;
            eqMorphing = false;
            eqStartGain = eqGain;
        } else {
            // DSP already attached: smoothly interpolate the gains with zero click/crackle
            eqAttaching = false;
            eqHoldingSilence = false;
            eqMorphing = true;
        }
        mainHandler.post(eqFadeStep);
    }

    private final Runnable eqFadeStep = new Runnable() {
        @Override public void run() {
            if (!isUsingNativePlayer || !isPlayingNow || mediaPlayer == null) {
                cancelEqFade();
                return;
            }
            long now = SystemClock.uptimeMillis();
            long elapsed = now - eqRampStart;

            if (eqAttaching) {
                if (!eqHoldingSilence) {
                    float t = smoothstep(elapsed / (float) EQ_ATTACH_DOWN_MS);
                    eqGain = eqStartGain * (1f - t);
                    applyEffectiveNativeVolume(currentFadeGain);
                    if (elapsed >= EQ_ATTACH_DOWN_MS) {
                        eqGain = 0f;
                        applyEffectiveNativeVolume(currentFadeGain);
                        for (int i = 0; i < EqualizerBands.COUNT; i++) {
                            eqRenderedBands[i] = 0f;
                            eqStartBands[i] = 0f;
                        }
                        ensureNativeEqualizerAttached();
                        applyRenderedEqualizerGains();
                        eqHoldingSilence = true;
                        eqRampStart = now;
                    }
                } else if (elapsed >= EQ_ATTACH_HOLD_MS) {
                    eqAttaching = false;
                    eqHoldingSilence = false;
                    eqMorphing = true;
                    eqStartGain = 0f;
                    eqRampStart = now;
                }
                mainHandler.postDelayed(this, 14L);
                return;
            }

            if (eqMorphing) {
                float t = smoothstep(elapsed / (float) EQ_MORPH_MS);
                for (int i = 0; i < EqualizerBands.COUNT; i++) {
                    eqRenderedBands[i] = eqStartBands[i] + (eqTargetBands[i] - eqStartBands[i]) * t;
                }
                applyRenderedEqualizerGains();
                if (eqGain < 1f) {
                    eqGain = eqStartGain + (1f - eqStartGain) * t;
                    applyEffectiveNativeVolume(currentFadeGain);
                }
                if (elapsed >= EQ_MORPH_MS) {
                    for (int i = 0; i < EqualizerBands.COUNT; i++) eqRenderedBands[i] = eqTargetBands[i];
                    applyRenderedEqualizerGains();
                    eqGain = 1f;
                    applyEffectiveNativeVolume(currentFadeGain);
                    eqMorphing = false;
                    return;
                }
                mainHandler.postDelayed(this, 16L);
            }
        }
    };

    private void cancelEqFade() {
        mainHandler.removeCallbacks(eqFadeStep);
        eqAttaching = false;
        eqHoldingSilence = false;
        eqMorphing = false;
        eqGain = 1f;
        eqStartGain = 1f;
    }

    private void startFadeScheduler() {
        mainHandler.removeCallbacks(fadeTicker);
        if (isUsingNativePlayer && isPlayingNow) {
            mainHandler.post(fadeTicker);
        }
    }

    private void stopFadeScheduler() {
        cancelEqFade();
        mainHandler.removeCallbacks(fadeTicker);
        resumeMicroFadeStartUptime = 0L;
    }

    private final AudioManager.OnAudioFocusChangeListener focusChangeListener = focusChange -> {
        if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
            hasAudioFocus = true;
            if (isDucked) {
                isDucked = false;
                applyEffectiveNativeVolume(currentFadeGain);
                PlaybackEvents.dispatchRemoteCommand("unduck");
            }
            if (pausedByTransientFocus) {
                pausedByTransientFocus = false;
                if (isUsingNativePlayer && mediaPlayer != null) {
                    resumeNativePlayback();
                } else {
                    PlaybackEvents.dispatchRemoteCommand("play");
                }
            }
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (isPlayingNow) {
                isDucked = true;
                applyEffectiveNativeVolume(currentFadeGain);
                PlaybackEvents.dispatchRemoteCommand("duck");
            }
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (isPlayingNow) {
                pausedByTransientFocus = true;
                pauseNativeInternal(false);
                PlaybackEvents.dispatchRemoteCommand("pause");
            }
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
            hasAudioFocus = false;
            pausedByTransientFocus = false;
            isDucked = false;
            if (isPlayingNow) {
                pauseNativeInternal(true);
                PlaybackEvents.dispatchRemoteCommand("pause");
            }
        }
    };

    private final BroadcastReceiver noisyAndScreenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            String act = intent.getAction();
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(act)) {
                pausedByTransientFocus = false;
                if (isPlayingNow) {
                    pauseNativeInternal(true);
                    PlaybackEvents.dispatchRemoteCommand("pause");
                }
            } else if (Intent.ACTION_SCREEN_OFF.equals(act)) {
                screenIsOff = true;
                stopProgressTicker();
                applyVolumeRoutingMode();
            } else if (Intent.ACTION_SCREEN_ON.equals(act)) {
                screenIsOff = false;
                startProgressTicker();
                applyVolumeRoutingMode();
                if (isUsingNativePlayer && mediaPlayer != null) {
                    try {
                        currentPositionMs = mediaPlayer.getCurrentPosition();
                        activePositionMs = currentPositionMs;
                        PlaybackEvents.dispatchProgress(currentPositionMs, currentDurationMs, isPlayingNow);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        runningInstance = this;
        RoomReverb.level = getSharedPreferences(LibraryStoragePlugin.PREFS_NAME, MODE_PRIVATE)
            .getInt(RoomReverb.PREF, 0);
        MusicWidgetProvider.refreshHasWidgets(this);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            screenIsOff = !pm.isInteractive();
            try {
                transitionWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MusicGnom::TrackTransition");
                transitionWakeLock.setReferenceCounted(false);
            } catch (Throwable ignored) {
            }
        }

        createNotificationChannel();
        initMediaSession();

        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(noisyAndScreenReceiver, filter);
        } catch (Throwable ignored) {
        }
    }

    private void acquireTransitionWakeLock() {
        try {
            if (transitionWakeLock != null && !transitionWakeLock.isHeld()) {
                transitionWakeLock.acquire(5000L);
            }
        } catch (Throwable ignored) {
        }
    }

    private void releaseTransitionWakeLock() {
        try {
            if (transitionWakeLock != null && transitionWakeLock.isHeld()) {
                transitionWakeLock.release();
            }
        } catch (Throwable ignored) {
        }
    }

    private void updateQueueFromJson(String queueJson, int incomingIndex) {
        if (queueJson == null || queueJson.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray(queueJson);
            List<QueueItem> parsed = new ArrayList<>(arr.length());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                QueueItem qi = new QueueItem();
                qi.id = obj.optString("id", "");
                qi.path = obj.optString("path", "");
                qi.contentUri = obj.optString("contentUri", "");
                qi.title = obj.optString("title", "Music Gnom");
                qi.durationMs = obj.optLong("durationMs", 0L);
                if (!qi.id.isEmpty() && (!qi.path.isEmpty() || !qi.contentUri.isEmpty())) {
                    parsed.add(qi);
                }
            }
            queue.clear();
            if (!parsed.isEmpty()) {
                queue.addAll(parsed);
                if (incomingIndex >= 0 && incomingIndex < queue.size()) {
                    queueIndex = incomingIndex;
                } else if (!currentTrackId.isEmpty()) {
                    queueIndex = findQueueIndexById(currentTrackId);
                }
                if (queueIndex < 0 || queueIndex >= queue.size()) {
                    queueIndex = 0;
                }
                activeQueueIndex = queueIndex;
                activeQueueIdsJson = buildQueueIdsJson();
            } else {
                activeQueueIndex = queueIndex = -1;
                activeQueueIdsJson = "[]";
            }
        } catch (Throwable ignored) {
        }
    }

    private int findQueueIndexById(String trackId) {
        if (trackId == null || trackId.isEmpty()) return -1;
        for (int i = 0; i < queue.size(); i++) {
            if (trackId.equals(queue.get(i).id)) return i;
        }
        return -1;
    }

    private String buildQueueIdsJson() {
        JSONArray ids = new JSONArray();
        for (QueueItem qi : queue) {
            ids.put(qi.id);
        }
        return ids.toString();
    }

    private void syncWidgetAndSavedTitle() {
        activeTitle = currentTitle;
        lastWidgetRefresh = SystemClock.elapsedRealtime();
        try {
            getSharedPreferences(LibraryStoragePlugin.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(LibraryStoragePlugin.KEY_LAST_TITLE, currentTitle)
                .putString(KEY_WIDGET_TRACK, currentTrackId)
                .apply();
        } catch (Throwable ignored) {
        }
        MusicWidgetProvider.refreshProgress(this);
    }

    // После выгрузки процесса переключаемся в пределах выбранного плейлиста.
    private static JSONArray savedQueue(JSONObject snap) {
        JSONArray tracks = snap.optJSONArray("tracks");
        JSONArray playlists = snap.optJSONArray("playlists");
        if (tracks == null || playlists == null || snap.isNull("selectedPlaylistId")) return tracks;
        String selected = snap.optString("selectedPlaylistId");
        for (int i = 0; i < playlists.length(); i++) {
            JSONObject playlist = playlists.optJSONObject(i);
            if (playlist == null || !selected.equals(playlist.optString("id"))) continue;
            JSONArray keys = playlist.optJSONArray("trackKeys");
            if (keys == null || keys.length() == 0) break;
            HashMap<String, JSONObject> byKey = new HashMap<>();
            for (int j = 0; j < tracks.length(); j++) {
                JSONObject track = tracks.optJSONObject(j);
                if (track != null) byKey.put(track.optString("importKey", track.optString("id")), track);
            }
            JSONArray ordered = new JSONArray();
            for (int j = 0; j < keys.length(); j++) {
                JSONObject track = byKey.get(keys.optString(j));
                if (track != null) ordered.put(track);
            }
            if (ordered.length() > 0) return ordered;
            break;
        }
        return tracks;
    }

    private void ensureQueueLoadedFromDisk() {
        if (!queue.isEmpty()) return;
        try {
            String json = LibraryStoragePlugin.readSavedLibraryJson(this);
            if (json == null || json.isEmpty()) return;
            JSONObject snap = new JSONObject(json);
            JSONObject settings = snap.optJSONObject("settings");
            if (settings != null) {
                shuffleMode = settings.optBoolean("shuffle", shuffleMode);
                currentEqBands = EqualizerBands.read(settings.optJSONArray("eqBands"));
                activeEqBands = currentEqBands.clone();
                volumeKeyControlsEnabled = settings.optBoolean("volumeKeyControls", volumeKeyControlsEnabled);
            }
            JSONArray savedTracks = savedQueue(snap);
            if (savedTracks == null || savedTracks.length() == 0) return;

            String savedActiveKey = getSharedPreferences(LibraryStoragePlugin.PREFS_NAME, MODE_PRIVATE)
                .getString(KEY_WIDGET_TRACK, "");
            if (savedActiveKey.isEmpty()) savedActiveKey = snap.optString("activeTrackKey", "");
            int foundIdx = 0;

            for (int i = 0; i < savedTracks.length(); i++) {
                JSONObject obj = savedTracks.optJSONObject(i);
                if (obj == null) continue;
                String path = obj.isNull("nativePath") ? "" : obj.optString("nativePath");
                if (!obj.isNull("path")) path = obj.optString("path", path);
                String contentUri = obj.isNull("contentUri") ? "" : obj.optString("contentUri");
                if (path.isEmpty() && contentUri.isEmpty()) continue;

                QueueItem qi = new QueueItem();
                qi.id = obj.optString("id", "t_" + i);
                qi.path = path;
                qi.contentUri = contentUri;
                qi.title = obj.optString("title", "Music Gnom");
                double durSec = obj.optDouble("duration", 0.0);
                qi.durationMs = durSec > 0 ? Math.round(durSec * 1000.0) : obj.optLong("durationMs", 0L);

                String importKey = obj.optString("importKey", qi.id);
                if (!savedActiveKey.isEmpty() && (savedActiveKey.equals(importKey) || savedActiveKey.equals(qi.id))) {
                    foundIdx = queue.size();
                }
                queue.add(qi);
            }

            if (!queue.isEmpty()) {
                queueIndex = Math.max(0, Math.min(queue.size() - 1, foundIdx));
                QueueItem cur = queue.get(queueIndex);
                currentTrackId = cur.id;
                currentTitle = cur.title;
                activeTrackId = cur.id;
                activeTitle = cur.title;
                activeQueueIndex = queueIndex;
                activeQueueIdsJson = buildQueueIdsJson();
            }
        } catch (Throwable ignored) {
        }
    }

    // =========================================================================
    // Автономное управление очередью прямо внутри Android Service (без WebView!)
    // =========================================================================
    private void handleNativeTogglePlayPause() {
        ensureQueueLoadedFromDisk();
        if (!isUsingNativePlayer && queue.isEmpty()) {
            PlaybackEvents.dispatchRemoteCommand("togglePlayPause");
            return;
        }
        if (isPlayingNow) {
            pausedByTransientFocus = false;
            pauseNativeInternal(true);
            applyVolumeRoutingMode();
        } else {
            resumeNativePlayback();
        }
    }

    private void resumeNativePlayback() {
        playWhenPrepared = true;
        if (mediaPlayer != null && currentSourceKey != null) {
            try {
                int state = mediaPlayer.getPlaybackState();
                if (state == Player.STATE_READY || state == Player.STATE_BUFFERING || state == Player.STATE_ENDED) {
                    pausedByTransientFocus = false;
                    isDucked = false;
                    requestAudioFocus();
                    if (state == Player.STATE_ENDED) {
                        mediaPlayer.seekTo(0);
                    }
                    resumeMicroFadeStartUptime = SystemClock.uptimeMillis();
                    applyEffectiveNativeVolume(0.2f);
                    applyNativeEqualizer();
                    mediaPlayer.play();
                    applyNativePlaybackSpeed(false);
                    isUsingNativePlayer = true;
                    isPlayingNow = true;
                    currentPositionMs = mediaPlayer.getCurrentPosition();
                    long dur = mediaPlayer.getDuration();
                    if (dur > 0) currentDurationMs = dur;
                    activePositionMs = currentPositionMs;
                    activeDurationMs = currentDurationMs;
                    updateMediaSessionState();
                    applyVolumeRoutingMode();
                    updateNotification();
                    startProgressTicker();
                    startFadeScheduler();
                    PlaybackEvents.dispatchPlaybackState(true, currentPositionMs, currentDurationMs);
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        if (!queue.isEmpty()) {
            int idx = (queueIndex >= 0 && queueIndex < queue.size()) ? queueIndex : 0;
            playQueueItemAt(idx, 0L);
        } else {
            PlaybackEvents.dispatchRemoteCommand("play");
        }
    }

    private void handleNativeNext(boolean fromCompletion) {
        ensureQueueLoadedFromDisk();
        if (queue.isEmpty()) {
            PlaybackEvents.dispatchRemoteCommand(fromCompletion ? "ended" : "next");
            return;
        }

        acquireTransitionWakeLock();

        if (fromCompletion && repeatMode) {
            int idx = (queueIndex >= 0 && queueIndex < queue.size()) ? queueIndex : 0;
            playQueueItemAt(idx, 0L);
            return;
        }

        if (queue.size() == 1) {
            playQueueItemAt(0, 0L);
            return;
        }

        int currentIdx = (queueIndex >= 0 && queueIndex < queue.size()) ? queueIndex : 0;
        int nextIdx = currentIdx + 1;

        if (nextIdx >= queue.size()) {
            if (shuffleMode) {
                // Новый случайный круг вперёд: текущий трек ставим на 0, остальные перемешиваем впереди него
                QueueItem currentItem = queue.get(currentIdx);
                List<QueueItem> rest = new ArrayList<>();
                for (int i = 0; i < queue.size(); i++) {
                    if (i != currentIdx) rest.add(queue.get(i));
                }
                Collections.shuffle(rest);
                queue.clear();
                queue.add(currentItem);
                queue.addAll(rest);
                activeQueueIdsJson = buildQueueIdsJson();
                nextIdx = 1;
            } else {
                nextIdx = 0;
            }
        }

        playQueueItemAt(nextIdx, 0L);
    }

    private void handleNativePrev() {
        ensureQueueLoadedFromDisk();
        if (queue.isEmpty()) {
            PlaybackEvents.dispatchRemoteCommand("prev");
            return;
        }

        acquireTransitionWakeLock();

        int currentIdx = (queueIndex >= 0 && queueIndex < queue.size()) ? queueIndex : 0;
        int prevIdx;
        if (currentIdx > 0) {
            prevIdx = currentIdx - 1;
        } else if (!shuffleMode && queue.size() > 1) {
            prevIdx = queue.size() - 1;
        } else {
            prevIdx = 0;
        }

        playQueueItemAt(prevIdx, 0L);
    }

    private void playQueueItemAt(int index, long seekMs) {
        if (index < 0 || index >= queue.size()) {
            releaseTransitionWakeLock();
            return;
        }
        queueIndex = index;
        QueueItem item = queue.get(index);
        currentTrackId = item.id;
        currentTitle = (item.title != null && !item.title.isEmpty()) ? item.title : "Music Gnom";
        currentDurationMs = item.durationMs;
        currentPositionMs = seekMs;
        activeTrackId = item.id;
        activeQueueIndex = index;
        activePositionMs = seekMs;
        activeDurationMs = item.durationMs;

        PlaybackEvents.dispatchTrackChanged(item.id, index, true, activeQueueIdsJson);
        playNativeTrack(item.id, item.path, item.contentUri, seekMs);
    }

    static void resumeProgress() {
        MediaPlaybackService service = runningInstance;
        if (service != null) {
            service.mainHandler.post(() -> {
                service.screenIsOff = false;
                if (service.isUsingNativePlayer && service.mediaPlayer != null) {
                    try {
                        service.currentPositionMs = service.mediaPlayer.getCurrentPosition();
                        long dur = service.mediaPlayer.getDuration();
                        if (dur > 0) service.currentDurationMs = dur;
                        activePositionMs = service.currentPositionMs;
                        activeDurationMs = service.currentDurationMs;
                    } catch (Throwable ignored) {
                    }
                }
                PlaybackEvents.dispatchPlaybackState(isPlayingNow, activePositionMs, activeDurationMs);
                service.startProgressTicker();
            });
        }
    }

    private void startProgressTicker() {
        mainHandler.removeCallbacks(progressTicker);
        if (!screenIsOff && isUsingNativePlayer && isPlayingNow) {
            mainHandler.postDelayed(progressTicker, 250L);
        }
    }

    private void stopProgressTicker() {
        mainHandler.removeCallbacks(progressTicker);
    }

    private static float clampPlaybackSpeedStatic(float raw) {
        if (Float.isNaN(raw) || Float.isInfinite(raw)) return 1.0f;
        return Math.max(0.5f, Math.min(1.5f, raw));
    }

    private float clampPlaybackSpeed(float raw) {
        return clampPlaybackSpeedStatic(raw);
    }

    private final Runnable speedRampTicker = new Runnable() {
        @Override
        public void run() {
            if (mediaPlayer == null || !isPlayingNow) {
                currentPlaybackSpeed = targetPlaybackSpeed;
                lastSpeedRampUptime = 0L;
                return;
            }
            long now = SystemClock.uptimeMillis();
            long dt = lastSpeedRampUptime > 0L
                ? Math.min(48L, Math.max(8L, now - lastSpeedRampUptime))
                : 22L;
            lastSpeedRampUptime = now;

            float diff = targetPlaybackSpeed - currentPlaybackSpeed;
            if (Math.abs(diff) <= 0.0018f) {
                currentPlaybackSpeed = targetPlaybackSpeed;
                lastSpeedRampUptime = 0L;
                applyNativePlaybackSpeed(true);
                updateMediaSessionState();
                return;
            }

            float alpha = 1.0f - (float) Math.exp(-dt / 68.0);
            float step = diff * alpha;
            if (Math.abs(step) > 0.025f) {
                step = Math.signum(step) * 0.025f;
            }
            currentPlaybackSpeed = clampPlaybackSpeed(currentPlaybackSpeed + step);
            applyNativePlaybackSpeed(true);
            mainHandler.postDelayed(this, 22L);
        }
    };

    private void stopSpeedRamp() {
        mainHandler.removeCallbacks(speedRampTicker);
        lastSpeedRampUptime = 0L;
    }

    private void setTargetPlaybackSpeedSmooth(float speed) {
        float clamped = clampPlaybackSpeed(speed);
        targetPlaybackSpeed = clamped;
        activePlaybackSpeed = clamped;

        if (mediaPlayer == null || !isPlayingNow) {
            stopSpeedRamp();
            currentPlaybackSpeed = clamped;
            return;
        }

        if (Math.abs(targetPlaybackSpeed - currentPlaybackSpeed) <= 0.0018f) {
            stopSpeedRamp();
            currentPlaybackSpeed = clamped;
            applyNativePlaybackSpeed(true);
            updateMediaSessionState();
            return;
        }

        if (lastSpeedRampUptime == 0L) {
            lastSpeedRampUptime = SystemClock.uptimeMillis();
            mainHandler.removeCallbacks(speedRampTicker);
            mainHandler.post(speedRampTicker);
        }
    }

    public static boolean setSpeedDirect(float rawSpeed) {
        float clamped = clampPlaybackSpeedStatic(rawSpeed);
        activePlaybackSpeed = clamped;
        MediaPlaybackService inst = runningInstance;
        if (inst == null) return false;
        inst.mainHandler.post(() -> inst.setTargetPlaybackSpeedSmooth(clamped));
        return true;
    }

    private void applyNativePlaybackSpeed(boolean onlyIfPlaying) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || mediaPlayer == null) return;
        try {
            boolean currentlyPlaying = mediaPlayer.isPlaying();
            if (onlyIfPlaying && !currentlyPlaying) return;
            mediaPlayer.setPlaybackParameters(new PlaybackParameters(currentPlaybackSpeed, currentPlaybackSpeed));
            if (!currentlyPlaying && mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
            }
        } catch (Throwable ignored) {
        }
    }

    private void releaseNativeEqualizer() {
        if (nativeDynamics != null) {
            try {
                nativeDynamics.setEnabled(false);
                nativeDynamics.release();
            } catch (Throwable ignored) {
            }
            nativeDynamics = null;
        }
        if (nativeEqualizer != null) {
            try {
                nativeEqualizer.setEnabled(false);
                nativeEqualizer.release();
            } catch (Throwable ignored) {
            }
            nativeEqualizer = null;
        }
        attachedEqSessionId = 0;
        hasLastAppliedEq = false;
    }

    // Линейная интерполяция в логарифмической шкале частот (60, 230, 910, 3600, 14000 Гц)
    private static final float[] EQ_UPPER_CUTOFFS = { 42f, 120f, 460f, 1800f, 7200f, 16000f, 20000f };

    private void ensureNativeEqualizerAttached() {
        if (mediaPlayer == null) return;
        int sessionId;
        try {
            sessionId = mediaPlayer.getAudioSessionId();
        } catch (Throwable ignored) {
            return;
        }
        if (sessionId <= 0) return;

        if (attachedEqSessionId != 0 && attachedEqSessionId != sessionId) {
            releaseNativeEqualizer();
        }
        if (attachedEqSessionId == sessionId && (nativeDynamics != null || nativeEqualizer != null)) {
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    1,
                    true,
                    EqualizerBands.COUNT,
                    false,
                    0,
                    false,
                    0,
                    true
                ).build();
                nativeDynamics = new DynamicsProcessing(100, sessionId, cfg);
                attachedEqSessionId = sessionId;

                DynamicsProcessing.Eq preEq = new DynamicsProcessing.Eq(true, true, EqualizerBands.COUNT);
                for (int i = 0; i < EqualizerBands.COUNT; i++) {
                    DynamicsProcessing.EqBand band = preEq.getBand(i);
                    band.setEnabled(true);
                    band.setCutoffFrequency(EQ_UPPER_CUTOFFS[i]);
                    band.setGain(0f);
                }
                nativeDynamics.setPreEqAllChannelsTo(preEq);

                DynamicsProcessing.Limiter limiter = new DynamicsProcessing.Limiter(
                    true,
                    true,
                    0,
                    2.0f,
                    60.0f,
                    4.0f,
                    -1.0f,
                    0.0f
                );
                nativeDynamics.setLimiterAllChannelsTo(limiter);
                nativeDynamics.setEnabled(true);

                if (nativeEqualizer != null) {
                    try { nativeEqualizer.setEnabled(false); } catch (Throwable ignored) {}
                }
                return;
            } catch (Throwable ignored) {
                if (nativeDynamics != null) {
                    try { nativeDynamics.release(); } catch (Throwable ignored2) {}
                    nativeDynamics = null;
                }
            }
        }

        try {
            nativeEqualizer = new Equalizer(100, sessionId);
            attachedEqSessionId = sessionId;
            nativeEqualizer.setEnabled(true);
        } catch (Throwable ignored) {
        }
    }

    private void applyRenderedEqualizerGains() {
        float headroom = EqualizerBands.headroom(eqRenderedBands);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && nativeDynamics != null) {
            try {
                for (int i = 0; i < EqualizerBands.COUNT; i++) {
                    DynamicsProcessing.EqBand band = new DynamicsProcessing.EqBand(true, EQ_UPPER_CUTOFFS[i], eqRenderedBands[i] - headroom);
                    nativeDynamics.setPreEqBandAllChannelsTo(i, band);
                }
                return;
            } catch (Throwable ignored) {
            }
        }

        if (nativeEqualizer != null) {
            try {
                int[] rounded = new int[EqualizerBands.COUNT];
                for (int i = 0; i < EqualizerBands.COUNT; i++) rounded[i] = Math.round(eqRenderedBands[i]);
                short numBands = nativeEqualizer.getNumberOfBands();
                short[] range = nativeEqualizer.getBandLevelRange();
                short minLevel = range[0];
                short maxLevel = range[1];
                for (short i = 0; i < numBands; i++) {
                    float centerHz = nativeEqualizer.getCenterFreq(i) / 1000.0f;
                    float interpDb = EqualizerBands.interpolate(centerHz, rounded) - headroom;
                    float scaledMb = (interpDb >= 0f)
                        ? (interpDb / 12.0f) * maxLevel
                        : (interpDb / 12.0f) * Math.abs(minLevel);
                    short clamped = (short) Math.max(minLevel, Math.min(maxLevel, Math.round(scaledMb)));
                    nativeEqualizer.setBandLevel(i, clamped);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void applyNativeEqualizer() {
        if (mediaPlayer == null) return;
        boolean hasNonZero = false;
        for (int i = 0; i < EqualizerBands.COUNT; i++) {
            eqRenderedBands[i] = currentEqBands[i];
            eqTargetBands[i] = currentEqBands[i];
            if (currentEqBands[i] != 0) hasNonZero = true;
        }
        if (!hasNonZero && !isEqAttachedToCurrentSession()) {
            return;
        }
        ensureNativeEqualizerAttached();
        if (isEqAttachedToCurrentSession()
            && hasLastAppliedEq
            && lastAppliedEqSessionId == attachedEqSessionId
            && java.util.Arrays.equals(lastAppliedEqBands, currentEqBands)) {
            return;
        }
        applyRenderedEqualizerGains();
        if (isEqAttachedToCurrentSession()) {
            lastAppliedEqSessionId = attachedEqSessionId;
            System.arraycopy(currentEqBands, 0, lastAppliedEqBands, 0, EqualizerBands.COUNT);
            hasLastAppliedEq = true;
        }
    }

    static final String LISTENS = "track_listens";
    private static final String TIME_PREFS = "listening_time";
    private static final String TOTAL_MS = "total_ms";
    private String listenTrackId = "";
    private final ListenTimer listenTimer = new ListenTimer();
    // Called on the main thread, like the player callbacks. Reading does not write to disk.
    static long listeningMillis(Context context) {
        long saved = context.getSharedPreferences(TIME_PREFS, MODE_PRIVATE).getLong(TOTAL_MS, 0);
        MediaPlaybackService service = runningInstance;
        return saved + (service == null ? 0 : service.listenTimer.unsavedMillis(SystemClock.elapsedRealtime()));
    }

    static long pendingListeningMillis() {
        MediaPlaybackService service = runningInstance;
        return service == null ? 0 : service.listenTimer.unsavedMillis(SystemClock.elapsedRealtime());
    }

    private void finishListen() {
        updateListen(false);
        listenTimer.reset();
        listenTrackId = "";
    }

    private final Runnable listenCheck = () -> {
        if (mediaPlayer != null) updateListen(mediaPlayer.isPlaying());
    };

    private void updateListen(boolean playing) {
        mainHandler.removeCallbacks(listenCheck);
        if (listenTrackId == null || listenTrackId.isEmpty()) return;
        long remaining = listenTimer.update(playing, SystemClock.elapsedRealtime());
        long delta = listenTimer.takeElapsedMillis();
        if (delta > 0) {
            ListeningHistory.record(this, listenTrackId, delta, remaining == 0);
            android.content.SharedPreferences time = getSharedPreferences(TIME_PREFS, MODE_PRIVATE);
            time.edit().putLong(TOTAL_MS, time.getLong(TOTAL_MS, 0) + delta).apply();
        }
        if (playing) mainHandler.postDelayed(listenCheck, remaining > 0 ? remaining : 60_000L);
        if (remaining == 0) {
            android.content.SharedPreferences counts = getSharedPreferences(LISTENS, MODE_PRIVATE);
            counts.edit().putInt(listenTrackId, counts.getInt(listenTrackId, 0) + 1).apply();
            PlaybackEvents.dispatchRemoteCommand("listens");
        }
    }

    private void releaseMediaPlayer() {
        finishListen();
        stopProgressTicker();
        stopFadeScheduler();
        stopSpeedRamp();
        releaseNativeEqualizer();
        if (mediaPlayer != null) {
            if (trackListener != null) mediaPlayer.removeListener(trackListener);
            trackListener = null;
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
            } catch (Throwable ignored) {
            }
            try {
                mediaPlayer.release();
            } catch (Throwable ignored) {
            }
            mediaPlayer = null;
        }
        currentSourceKey = null;
        isUsingNativePlayer = false;
    }

    private void handleNativeError() {
        releaseMediaPlayer();
        releaseTransitionWakeLock();
        isPlayingNow = false;
        updateMediaSessionState();
        updateNotification();
        PlaybackEvents.dispatchRemoteCommand("nativeError");
    }

    private void playNativeTrack(String trackId, String path, String contentUri, long seekMs) {
        finishListen();
        listenTrackId = trackId;
        String sourceKey = (contentUri != null && !contentUri.isEmpty()) ? contentUri : path;
        if (sourceKey == null || sourceKey.isEmpty()) {
            handleNativeError();
            return;
        }

        if (trackId != null && !trackId.isEmpty()) {
            currentTrackId = trackId;
            activeTrackId = trackId;
            int found = queueIndex >= 0 && queueIndex < queue.size() && trackId.equals(queue.get(queueIndex).id)
                ? queueIndex : findQueueIndexById(trackId);
            if (found >= 0) {
                queueIndex = found;
                activeQueueIndex = found;
            }
        }

        pausedByTransientFocus = false;
        isDucked = false;
        requestAudioFocus();
        acquireTransitionWakeLock();

        try {
            playWhenPrepared = true;
            if (mediaPlayer != null && sourceKey.equals(currentSourceKey) && mediaPlayer.getPlaybackState() == Player.STATE_READY) {
                cancelEqFade();
                long targetSeek = Math.max(0L, seekMs);
                mediaPlayer.seekTo((int) targetSeek);
                if (targetSeek < FADE_IN_MS) {
                    applyEffectiveNativeVolume(computeFadeGain(targetSeek, currentDurationMs));
                } else {
                    resumeMicroFadeStartUptime = SystemClock.uptimeMillis();
                    applyEffectiveNativeVolume(0.2f);
                }
                applyNativeEqualizer();
                mediaPlayer.play();
                updateListen(mediaPlayer.isPlaying());
                applyNativePlaybackSpeed(false);
                isUsingNativePlayer = true;
                isPlayingNow = true;
                currentPositionMs = mediaPlayer.getCurrentPosition();
                long dur = mediaPlayer.getDuration();
                if (dur > 0) currentDurationMs = dur;
                activePositionMs = currentPositionMs;
                activeDurationMs = currentDurationMs;
                updateMediaSessionState();
                applyVolumeRoutingMode();
                updateNotification();
                startProgressTicker();
                startFadeScheduler();
                releaseTransitionWakeLock();
                PlaybackEvents.dispatchPlaybackState(true, currentPositionMs, currentDurationMs);
                return;
            }

            // Keep the playback thread and audio session alive between swipes.
            stopProgressTicker();
            stopFadeScheduler();
            stopSpeedRamp();
            if (mediaPlayer == null) {
                mediaPlayer = buildExoPlayerWithSpectrum();
                mediaPlayer.setWakeMode(androidx.media3.common.C.WAKE_MODE_LOCAL);
                mediaPlayer.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC).build(), false);
            } else {
                if (trackListener != null) mediaPlayer.removeListener(trackListener);
                mediaPlayer.pause();
            }
            currentTrackPath = path != null ? path : "";
            currentTrackUri = contentUri != null ? contentUri : "";
            loadLockscreenArtworkAsync(activeTrackId, currentTitle, currentTrackPath, currentTrackUri);

            ExoPlayer preparedPlayer = mediaPlayer;
            currentSourceKey = sourceKey;
            Uri source = contentUri != null && !contentUri.isEmpty() ? Uri.parse(contentUri)
                : Uri.fromFile(new java.io.File(path));
            preparedPlayer.setMediaItem(MediaItem.fromUri(source));
            trackListener = new Player.Listener() {
                boolean ready;
                @Override public void onIsPlayingChanged(boolean playing) {
                    if (this != trackListener) return;
                    updateListen(playing);
                    // A seek can buffer after the first fade tick. Resume the envelope when
                    // audio actually flows again, otherwise the player can stay at the start gain.
                    if (playing) startFadeScheduler();
                }
                @Override public void onAudioSessionIdChanged(int session) {
                    if (this == trackListener && ready) applyNativeEqualizer();
                }
                @Override public void onPlaybackStateChanged(int state) {
                    if (this != trackListener) return;
                    if (state == Player.STATE_ENDED) {
                        stopProgressTicker();
                        stopFadeScheduler();
                        isPlayingNow = false;
                        handleNativeNext(true);
                        return;
                    }
                    if (state != Player.STATE_READY || ready) return;
                    ready = true;
                    try {
                    long dur = preparedPlayer.getDuration();
                    if (dur > 0) currentDurationMs = dur;
                    long startPos = (seekMs > 0 && (currentDurationMs <= 0 || seekMs < currentDurationMs)) ? seekMs : 0L;
                    if (startPos > 0) {
                        preparedPlayer.seekTo((int) startPos);
                    }
                    // Сразу выставляем мягкую стартовую громкость ДО start(), чтобы не было резкого хлопка
                    float initGain = (startPos < FADE_IN_MS && (currentDurationMs <= 0 || currentDurationMs > 2400L))
                        ? FADE_MIN_GAIN
                        : 1.0f;
                    applyEffectiveNativeVolume(initGain);

                    applyNativeEqualizer();
                    if (!playWhenPrepared) {
                        releaseTransitionWakeLock();
                        return;
                    }
                    preparedPlayer.play();
                    applyNativePlaybackSpeed(false);
                    isUsingNativePlayer = true;
                    isPlayingNow = true;
                    currentPositionMs = preparedPlayer.getCurrentPosition();
                    activePositionMs = currentPositionMs;
                    activeDurationMs = currentDurationMs;
                    updateMediaSessionState();
                    applyVolumeRoutingMode();
                    updateNotification();
                    startProgressTicker();
                    startFadeScheduler();
                    releaseTransitionWakeLock();
                    PlaybackEvents.dispatchPlaybackState(true, currentPositionMs, currentDurationMs);
                    } catch (Throwable t) { handleNativeError(); }
                }
                @Override public void onPlayerError(PlaybackException error) {
                    if (this == trackListener) handleNativeError();
                }
            };
            preparedPlayer.addListener(trackListener);
            isUsingNativePlayer = true;
            preparedPlayer.prepare();
        } catch (Throwable t) {
            handleNativeError();
        }
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private ExoPlayer buildExoPlayerWithSpectrum() {
        try {
            androidx.media3.exoplayer.DefaultRenderersFactory factory = new androidx.media3.exoplayer.DefaultRenderersFactory(this) {
                @Override
                protected androidx.media3.exoplayer.audio.AudioSink buildAudioSink(
                    Context context,
                    boolean enableFloatOutput,
                    boolean enableAudioTrackPlaybackParams
                ) {
                    return new androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessors(new androidx.media3.common.audio.AudioProcessor[] { new SpectrumAudioProcessor() })
                        .build();
                }
            };
            return new ExoPlayer.Builder(this, factory).build();
        } catch (Throwable error) {
            android.util.Log.w("MediaPlaybackService", "Spectrum AudioSink fallback to default ExoPlayer", error);
            return new ExoPlayer.Builder(this).build();
        }
    }

    static void refreshArtwork(String id) {
        MediaPlaybackService service = runningInstance;
        if (service != null && id.equals(service.currentTrackId)) {
            service.currentArtKey = "";
            service.loadLockscreenArtworkAsync(id, service.currentTitle, service.currentTrackPath, service.currentTrackUri);
        }
    }

    private void loadLockscreenArtworkAsync(String trackId, String title, String path, String contentUri) {
        final String key = (trackId != null ? trackId : "") + "|" + (title != null ? title : "");
        if (key.equals(currentArtKey) && currentArtBitmap != null) return;
        currentArtKey = key;
        currentArtBitmap = null;
        if (artWorker.isShutdown()) return;
        try {
            artWorker.execute(() -> {
                if (!key.equals(currentArtKey)) return;
                Bitmap bmp = null;
                try {
                    // 1. Check custom cover or baked disk cache saved by CoverArtPlugin
                    boolean allowBaked = getSharedPreferences(LibraryStoragePlugin.PREFS_NAME, MODE_PRIVATE)
                        .getBoolean(CoverArtPlugin.KEY_BAKE_COVERS, true);
                    java.io.File coverFile = CoverArtPlugin.existingCoverFile(getFilesDir(), trackId, title, allowBaked);
                    if (coverFile != null && coverFile.isFile()) {
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inJustDecodeBounds = true;
                        BitmapFactory.decodeFile(coverFile.getAbsolutePath(), opts);
                        if (opts.outWidth > 0 && opts.outHeight > 0) {
                            opts.inSampleSize = 1;
                            while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 512 && opts.inSampleSize < 64) {
                                opts.inSampleSize *= 2;
                            }
                            opts.inJustDecodeBounds = false;
                            bmp = BitmapFactory.decodeFile(coverFile.getAbsolutePath(), opts);
                        }
                    }
                    // 2. Fallback to embedded picture inside audio file
                    if (bmp == null && ((path != null && !path.isEmpty()) || (contentUri != null && !contentUri.isEmpty()))) {
                        android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
                        try {
                            if (contentUri != null && !contentUri.isEmpty()) mmr.setDataSource(this, Uri.parse(contentUri));
                            else mmr.setDataSource(path);
                            byte[] pic = mmr.getEmbeddedPicture();
                            if (pic != null && pic.length > 0) {
                                BitmapFactory.Options opts = new BitmapFactory.Options();
                                opts.inJustDecodeBounds = true;
                                BitmapFactory.decodeByteArray(pic, 0, pic.length, opts);
                                if (opts.outWidth > 0 && opts.outHeight > 0) {
                                    opts.inSampleSize = 1;
                                    while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 512 && opts.inSampleSize < 64) {
                                        opts.inSampleSize *= 2;
                                    }
                                    opts.inJustDecodeBounds = false;
                                    bmp = BitmapFactory.decodeByteArray(pic, 0, pic.length, opts);
                                    if (bmp != null && CoverArtPlugin.isPlaceholder(bmp)) {
                                        bmp.recycle();
                                        bmp = null;
                                    }
                                }
                            }
                        } finally {
                            try { mmr.release(); } catch (Throwable ignored) {}
                        }
                    }
                } catch (Throwable ignored) {
                }
                if (key.equals(currentArtKey)) {
                    Bitmap decoded = bmp;
                    Integer coverColor = WidgetTheme.sample(this, decoded);
                    mainHandler.post(() -> {
                        if (key.equals(currentArtKey) && !artWorker.isShutdown()) {
                            currentArtBitmap = decoded;
                            if (trackId != null && trackId.equals(activeTrackId) && coverColor != null) {
                                WidgetTheme.publish(this, trackId, coverColor);
                            }
                            updateMediaSessionState();
                            postNotification();
                        }
                    });
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private void pauseNativeInternal(boolean abandonFocus) {
        playWhenPrepared = false;
        stopProgressTicker();
        stopFadeScheduler();
        stopSpeedRamp();
        SpectrumAudioProcessor.clear();
        currentPlaybackSpeed = targetPlaybackSpeed;
        isPlayingNow = false;
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) {
                    currentPositionMs = mediaPlayer.getCurrentPosition();
                    activePositionMs = currentPositionMs;
                }
                mediaPlayer.pause();
            } catch (Throwable ignored) {
            }
        }
        if (abandonFocus) {
            abandonAudioFocus();
        }
        updateMediaSessionState();
        updateNotification();
        PlaybackEvents.dispatchPlaybackState(false, currentPositionMs, currentDurationMs);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "Воспроизведение Music Gnom",
                NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Фоновое воспроизведение и управление музыкой");
            channel.setShowBadge(false);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(channel);
            }
        }
    }

    private void initMediaSession() {
        mediaSession = new MediaSession(this, "MusicGnomSession");
        mediaSession.setFlags(
            MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
        );
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                if (!isPlayingNow) handleNativeTogglePlayPause();
            }

            @Override
            public void onPause() {
                if (isPlayingNow) handleNativeTogglePlayPause();
            }

            @Override
            public void onSkipToNext() {
                handleNativeNext(false);
            }

            @Override
            public void onSkipToPrevious() {
                handleNativePrev();
            }

            @Override
            public void onSeekTo(long pos) {
                if (mediaPlayer != null && isUsingNativePlayer) {
                    long target = Math.max(0L, pos);
                    try {
                        mediaPlayer.seekTo(target);
                        currentPositionMs = target;
                        activePositionMs = target;
                        updateMediaSessionState();
                        PlaybackEvents.dispatchProgress(currentPositionMs, currentDurationMs, isPlayingNow);
                    } catch (Throwable ignored) {}
                }
            }

            @Override
            public boolean onMediaButtonEvent(Intent mediaButtonIntent) {
                if (mediaButtonIntent != null) {
                    KeyEvent ke = mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                    if (ke != null && ke.getAction() == KeyEvent.ACTION_DOWN) {
                        int code = ke.getKeyCode();
                        if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_HEADSETHOOK) {
                            handleNativeTogglePlayPause();
                            return true;
                        } else if (code == KeyEvent.KEYCODE_MEDIA_PLAY) {
                            if (!isPlayingNow) handleNativeTogglePlayPause();
                            return true;
                        } else if (code == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                            if (isPlayingNow) handleNativeTogglePlayPause();
                            return true;
                        } else if (code == KeyEvent.KEYCODE_MEDIA_NEXT) {
                            handleNativeNext(false);
                            return true;
                        } else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
                            handleNativePrev();
                            return true;
                        }
                    }
                }
                return super.onMediaButtonEvent(mediaButtonIntent);
            }
        });
        mediaSession.setActive(true);
    }

    private void applyVolumeRoutingMode() {
        if (mediaSession == null || audioManager == null) return;
        try {
            if (screenIsOff && volumeKeyControlsEnabled && isPlayingNow) {
                int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                VolumeProvider provider = new VolumeProvider(VolumeProvider.VOLUME_CONTROL_RELATIVE, max, cur) {
                    @Override
                    public void onAdjustVolume(int direction) {
                        if (direction == 0) return;
                        mainHandler.post(() -> handleScreenOffVolumeAdjust(direction));
                    }
                };
                mediaSession.setPlaybackToRemote(provider);
            } else {
                AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();
                mediaSession.setPlaybackToLocal(attrs);
            }
        } catch (Throwable ignored) {
        }
    }

    private void handleScreenOffVolumeAdjust(int direction) {
        long now = SystemClock.uptimeMillis();

        // После недавнего переключения трека игнорируем хвост от удержания кнопки
        if (now - lastSkipActionTime < 950L) {
            cancelPendingSingleVolumeStep();
            return;
        }

        // Одновременное нажатие обеих кнопок громкости (+1 и -1 в окне 280 мс) -> Пауза / Плей
        if (lastVolDir != 0 && direction == -lastVolDir && (now - lastVolEventTime) <= 280L) {
            cancelPendingSingleVolumeStep();
            rapidRepeatCount = 0;
            volStepsAppliedDuringHold = 0;
            lastVolDir = 0;
            lastOppositeEventTime = now;
            lastSkipActionTime = now;
            handleNativeTogglePlayPause();
            return;
        }

        // Короткая пауза после комбо, чтобы отпускание второй кнопки не сработало отдельно
        if (now - lastOppositeEventTime < 420L) {
            return;
        }

        long dt = now - lastVolEventTime;
        if (direction == lastVolDir && dt <= 620L) {
            // При настоящем удержании Android шлёт быстрые автоповторы с интервалом ~50-160 мс
            if (dt <= 190L) {
                rapidRepeatCount++;
            } else {
                // Обычные повторные нажатия пальцем (200-600 мс) — НЕ считаем за удержание
                rapidRepeatCount = 0;
            }
        } else {
            holdStartTime = now;
            rapidRepeatCount = 0;
            volStepsAppliedDuringHold = 0;
        }

        lastVolDir = direction;
        lastVolEventTime = now;

        // Переключаем трек ТОЛЬКО при уверенном удержании (~0.75-0.85 сек с потоком автоповторов)
        if (rapidRepeatCount >= 4 && (now - holdStartTime) >= 750L) {
            cancelPendingSingleVolumeStep();
            // Если первый шаг успел чуть сдвинуть громкость до распознавания удержания — возвращаем её обратно
            if (volStepsAppliedDuringHold == 1) {
                adjustSystemMusicVolume(-direction);
            }
            rapidRepeatCount = 0;
            volStepsAppliedDuringHold = 0;
            lastVolDir = 0;
            lastSkipActionTime = now;
            if (direction > 0) {
                handleNativeNext(false);
            } else {
                handleNativePrev();
            }
            return;
        }

        // Одиночное нажатие (или серия обычных нажатий для регулировки громкости)
        // Если уже идёт быстрый автоповтор удержания — громкость больше не трогаем
        if (rapidRepeatCount >= 1) {
            cancelPendingSingleVolumeStep();
            return;
        }

        cancelPendingSingleVolumeStep();
        final int stepDir = direction;
        pendingSingleStepRunnable = () -> {
            pendingSingleStepRunnable = null;
            volStepsAppliedDuringHold++;
            adjustSystemMusicVolume(stepDir);
        };
        mainHandler.postDelayed(pendingSingleStepRunnable, 200L);
    }

    private void cancelPendingSingleVolumeStep() {
        if (pendingSingleStepRunnable != null) {
            mainHandler.removeCallbacks(pendingSingleStepRunnable);
            pendingSingleStepRunnable = null;
        }
    }

    private void adjustSystemMusicVolume(int direction) {
        if (audioManager == null) return;
        try {
            int adj = direction > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, adj, 0);
        } catch (Throwable ignored) {
        }
    }

    private void requestAudioFocus() {
        if (audioManager == null || hasAudioFocus) return;
        try {
            int result;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();
                audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setWillPauseWhenDucked(false)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build();
                result = audioManager.requestAudioFocus(audioFocusRequest);
            } else {
                result = audioManager.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                );
            }
            hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
        } catch (Throwable ignored) {
        }
    }

    private void abandonAudioFocus() {
        if (audioManager == null || !hasAudioFocus) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            } else {
                audioManager.abandonAudioFocus(focusChangeListener);
            }
        } catch (Throwable ignored) {
        }
        hasAudioFocus = false;
    }

    private void updateMediaSessionState() {
        if (mediaSession == null) return;
        try {
            String displayTitle = currentTitle != null ? currentTitle : "Music Gnom";
            String displayArtist = currentArtist != null ? currentArtist : "Music Gnom";
            int dash = displayTitle.indexOf(" - ");
            if (dash > 0 && dash + 3 < displayTitle.length()) {
                displayArtist = displayTitle.substring(0, dash).trim();
                displayTitle = displayTitle.substring(dash + 3).trim();
            }
            MediaMetadata.Builder meta = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, displayTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, displayArtist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, currentDurationMs);
            Bitmap art = currentArtBitmap;
            if (art != null && !art.isRecycled()) {
                meta.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
                meta.putBitmap(MediaMetadata.METADATA_KEY_ART, art);
            }
            mediaSession.setMetadata(meta.build());

            long actions = PlaybackState.ACTION_PLAY
                | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO;

            PlaybackState state = new PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    isPlayingNow ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                    currentPositionMs,
                    isPlayingNow ? currentPlaybackSpeed : 0.0f
                )
                .build();
            mediaSession.setPlaybackState(state);
            mediaSession.setActive(true);
        } catch (Throwable ignored) {
        }
    }

    private PendingIntent makeServiceActionIntent(String action, int reqCode) {
        Intent i = new Intent(this, MediaPlaybackService.class);
        i.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getService(this, reqCode, i, flags);
    }

    private void ensureNotificationActionsCached() {
        if (cachedContentPi == null) {
            Intent openIntent = new Intent(this, MainActivity.class);
            openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int contentFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                contentFlags |= PendingIntent.FLAG_IMMUTABLE;
            }
            cachedContentPi = PendingIntent.getActivity(this, 0, openIntent, contentFlags);
        }
        if (cachedPrevAction == null) {
            cachedPrevAction = new Notification.Action.Builder(
                android.R.drawable.ic_media_previous, "Назад", makeServiceActionIntent(ACTION_PREV, 1)
            ).build();
        }
        if (cachedPauseAction == null) {
            cachedPauseAction = new Notification.Action.Builder(
                android.R.drawable.ic_media_pause, "Пауза", makeServiceActionIntent(ACTION_PLAY_PAUSE, 2)
            ).build();
        }
        if (cachedPlayAction == null) {
            cachedPlayAction = new Notification.Action.Builder(
                android.R.drawable.ic_media_play, "Играть", makeServiceActionIntent(ACTION_PLAY_PAUSE, 2)
            ).build();
        }
        if (cachedNextAction == null) {
            cachedNextAction = new Notification.Action.Builder(
                android.R.drawable.ic_media_next, "Далее", makeServiceActionIntent(ACTION_NEXT, 3)
            ).build();
        }
    }

    private Notification buildNotification() {
        ensureNotificationActionsCached();

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? new Notification.Builder(this, CHANNEL_ID)
            : new Notification.Builder(this);

        int smallIcon = R.drawable.ic_stat_gnom;

        String notifTitle = currentTitle != null ? currentTitle : "Music Gnom";
        String notifSub = isPlayingNow ? "Воспроизведение" : "На паузе";
        int dashIdx = notifTitle.indexOf(" - ");
        if (dashIdx > 0 && dashIdx + 3 < notifTitle.length()) {
            notifSub = notifTitle.substring(0, dashIdx).trim();
            notifTitle = notifTitle.substring(dashIdx + 3).trim();
        }

        builder.setSmallIcon(smallIcon)
            .setContentTitle(notifTitle)
            .setContentText(notifSub)
            .setContentIntent(cachedContentPi)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOngoing(isPlayingNow)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(cachedPrevAction)
            .addAction(isPlayingNow ? cachedPauseAction : cachedPlayAction)
            .addAction(cachedNextAction);

        Bitmap largeIcon = currentArtBitmap;
        if (largeIcon != null && !largeIcon.isRecycled()) {
            builder.setLargeIcon(largeIcon);
        }

        if (mediaSession != null) {
            builder.setStyle(
                new Notification.MediaStyle()
                    .setMediaSession(mediaSession.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2)
            );
        }

        return builder.build();
    }

    private void startInForegroundCompat(Notification notification) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
            foregroundStarted = true;
            isForegroundActive = true;
        } catch (Throwable ignored) {
            try {
                startForeground(NOTIFICATION_ID, notification);
                foregroundStarted = true;
                isForegroundActive = true;
            } catch (Throwable ignored2) {
            }
        }
    }

    /**
     * Zero-IPC fast path for in-app commands (track swipes while playing, seek, speed, EQ, queue sync).
     * Falls back to false on cold/paused start so startForegroundService guarantees foreground promotion.
     */
    public static boolean dispatchInProcess(Intent intent) {
        if (intent == null) return false;
        MediaPlaybackService service = runningInstance;
        if (service == null || !isForegroundActive || !service.foregroundStarted) return false;
        if (ACTION_PLAY_NATIVE.equals(intent.getAction()) && !isPlayingNow) return false;
        service.mainHandler.post(() -> {
            if (runningInstance == service) {
                service.handleCommandIntent(intent);
            }
        });
        return true;
    }

    private void updateNotification() {
        syncWidgetAndSavedTitle();
        postNotification();
    }

    private void postNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIFICATION_ID, buildNotification());
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!UserTerms.accepted(this)) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        boolean isSyncOnly = intent != null && ACTION_SYNC_QUEUE.equals(intent.getAction());
        boolean fgLaunch = intent != null && (intent.getBooleanExtra("isForegroundLaunch", false)
            || (ACTION_PLAY_NATIVE.equals(intent.getAction()) && (!foregroundStarted || !isPlayingNow)));
        if (fgLaunch || (!foregroundStarted && (!isSyncOnly || isPlayingNow))) {
            startInForegroundCompat(buildNotification());
        }
        handleCommandIntent(intent);
        return START_STICKY;
    }

    private void handleCommandIntent(Intent intent) {
        if (intent != null && intent.getAction() != null) {
            readUiQueue(intent);
            String action = intent.getAction();
            if (ACTION_PLAY_PAUSE.equals(action)) {
                handleNativeTogglePlayPause();
                return;
            } else if (ACTION_NEXT.equals(action)) {
                handleNativeNext(false);
                return;
            } else if (ACTION_PREV.equals(action)) {
                handleNativePrev();
                return;
            } else if (ACTION_SYNC_QUEUE.equals(action)) {
                String queueJson = intent.getStringExtra("queueJson");
                int idx = intent.getIntExtra("activeIndex", -1);
                repeatMode = intent.getBooleanExtra("repeat", repeatMode);
                shuffleMode = intent.getBooleanExtra("shuffle", shuffleMode);
                volumeKeyControlsEnabled = intent.getBooleanExtra("volumeKeyControls", volumeKeyControlsEnabled);
                updateQueueFromJson(queueJson, idx);
                if (!queue.isEmpty()) {
                    // При открытии плеера из виджета WebView сначала присылает индекс 0.
                    int playingIndex = findQueueIndexById(currentTrackId);
                    int selectedIndex = findQueueIndexById(intent.getStringExtra("selectedId"));
                    if (isUsingNativePlayer && playingIndex >= 0 && !intent.getBooleanExtra("selectTrack", false)) {
                        queueIndex = playingIndex;
                    } else if (selectedIndex >= 0) {
                        queueIndex = selectedIndex;
                    }
                    QueueItem selected = queue.get(queueIndex);
                    if (!selected.id.equals(currentTrackId)) {
                        if (!isPlayingNow && mediaPlayer != null) releaseMediaPlayer();
                        activePositionMs = currentPositionMs = 0L;
                        activeDurationMs = currentDurationMs = selected.durationMs;
                    }
                    activeQueueIndex = queueIndex;
                    activeTrackId = currentTrackId = selected.id;
                    currentTitle = selected.title;
                    syncWidgetAndSavedTitle();
                } else if (intent.getBooleanExtra("selectTrack", false) && !isPlayingNow) {
                    releaseMediaPlayer();
                    activeTrackId = currentTrackId = "";
                    currentTitle = "";
                    activeDurationMs = currentDurationMs = 0L;
                    activePositionMs = currentPositionMs = 0L;
                    syncWidgetAndSavedTitle();
                }
                applyVolumeRoutingMode();
                return;
            } else if (ACTION_PLAY_NATIVE.equals(action)) {
                String queueJson = intent.getStringExtra("queueJson");
                int idx = intent.getIntExtra("activeIndex", -1);
                repeatMode = intent.getBooleanExtra("repeat", repeatMode);
                shuffleMode = intent.getBooleanExtra("shuffle", shuffleMode);
                if (queueJson != null && !queueJson.isEmpty()) {
                    updateQueueFromJson(queueJson, idx);
                }

                String trackId = intent.getStringExtra("trackId");
                if (idx >= 0 && idx < queue.size() && queue.get(idx).id.equals(trackId)) queueIndex = idx;
                String path = intent.getStringExtra("path");
                String contentUri = intent.getStringExtra("contentUri");
                String t = intent.getStringExtra("title");
                String a = intent.getStringExtra("artist");
                if (t != null && !t.isEmpty()) currentTitle = t;
                if (a != null && !a.isEmpty()) currentArtist = a;
                long dur = intent.getLongExtra("durationMs", 0L);
                activeDurationMs = currentDurationMs = dur;
                long seekMs = intent.getLongExtra("positionMs", 0L);
                activePositionMs = currentPositionMs = seekMs;
                volumeKeyControlsEnabled = intent.getBooleanExtra("volumeKeyControls", true);
                if (intent.hasExtra("playbackRate")) {
                    stopSpeedRamp();
                    currentPlaybackSpeed = clampPlaybackSpeed(intent.getFloatExtra("playbackRate", currentPlaybackSpeed));
                    targetPlaybackSpeed = currentPlaybackSpeed;
                    activePlaybackSpeed = currentPlaybackSpeed;
                }
                int[] playBands = intent.getIntArrayExtra("eqBands");
                if (playBands != null && playBands.length == EqualizerBands.COUNT) {
                    currentEqBands = playBands;
                    activeEqBands = playBands.clone();
                }
                playNativeTrack(trackId, path, contentUri, seekMs);
                return;
            } else if (ACTION_PAUSE_NATIVE.equals(action)) {
                pausedByTransientFocus = false;
                pauseNativeInternal(true);
                applyVolumeRoutingMode();
                return;
            } else if (ACTION_SEEK_NATIVE.equals(action)) {
                long seekMs = intent.getLongExtra("positionMs", 0L);
                currentPositionMs = Math.max(0L, seekMs);
                activePositionMs = currentPositionMs;
                if (mediaPlayer != null) {
                    try {
                        mediaPlayer.seekTo((int) currentPositionMs);
                        applyEffectiveNativeVolume(computeFadeGain(currentPositionMs, currentDurationMs));
                        startFadeScheduler();
                    } catch (Throwable ignored) {
                    }
                }
                updateMediaSessionState();
                MusicWidgetProvider.updateAllWidgets(this);
                return;
            } else if (ACTION_SET_EQ.equals(action)) {
                int[] bands = intent.getIntArrayExtra("bands");
                if (bands != null && bands.length == EqualizerBands.COUNT) {
                    changeEqualizer(bands);
                }
                return;
            } else if (ACTION_SET_SPEED.equals(action)) {
                float speed = intent.getFloatExtra("playbackRate", 1.0f);
                setTargetPlaybackSpeedSmooth(speed);
                return;
            } else if (ACTION_UPDATE_STATE.equals(action)) {
                boolean playing = intent.getBooleanExtra("isPlaying", false);
                boolean nativeMode = intent.getBooleanExtra("isNative", false);
                String t = intent.getStringExtra("title");
                String a = intent.getStringExtra("artist");
                if (t != null && !t.isEmpty()) currentTitle = t;
                if (a != null && !a.isEmpty()) currentArtist = a;
                currentDurationMs = intent.getLongExtra("durationMs", currentDurationMs);
                currentPositionMs = intent.getLongExtra("positionMs", currentPositionMs);
                activeDurationMs = currentDurationMs;
                activePositionMs = currentPositionMs;
                repeatMode = intent.getBooleanExtra("repeat", repeatMode);
                shuffleMode = intent.getBooleanExtra("shuffle", shuffleMode);
                volumeKeyControlsEnabled = intent.getBooleanExtra("volumeKeyControls", true);

                if (!nativeMode) {
                    if (isUsingNativePlayer) {
                        releaseMediaPlayer();
                    }
                    isPlayingNow = playing;
                    if (isPlayingNow) {
                        requestAudioFocus();
                    }
                }

                updateMediaSessionState();
                applyVolumeRoutingMode();
                updateNotification();
            }
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        if (!isPlayingNow) {
            stopSelf();
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        isForegroundActive = false;
        foregroundStarted = false;
        if (runningInstance == this) {
            runningInstance = null;
        }
        stopSpeedRamp();
        cancelPendingSingleVolumeStep();
        releaseMediaPlayer();
        isPlayingNow = false;
        MusicWidgetProvider.updateAllWidgets(this);
        releaseTransitionWakeLock();
        abandonAudioFocus();
        try {
            unregisterReceiver(noisyAndScreenReceiver);
        } catch (Throwable ignored) {
        }
        SpectrumAudioProcessor.clear();
        artWorker.shutdownNow();
        if (mediaSession != null) {
            try {
                mediaSession.setActive(false);
                mediaSession.release();
            } catch (Throwable ignored) {
            }
            mediaSession = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
