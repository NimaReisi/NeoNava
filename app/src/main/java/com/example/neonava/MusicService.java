package com.example.neonava;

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
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Binder;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MusicService extends Service
        implements MediaPlayer.OnPreparedListener,
        MediaPlayer.OnCompletionListener,
        MediaPlayer.OnErrorListener,
        AudioManager.OnAudioFocusChangeListener {

    public enum RepeatMode {
        OFF,
        ONE,
        ALL
    }

    private static final String CHANNEL_ID = "music_playback_channel";
    private static final int NOTIFICATION_ID = 1001;

    private static final String ACTION_PLAY_PAUSE = "com.example.neonava.PLAY_PAUSE";
    private static final String ACTION_NEXT = "com.example.neonava.NEXT";
    private static final String ACTION_PREVIOUS = "com.example.neonava.PREVIOUS";
    private static final String ACTION_STOP = "com.example.neonava.STOP";
    public static final String ACTION_PLAY_SCHEDULED = "com.example.neonava.PLAY_SCHEDULED";
    private static final String ACTION_SHUFFLE = "com.example.neonava.SHUFFLE";
    private static final String ACTION_REPEAT = "com.example.neonava.REPEAT";

    private long coverRequestedId = -1L;

    // آهنگی که باید از ثانیه‌ی ذخیره‌شده ادامه پیدا کند
    private long resumeSongId = -1L;
    private int resumePositionMs = 0;

    private final Runnable sleepRunnable = () -> pausePlayback(false);

    private final AudioEffectsManager audioEffectsManager = new AudioEffectsManager();
    private AudioSettings currentAudioSettings = new AudioSettings();
    private AudioManager audioManager;

    private final ExecutorService scheduleExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Stops a scheduled playback session when its configured end time is reached.
    private final Runnable scheduleEndRunnable = () -> {
        stopPlayback();
        stopSelf();
    };

    @Nullable
    private AudioFocusRequest audioFocusRequest;
    @Nullable
    private MediaPlayer mediaPlayer;

    private final List<Song> queue = new ArrayList<>();
    private int currentIndex = -1;

    private boolean shuffleEnabled = false;
    private RepeatMode repeatMode = RepeatMode.ALL;
    private final Random shuffleRandom = new Random();

    private boolean isPrepared = false;
    private boolean isPreparing = false;
    private boolean playWhenReady = false;
    private boolean pausedByTransientLoss = false;
    private boolean hasAudioFocus = false;
    private boolean isForeground = false;

    private PlaybackListener listener;
    private AudioVisualizerManager audioVisualizerManager;

    public interface VisualizerDataListener {
        void onVisualizerData(@NonNull byte[] waveform);
    }

    @Nullable
    private VisualizerDataListener visualizerDataListener;

    public class LocalBinder extends Binder {
        public MusicService getService() {
            return MusicService.this;
        }
    }

    private final IBinder binder = new LocalBinder();

    // پخش زمان‌بندی‌شده‌ای که ساعت پایان ندارد فقط یک دور اجرا می‌شود
    private boolean playScheduledOnce = false;

    private MediaSessionCompat mediaSession;

    // با جدا شدن هدفون یا بلوتوث، پخش متوقف می‌شود
    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction()) && playWhenReady) {
                pausePlayback(false);
            }
        }
    };

    public interface PlaybackListener {
        void onSongChanged(@Nullable Song song);
        void onPlaybackStateChanged(boolean isPlaying);
        void onPlaybackError(@NonNull String message);
        default void onModesChanged() {}
    }

    @Override
    public void onCreate() {
        super.onCreate();
        audioVisualizerManager = new AudioVisualizerManager(this);
        // تا در پخش زمان‌بندی‌شده (بدون باز شدن اپ) هم EQ اعمال شود
        currentAudioSettings = new AudioSettingsStorage(this).load();
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        createNotificationChannel();
        createMediaSession();
        ContextCompat.registerReceiver(
                this,
                noisyReceiver,
                new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
        );
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;

        if (ACTION_STOP.equals(action)) {
            stopPlayback();
            stopSelf();
            return START_NOT_STICKY;
        }

        promoteToForeground(getCurrentSong());

        if (ACTION_PLAY_SCHEDULED.equals(action)) {
            long scheduledAt = intent.getLongExtra(AlarmScheduler.EXTRA_SCHEDULED_AT, -1L);
            handleScheduledPlayback(scheduledAt, startId);
            return START_NOT_STICKY;
        }

        if (ACTION_PLAY_PAUSE.equals(action)) {
            togglePlayPause();
        } else if (ACTION_NEXT.equals(action)) {
            playNext();
        } else if (ACTION_PREVIOUS.equals(action)) {
            playPrevious();
        } else if (ACTION_SHUFFLE.equals(action)) {
            setShuffleEnabled(!shuffleEnabled);
        } else if (ACTION_REPEAT.equals(action)) {
            cycleRepeatMode();
        }

        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(noisyReceiver);
        stopPlayback();
        mediaSession.release();
        if (audioVisualizerManager != null) {
            audioVisualizerManager.release();
        }
        audioEffectsManager.release();
        scheduleExecutor.shutdownNow();
        super.onDestroy();
    }

    public boolean isShuffleEnabled() {
        return shuffleEnabled;
    }

    public RepeatMode getRepeatMode() {
        return repeatMode;
    }

    public void setShuffleEnabled(boolean enabled) {
        this.shuffleEnabled = enabled;
        onModesUpdated();
    }

    public RepeatMode cycleRepeatMode() {
        repeatMode = repeatMode == RepeatMode.ALL ? RepeatMode.ONE : RepeatMode.ALL;
        onModesUpdated();
        return repeatMode;
    }

    private void onModesUpdated() {
        updateForegroundNotification();
        if (listener != null) listener.onModesChanged();
    }

    @Nullable
    private Bitmap currentCover(@Nullable Song song) {
        if (song == null) return null;
        Bitmap bitmap = ArtworkLoader.getCached(song);
        if (bitmap == null && coverRequestedId != song.getId()) {
            coverRequestedId = song.getId();
            ArtworkLoader.preload(this, song, () -> mainHandler.post(this::updateForegroundNotification));
        }
        return bitmap;
    }

    public void setPlaybackListener(@Nullable PlaybackListener listener) {
        this.listener = listener;
    }

    private void notifyStateChanged(boolean playing) {
        if (listener != null) listener.onPlaybackStateChanged(playing);
    }

    private void notifySongChanged(@Nullable Song song) {
        if (listener != null) listener.onSongChanged(song);
    }

    private void notifyError(@NonNull String message) {
        if (listener != null) listener.onPlaybackError(message);
    }

    public void setQueue(@NonNull List<Song> songs, int startIndex) {
        playScheduledOnce = false;
        mainHandler.removeCallbacks(scheduleEndRunnable);
        queue.clear();
        queue.addAll(songs);

        if (queue.isEmpty()) {
            currentIndex = -1;
            stopPlayback();
            notifySongChanged(null);
            return;
        }

        int safeIndex = Math.max(0, Math.min(startIndex, queue.size() - 1));
        playSongAt(safeIndex);
    }

    @Nullable
    public Song getCurrentSong() {
        if (currentIndex >= 0 && currentIndex < queue.size()) {
            return queue.get(currentIndex);
        }
        return null;
    }

    private MediaPlayer createMediaPlayer() {
        MediaPlayer player = new MediaPlayer();
        player.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
        player.setAudioAttributes(attributes);
        player.setOnPreparedListener(this);
        player.setOnCompletionListener(this);
        player.setOnErrorListener(this);
        return player;
    }

    private void releaseCurrentPlayer() {
        if (audioVisualizerManager != null) {
            audioVisualizerManager.resetSession();
        }
        if (mediaPlayer != null) {
            try {
                mediaPlayer.setOnPreparedListener(null);
                mediaPlayer.setOnCompletionListener(null);
                mediaPlayer.setOnErrorListener(null);
                mediaPlayer.release();
            } catch (RuntimeException ignored) {
            }
            mediaPlayer = null;
        }
        isPrepared = false;
        isPreparing = false;
    }

    public void playSongAt(int index) {
        if (index < 0 || index >= queue.size()) {
            return;
        }

        if (!requestAudioFocus()) {
            playWhenReady = false;
            pauseCurrentPlayer();
            notifyError("امکان دریافت فوکوس صوتی وجود ندارد.");
            notifyStateChanged(false);
            updateForegroundNotification();
            return;
        }

        currentIndex = index;
        Song song = queue.get(currentIndex);
        playWhenReady = true;
        pausedByTransientLoss = false;

        releaseCurrentPlayer();
        coverRequestedId = -1L;
        saveState(song.getId() == resumeSongId ? resumePositionMs : 0);
        notifySongChanged(song);
        promoteToForeground(song);

        MediaPlayer newPlayer = null;
        try {
            newPlayer = createMediaPlayer();
            mediaPlayer = newPlayer;
            newPlayer.setDataSource(getApplicationContext(), song.getContentUri());
            isPreparing = true;
            newPlayer.prepareAsync();
        } catch (IOException | IllegalArgumentException | IllegalStateException | SecurityException e) {
            if (newPlayer != null && mediaPlayer == newPlayer) {
                releaseCurrentPlayer();
            }
            playWhenReady = false;
            abandonAudioFocus();
            notifyStateChanged(false);
            notifyError("خطا در آماده‌سازی آهنگ: " + (e.getMessage() != null ? e.getMessage() : "خطای ناشناخته"));
            stopForegroundNotification();
        }
    }

    @Override
    public void onPrepared(MediaPlayer mp) {
        if (mp != mediaPlayer) return;
        isPreparing = false;
        isPrepared = true;
        Song prepared = getCurrentSong();
        if (prepared != null && prepared.getId() == resumeSongId && resumePositionMs > 0) {
            mp.seekTo(resumePositionMs);
        }
        resumeSongId = -1L;
        attachAudioEffectsToCurrentSession();
        if (playWhenReady && hasAudioFocus) {
            startPreparedPlayer();
        } else {
            notifyStateChanged(false);
            updateForegroundNotification();
        }
    }

    private void startPreparedPlayer() {
        if (mediaPlayer == null || !isPrepared || !playWhenReady || !hasAudioFocus) return;
        try {
            if (!mediaPlayer.isPlaying()) mediaPlayer.start();
            pausedByTransientLoss = false;
            notifyStateChanged(true);
            updateForegroundNotification();
        } catch (IllegalStateException e) {
            playWhenReady = false;
            notifyStateChanged(false);
            notifyError("شروع پخش آهنگ با خطا مواجه شد.");
            updateForegroundNotification();
        }
    }

    public void togglePlayPause() {
        if (currentIndex < 0 || currentIndex >= queue.size()) return;
        if (playWhenReady) {
            pausePlayback(false);
            return;
        }
        playWhenReady = true;
        pausedByTransientLoss = false;
        if (!isPrepared && !isPreparing) {
            playSongAt(currentIndex);
            return;
        }
        if (!requestAudioFocus()) {
            playWhenReady = false;
            notifyError("امکان دریافت فوکوس صوتی وجود ندارد.");
            notifyStateChanged(false);
            return;
        }
        if (isPrepared) startPreparedPlayer();
    }

    public void pausePlayback(boolean fromFocusLoss) {
        if (fromFocusLoss) {
            pausedByTransientLoss = playWhenReady;
        } else {
            playWhenReady = false;
            pausedByTransientLoss = false;
        }
        pauseCurrentPlayer();
        saveCurrentPosition();
        notifyStateChanged(false);
        updateForegroundNotification();
        if (!fromFocusLoss) abandonAudioFocus();
    }

    private void pauseCurrentPlayer() {
        if (mediaPlayer == null || !isPrepared) return;
        try {
            if (mediaPlayer.isPlaying()) mediaPlayer.pause();
        } catch (IllegalStateException ignored) {
        }
    }

    public void playNext() {
        playNextInternal(false);
    }

    private void playNextInternal(boolean fromCompletion) {
        if (queue.isEmpty()) return;

        if (fromCompletion && repeatMode == RepeatMode.ONE && currentIndex >= 0) {
            playSongAt(currentIndex);
            return;
        }

        if (shuffleEnabled && queue.size() > 1) {
            int nextIndex = shuffleRandom.nextInt(queue.size());
            if (nextIndex == currentIndex) {
                nextIndex = (currentIndex + 1) % queue.size();
            }
            playSongAt(nextIndex);
            return;
        }

        int nextIndex = currentIndex + 1;
        if (nextIndex >= queue.size()) {
            if (repeatMode == RepeatMode.ALL) {
                nextIndex = 0;
            } else {
                pausePlayback(false);
                return;
            }
        }
        playSongAt(nextIndex);
    }

    public void playPrevious() {
        if (queue.isEmpty()) return;
        int previousIndex = (currentIndex - 1 + queue.size()) % queue.size();
        playSongAt(previousIndex);
    }

    @Override
    public void onCompletion(MediaPlayer mp) {
        if (mp != mediaPlayer) return;
        if (playScheduledOnce) {
            if (currentIndex + 1 < queue.size()) {
                playSongAt(currentIndex + 1);
            } else {
                stopPlayback();
                stopSelf();
            }
            return;
        }
        playNextInternal(true);
    }

    @Override
    public boolean onError(MediaPlayer mp, int what, int extra) {
        if (mp != mediaPlayer) return true;
        playWhenReady = false;
        pausedByTransientLoss = false;
        releaseCurrentPlayer();
        abandonAudioFocus();
        notifyStateChanged(false);
        notifyError("خطای پخش (کد: " + what + "/" + extra + ")");
        stopForegroundNotification();
        return true;
    }

    public void seekTo(int positionMs) {
        if (mediaPlayer == null || !isPrepared) return;
        try {
            mediaPlayer.seekTo(Math.max(0, positionMs));
            updateMediaSession(Math.max(0, positionMs));
        } catch (IllegalStateException ignored) {
        }
    }

    public int getCurrentPositionMs() {
        if (mediaPlayer == null || !isPrepared) return 0;
        try {
            return mediaPlayer.getCurrentPosition();
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    public int getDurationMs() {
        if (mediaPlayer == null || !isPrepared) return 0;
        try {
            return mediaPlayer.getDuration();
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    public boolean isPlaying() {
        if (mediaPlayer == null || !isPrepared) return false;
        try {
            return mediaPlayer.isPlaying();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    public int getAudioSessionId() {
        if (mediaPlayer == null) return AudioManager.ERROR;
        try {
            return mediaPlayer.getAudioSessionId();
        } catch (RuntimeException e) {
            return AudioManager.ERROR;
        }
    }

    private boolean requestAudioFocus() {
        if (audioManager == null) return false;
        if (hasAudioFocus) return true;

        int result;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (audioFocusRequest == null) {
                AudioAttributes attributes = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build();
                audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(attributes)
                        .setOnAudioFocusChangeListener(this)
                        .build();
            }
            result = audioManager.requestAudioFocus(audioFocusRequest);
        } else {
            @SuppressWarnings("deprecation")
            int legacyResult = audioManager.requestAudioFocus(
                    this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN
            );
            result = legacyResult;
        }
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        return hasAudioFocus;
    }

    private void abandonAudioFocus() {
        hasAudioFocus = false;
        if (audioManager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequest != null) {
            audioManager.abandonAudioFocusRequest(audioFocusRequest);
        } else {
            @SuppressWarnings("deprecation")
            int ignored = audioManager.abandonAudioFocus(this);
        }
    }

    @Override
    public void onAudioFocusChange(int focusChange) {
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_GAIN:
                hasAudioFocus = true;
                if (mediaPlayer != null && isPrepared) {
                    try {
                        mediaPlayer.setVolume(1.0f, 1.0f);
                    } catch (IllegalStateException ignored) {
                    }
                }
                if (playWhenReady && isPrepared) startPreparedPlayer();
                break;
            case AudioManager.AUDIOFOCUS_LOSS:
                hasAudioFocus = false;
                playWhenReady = false;
                pausedByTransientLoss = false;
                pauseCurrentPlayer();
                abandonAudioFocus();
                notifyStateChanged(false);
                updateForegroundNotification();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                hasAudioFocus = false;
                pausedByTransientLoss = playWhenReady;
                pauseCurrentPlayer();
                notifyStateChanged(false);
                updateForegroundNotification();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                if (mediaPlayer != null && isPrepared) {
                    try {
                        mediaPlayer.setVolume(0.2f, 0.2f);
                    } catch (IllegalStateException ignored) {
                    }
                }
                break;
            default:
                break;
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "پخش موسیقی", NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("کنترل پخش موسیقی در پس‌زمینه");
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private PendingIntent createServicePendingIntent(@NonNull String action, int requestCode) {
        Intent intent = new Intent(this, MusicService.class);
        intent.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getService(this, requestCode, intent, flags);
    }

    // دکمه‌های هدست، بلوتوث و قفل صفحه از این طریق به سرویس می‌رسند
    private void createMediaSession() {
        mediaSession = new MediaSessionCompat(this, "MusicService");
        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                if (!playWhenReady) togglePlayPause();
            }

            @Override
            public void onPause() {
                if (playWhenReady) pausePlayback(false);
            }

            @Override
            public void onSkipToNext() {
                playNext();
            }

            @Override
            public void onSkipToPrevious() {
                playPrevious();
            }

            @Override
            public void onSeekTo(long position) {
                seekTo((int) position);
            }

            @Override
            public void onStop() {
                stopPlayback();
                stopSelf();
            }

            @Override
            public void onCustomAction(String action, Bundle extras) {
                if (ACTION_SHUFFLE.equals(action)) setShuffleEnabled(!shuffleEnabled);
                if (ACTION_REPEAT.equals(action)) cycleRepeatMode();
            }
        }, mainHandler);
    }

    private void updateMediaSession(long positionMs) {
        Song song = getCurrentSong();
        if (song != null) {
            mediaSession.setMetadata(new MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, song.getTitle())
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, song.getArtist())
                    .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, song.getAlbum())
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, song.getDurationMs())
                    .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, currentCover(song))
                    .build());
        }

        boolean playing = isPlaying();
        mediaSession.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(PlaybackStateCompat.ACTION_PLAY
                        | PlaybackStateCompat.ACTION_PAUSE
                        | PlaybackStateCompat.ACTION_PLAY_PAUSE
                        | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
                        | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackStateCompat.ACTION_SEEK_TO
                        | PlaybackStateCompat.ACTION_STOP)
                .addCustomAction(ACTION_SHUFFLE, shuffleLabel(), shuffleIcon())
                .addCustomAction(ACTION_REPEAT, repeatLabel(), repeatIcon())
                .setState(
                        playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED,
                        positionMs,
                        playing ? 1f : 0f)
                .build());
    }

    private String shuffleLabel() { return shuffleEnabled ? "تصادفی" : "به ترتیب"; }
    private int shuffleIcon() { return shuffleEnabled ? R.drawable.ic_shuffle : R.drawable.ic_order; }
    private String repeatLabel() { return repeatMode == RepeatMode.ONE ? "تکرار همین آهنگ" : "تکرار لیست"; }
    private int repeatIcon() { return repeatMode == RepeatMode.ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat; }

    private Notification buildNotification(@Nullable Song song) {
        updateMediaSession(getCurrentPositionMs());
        boolean playing = isPlaying();
        String title = song != null ? song.getTitle() : "پخش‌کننده موسیقی";
        String artist = song != null ? song.getArtist() : "آماده پخش";

        Intent activityIntent = new Intent(this, MainActivity.class);
        activityIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int activityFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            activityFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentIntent = PendingIntent.getActivity(this, 10, activityIntent, activityFlags);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title)
                .setContentText(artist)
                .setSubText(playing ? "در حال پخش" : "مکث شده")
                .setContentIntent(contentIntent)
                .setLargeIcon(currentCover(song))
                .setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                        .setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(1, 2, 3))
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setColor(0xFF00BCD4)
                .setColorized(true)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(shuffleIcon(), shuffleLabel(), createServicePendingIntent(ACTION_SHUFFLE, 15))
                .addAction(android.R.drawable.ic_media_previous, "قبلی",
                        createServicePendingIntent(ACTION_PREVIOUS, 11))
                .addAction(
                        playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        playing ? "مکث" : "پخش",
                        createServicePendingIntent(ACTION_PLAY_PAUSE, 12)
                )
                .addAction(android.R.drawable.ic_media_next, "بعدی",
                        createServicePendingIntent(ACTION_NEXT, 13))
                .addAction(repeatIcon(), repeatLabel(), createServicePendingIntent(ACTION_REPEAT, 16))
                .build();
    }

    private void promoteToForeground(@Nullable Song song) {
        Notification notification = buildNotification(song);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        isForeground = true;
        mediaSession.setActive(true);
    }

    private void updateForegroundNotification() {
        if (!isForeground) return;
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification(getCurrentSong()));
    }

    private void stopForegroundNotification() {
        mediaSession.setActive(false);
        if (!isForeground) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            @SuppressWarnings("deprecation")
            boolean ignored = true;
            stopForeground(true);
        }
        isForeground = false;
    }

    private void saveCurrentPosition() {
        // اگر پلیر آماده نیست، موقعیت قبلی را با صفر خراب نمی‌کنیم
        if (isPrepared) saveState(getCurrentPositionMs());
    }

    private void saveState(int positionMs) {
        Song song = getCurrentSong();
        if (song == null) return;
        StringBuilder ids = new StringBuilder();
        for (Song item : queue) {
            ids.append(item.getId()).append(',');
        }
        getSharedPreferences("last_playback", Context.MODE_PRIVATE).edit()
                .putLong("song", song.getId())
                .putInt("position", positionMs)
                .putString("queue", ids.toString())
                .apply();
    }

    // صف و آهنگ قبلی را آماده می‌کند، بدون اینکه پخش را شروع کند
    public void restoreLast(@NonNull List<Song> library) {
        if (getCurrentSong() != null) return;
        android.content.SharedPreferences prefs =
                getSharedPreferences("last_playback", Context.MODE_PRIVATE);
        long lastId = prefs.getLong("song", -1L);

        java.util.Map<String, Song> byId = new java.util.HashMap<>();
        for (Song item : library) {
            byId.put(String.valueOf(item.getId()), item);
        }
        List<Song> restored = new ArrayList<>();
        int index = -1;
        for (String id : prefs.getString("queue", "").split(",")) {
            Song item = byId.get(id);
            if (item == null) continue;
            if (item.getId() == lastId) index = restored.size();
            restored.add(item);
        }
        if (index < 0) return;

        queue.clear();
        queue.addAll(restored);
        currentIndex = index;
        resumeSongId = lastId;
        resumePositionMs = prefs.getInt("position", 0);
    }

    // صفر یعنی تایمر خاموش
    public void setSleepTimer(int minutes) {
        mainHandler.removeCallbacks(sleepRunnable);
        if (minutes > 0) mainHandler.postDelayed(sleepRunnable, minutes * 60_000L);
    }

    public void stopPlayback() {
        saveCurrentPosition();
        mainHandler.removeCallbacks(sleepRunnable);
        mainHandler.removeCallbacks(scheduleEndRunnable);
        playScheduledOnce = false;
        playWhenReady = false;
        pausedByTransientLoss = false;
        releaseCurrentPlayer();
        abandonAudioFocus();
        notifyStateChanged(false);
        stopForegroundNotification();
    }

    public void applyAudioSettings(@NonNull AudioSettings settings) {
        currentAudioSettings = copySettings(settings);
        int sessionId = getAudioSessionId();
        if (sessionId != AudioManager.ERROR && sessionId > 0) {
            audioEffectsManager.attachToSession(sessionId, currentAudioSettings);
        }
        if (audioVisualizerManager != null) {
            audioVisualizerManager.attachToSession(sessionId, currentAudioSettings.isVisualizerEnabled());
        }
    }

    @NonNull
    public AudioSettings getCurrentAudioSettings() {
        return copySettings(currentAudioSettings);
    }

    private void attachAudioEffectsToCurrentSession() {
        int sessionId = getAudioSessionId();
        if (sessionId == AudioManager.ERROR || sessionId <= 0) return;
        audioEffectsManager.attachToSession(sessionId, currentAudioSettings);
        audioVisualizerManager.attachToSession(sessionId, currentAudioSettings.isVisualizerEnabled());
    }

    @NonNull
    private static AudioSettings copySettings(@NonNull AudioSettings src) {
        return new AudioSettings(
                src.isEqualizerEnabled(),
                src.getPresetIndex(),
                src.getBandLevelsMb(),
                src.isBassBoostEnabled(),
                src.getBassBoostStrength(),
                src.isVirtualizerEnabled(),
                src.getVirtualizerStrength(),
                src.isVisualizerEnabled()
        );
    }

    public void applyScheduleDecision(@Nullable ScheduleManager.ScheduleDecision decision) {
        if (decision == null || decision.getSongsToPlay().isEmpty()) return;
        setQueue(decision.getSongsToPlay(), decision.getStartIndex());
    }

    public boolean isEqualizerAvailable() { return audioEffectsManager.isEqualizerAvailable(); }
    public short getEqualizerNumberOfBands() { return audioEffectsManager.getNumberOfBands(); }
    public short[] getEqualizerBandLevelRange() { return audioEffectsManager.getBandLevelRange(); }
    public int getEqualizerCenterFreqHz(short band) { return audioEffectsManager.getCenterFreqHz(band); }
    public short getEqualizerBandLevel(short band) { return audioEffectsManager.getBandLevel(band); }
    public short getEqualizerNumberOfPresets() { return audioEffectsManager.getNumberOfPresets(); }
    @NonNull public String getEqualizerPresetName(short index) { return audioEffectsManager.getPresetName(index); }
    public boolean isBassBoostAvailable() { return audioEffectsManager.isBassBoostAvailable(); }
    public boolean isBassBoostStrengthSupported() { return audioEffectsManager.isBassBoostStrengthSupported(); }
    public boolean isVirtualizerAvailable() { return audioEffectsManager.isVirtualizerAvailable(); }
    public boolean isVirtualizerStrengthSupported() { return audioEffectsManager.isVirtualizerStrengthSupported(); }

    public void setVisualizerDataListener(@Nullable VisualizerDataListener listener) {
        visualizerDataListener = listener;
        if (audioVisualizerManager == null) return;
        audioVisualizerManager.setOnWaveformListener(listener == null ? null : listener::onVisualizerData);
        if (listener != null && isPrepared) {
            audioVisualizerManager.attachToSession(getAudioSessionId(), currentAudioSettings.isVisualizerEnabled());
        }
    }

    private void armScheduleEndTimer(@Nullable ScheduleRule rule, long scheduledAtMillis) {
        mainHandler.removeCallbacks(scheduleEndRunnable);

        if (rule == null || !rule.hasEndTime()) {
            return;
        }

        long baseTime = scheduledAtMillis > 0L
                ? scheduledAtMillis
                : System.currentTimeMillis();
        long endTimeMillis = rule.computeEndTimeMillis(baseTime);
        if (endTimeMillis <= 0L) {
            return;
        }

        long delayMillis = endTimeMillis - System.currentTimeMillis();
        if (delayMillis > 0L) {
            mainHandler.postDelayed(scheduleEndRunnable, delayMillis);
        } else {
            scheduleEndRunnable.run();
        }
    }

    private void handleScheduledPlayback(long scheduledAtMillis, int startId) {
        if (scheduledAtMillis <= 0L) {
            finishScheduledAttempt(startId, null);
            return;
        }
        scheduleExecutor.execute(() -> {
            ScheduleStorage storage = new ScheduleStorage(this);
            ScheduleManager manager = new ScheduleManager();
            List<ScheduleRule> rules = storage.loadRules();
            manager.setRules(rules);

            ScheduleRule matchedRule = manager.findHighestPriorityRuleAt(scheduledAtMillis);
            if (matchedRule == null) {
                new AlarmScheduler(this, storage).scheduleNext();
                mainHandler.post(() -> finishScheduledAttempt(startId, null));
                return;
            }

            ScheduleManager.ScheduleDecision decision = null;
            String failureMessage = null;
            try {
                MusicRepository repository = new MusicRepository(this);
                List<Song> librarySongs = repository.loadAllSongs();
                decision = manager.resolvePlayback(matchedRule, librarySongs);
                if (decision == null) {
                    failureMessage = "آهنگ‌های این زمان‌بندی در آرشیو فعلی پیدا نشدند.";
                }
            } catch (SecurityException e) {
                failureMessage = "برای اجرای زمان‌بندی، مجوز دسترسی به فایل‌های صوتی لازم است.";
            } catch (RuntimeException e) {
                failureMessage = "بارگذاری آهنگ‌ها برای زمان‌بندی ناموفق بود.";
            }

            Calendar scheduledCalendar = Calendar.getInstance();
            scheduledCalendar.setTimeInMillis(scheduledAtMillis);
            boolean rulesChanged = false;
            for (ScheduleRule rule : rules) {
                if (rule.getRecurrenceType() == ScheduleRule.RecurrenceType.ONE_TIME
                        && rule.matchesDateTime(scheduledCalendar)) {
                    rule.setEnabled(false);
                    rulesChanged = true;
                }
            }
            if (rulesChanged) storage.saveRules(rules);

            new AlarmScheduler(this, storage).scheduleNext();

            final ScheduleManager.ScheduleDecision finalDecision = decision;
            final String finalFailureMessage = failureMessage;
            final ScheduleRule finalMatchedRule = matchedRule;
            mainHandler.post(() -> {
                if (finalDecision != null && !finalDecision.getSongsToPlay().isEmpty()) {
                    // setQueue() may stop/release the previous player, so arm the timer after it.
                    applyScheduleDecision(finalDecision);
                    playScheduledOnce = !finalMatchedRule.hasEndTime()
                            && finalMatchedRule.getPlaybackMode()
                            != ScheduleRule.PlaybackMode.RANDOM_FROM_LIBRARY;
                    armScheduleEndTimer(finalMatchedRule, scheduledAtMillis);
                } else {
                    finishScheduledAttempt(startId, finalFailureMessage);
                }
            });
        });
    }

    private void finishScheduledAttempt(int startId, @Nullable String errorMessage) {
        if (errorMessage != null) notifyError(errorMessage);
        if (playWhenReady) {
            updateForegroundNotification();
            return;
        }
        stopForegroundNotification();
        stopSelf(startId);
    }
}