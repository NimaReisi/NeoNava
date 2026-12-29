package com.example.neonava;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity
        implements MusicService.PlaybackListener {

    private MusicRepository musicRepository;
    private AudioSettingsStorage audioSettingsStorage;
    private MediaStoreEditor mediaStoreEditor;

    private MusicService musicService;

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final List<Song> songs = new ArrayList<>();
    // آهنگ‌های تب فعال (همه یا پلی‌لیست انتخاب‌شده)
    private final List<Song> activeSongs = new ArrayList<>();
    private final List<LyricsEntry> currentLyrics = new ArrayList<>();

    @Nullable
    private String activePlaylistId = null; // null = همه آهنگ‌ها

    private boolean isActivityStarted = false;
    private boolean isBound = false;
    private boolean isLoadingSongs = false;
    private boolean songsLoaded = false;

    private boolean audioPermissionRequestInProgress = false;
    private boolean notificationPermissionRequested = false;

    private boolean pendingPlaybackStart = false;
    private int pendingStartIndex = 0;
    private int lyricsRequestId = 0;

    @Nullable
    private Runnable pendingMediaStoreRetry;
    @Nullable
    private ImageView pendingCoverPreview;
    @Nullable
    private Uri pendingCoverUri;

    private ImageView currentCoverView;
    private TextView titleText;
    private TextView artistText;

    private EditText searchInput;
    private Button playPauseButton;
    private Button nextButton;
    private Button prevButton;
    private Button shuffleButton;
    private Button repeatButton;
    private Button effectsButton;
    private Button lyricsButton;
    private Button scheduleButton;

    private SeekBar progressSeekBar;
    private TextView currentTimeText;
    private TextView totalTimeText;
    private boolean isUserSeeking = false;

    private RecyclerView songsRecyclerView;
    private SongAdapter songAdapter;
    private WaveformView visualizerView;

    @Nullable
    private AudioSettings pendingVisualizerSettings;

    private final Handler progressHandler = new Handler(Looper.getMainLooper());
    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            updateProgressUi();
            progressHandler.postDelayed(this, 500L);
        }
    };

    private final ActivityResultLauncher<IntentSenderRequest> mediaPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartIntentSenderForResult(),
                    result -> {
                        Runnable retry = pendingMediaStoreRetry;
                        pendingMediaStoreRetry = null;
                        if (result.getResultCode() == RESULT_OK && retry != null) {
                            retry.run();
                        }
                    }
            );

    private final ActivityResultLauncher<String> audioPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        audioPermissionRequestInProgress = false;
                        if (granted) {
                            loadSongsAndBindService();
                        } else {
                            Toast.makeText(this, "برای نمایش آهنگ‌ها مجوز صدا لازم است.", Toast.LENGTH_SHORT).show();
                        }
                    }
            );

    @Nullable
    private Runnable pendingWriteAction;

    private final ActivityResultLauncher<String> writePermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        Runnable retry = pendingWriteAction;
                        pendingWriteAction = null;
                        if (granted && retry != null) {
                            retry.run();
                        } else if (!granted) {
                            Toast.makeText(this, "بدون این مجوز امکان تغییر فایل نیست.", Toast.LENGTH_SHORT).show();
                        }
                    }
            );

    // فقط اندروید ۹ و پایین‌تر به این مجوز نیاز دارد
    private boolean requestWritePermissionIfNeeded(@NonNull Runnable action) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                || ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        pendingWriteAction = action;
        writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        return true;
    }

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {
                    }
            );

    private final ActivityResultLauncher<String> visualizerPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        AudioSettings pending = pendingVisualizerSettings;
                        pendingVisualizerSettings = null;
                        if (pending == null) return;

                        if (granted) {
                            applyAudioSettingsUpdate(pending);
                        } else {
                            pending.setVisualizerEnabled(false);
                            applyAudioSettingsUpdate(pending);
                            AudioEffectsBottomSheetFragment sheet =
                                    (AudioEffectsBottomSheetFragment) getSupportFragmentManager()
                                            .findFragmentByTag("audio_effects_sheet");
                            if (sheet != null) sheet.setVisualizerEnabledFromHost(false);
                            Toast.makeText(this, "مجوز لازم برای Visualizer صادر نشد.", Toast.LENGTH_LONG).show();
                        }
                    }
            );

    private final ActivityResultLauncher<String> pickCoverLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.GetContent(),
                    uri -> {
                        if (uri == null) return;
                        pendingCoverUri = uri;
                        if (pendingCoverPreview != null) {
                            pendingCoverPreview.setImageURI(uri);
                        }
                    }
            );

    private final ServiceConnection serviceConnection =
            new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder service) {
                    MusicService.LocalBinder binder = (MusicService.LocalBinder) service;
                    musicService = binder.getService();
                    musicService.setPlaybackListener(MainActivity.this);

                    AudioSettings savedSettings = audioSettingsStorage.load();
                    musicService.applyAudioSettings(savedSettings);
                    syncShuffleAndRepeatUi();

                    if (pendingPlaybackStart) {
                        startPendingPlayback();
                    } else {
                        musicService.restoreLast(songs);
                        Song current = musicService.getCurrentSong();
                        if (current != null) {
                            onSongChanged(current);
                            onPlaybackStateChanged(musicService.isPlaying());
                        } else if (!songs.isEmpty()) {
                            int safeIndex = getSafePendingStartIndex();
                            onSongChanged(songs.get(safeIndex));
                            onPlaybackStateChanged(false);
                        }
                    }

                    musicService.setVisualizerDataListener(waveform -> {
                        if (visualizerView != null) visualizerView.setWaveformData(waveform);
                    });

                    if (visualizerView != null) {
                        visualizerView.setVisibility(
                                savedSettings.isVisualizerEnabled() ? View.VISIBLE : View.GONE
                        );
                    }

                    AudioEffectsBottomSheetFragment sheet =
                            (AudioEffectsBottomSheetFragment) getSupportFragmentManager()
                                    .findFragmentByTag("audio_effects_sheet");
                    if (sheet != null) sheet.onMusicServiceConnected(musicService);
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    musicService = null;
                }
            };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        findViewById(R.id.btn_sleep_timer).setOnClickListener(v -> showSleepTimerDialog());

        musicRepository = new MusicRepository(this);
        audioSettingsStorage = new AudioSettingsStorage(this);
        mediaStoreEditor = new MediaStoreEditor(this);

        bindViews();
        setupListeners();
        registerAudioSettingsResultListener();
        renderPlaylistTabs();
    }

    @Override
    protected void onStart() {
        super.onStart();
        isActivityStarted = true;
        ensureAudioPermissionAndLoad();
    }

    @Override
    protected void onStop() {
        isActivityStarted = false;
        lyricsRequestId++;
        progressHandler.removeCallbacks(progressTicker);

        if (musicService != null) {
            musicService.setPlaybackListener(null);
            musicService.setVisualizerDataListener(null);
        }

        if (isBound) {
            unbindService(serviceConnection);
            isBound = false;
        }

        musicService = null;
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        isActivityStarted = false;
        lyricsRequestId++;
        progressHandler.removeCallbacksAndMessages(null);
        ioExecutor.shutdown();
        super.onDestroy();
    }

    private void bindViews() {
        currentCoverView = findViewById(R.id.iv_current_cover);
        visualizerView = findViewById(R.id.visualizer_view);
        titleText = findViewById(R.id.tv_song_title);
        artistText = findViewById(R.id.tv_song_artist);

        searchInput = findViewById(R.id.et_search_songs);
        scheduleButton = findViewById(R.id.btn_schedule);
        shuffleButton = findViewById(R.id.btn_shuffle);
        repeatButton = findViewById(R.id.btn_repeat);
        playPauseButton = findViewById(R.id.btn_play_pause);
        nextButton = findViewById(R.id.btn_next);
        prevButton = findViewById(R.id.btn_prev);
        effectsButton = findViewById(R.id.btn_effects);
        lyricsButton = findViewById(R.id.btn_lyrics);

        progressSeekBar = findViewById(R.id.seek_progress);
        currentTimeText = findViewById(R.id.tv_current_time);
        totalTimeText = findViewById(R.id.tv_total_time);

        songsRecyclerView = findViewById(R.id.rv_songs);
        songsRecyclerView.setLayoutManager(new LinearLayoutManager(this));

        songAdapter = new SongAdapter(
                (song, position) -> {
                    int actualIndex = findSongIndexById(song.getId());
                    pendingStartIndex = actualIndex >= 0 ? actualIndex : position;
                    pendingPlaybackStart = true;
                    if (musicService != null) startPendingPlayback();
                },
                (song, position, anchor) -> showSongOptionsMenu(song, anchor)
        );
        songsRecyclerView.setAdapter(songAdapter);
    }

    private int findSongIndexById(long songId) {
        for (int i = 0; i < songs.size(); i++) {
            if (songs.get(i).getId() == songId) return i;
        }
        return -1;
    }

    private void setupListeners() {
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                songAdapter.filter(s != null ? s.toString() : "");
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        shuffleButton.setOnClickListener(v -> {
            if (musicService == null) return;
            musicService.setShuffleEnabled(!musicService.isShuffleEnabled());
            syncShuffleAndRepeatUi();
        });

        repeatButton.setOnClickListener(v -> {
            if (musicService == null) return;
            musicService.cycleRepeatMode();
            syncShuffleAndRepeatUi();
        });

        playPauseButton.setOnClickListener(v -> {
            if (songs.isEmpty()) return;
            if (musicService == null) {
                pendingPlaybackStart = true;
                return;
            }
            Song current = musicService.getCurrentSong();
            if (current == null) {
                pendingPlaybackStart = true;
                startPendingPlayback();
                return;
            }
            if (!musicService.isPlaying()) {
                if (!startPlaybackService()) return;
                requestNotificationPermissionIfNeeded();
            }
            musicService.togglePlayPause();
        });

        nextButton.setOnClickListener(v -> {
            if (musicService == null || musicService.getCurrentSong() == null) return;
            if (!startPlaybackService()) return;
            requestNotificationPermissionIfNeeded();
            musicService.playNext();
        });

        prevButton.setOnClickListener(v -> {
            if (musicService == null || musicService.getCurrentSong() == null) return;
            if (!startPlaybackService()) return;
            requestNotificationPermissionIfNeeded();
            musicService.playPrevious();
        });

        effectsButton.setOnClickListener(v -> {
            if (musicService == null) {
                Toast.makeText(this, "سرویس پخش هنوز متصل نشده است.", Toast.LENGTH_SHORT).show();
                return;
            }
            AudioEffectsBottomSheetFragment.newInstance(audioSettingsStorage.load())
                    .show(getSupportFragmentManager(), "audio_effects_sheet");
        });

        lyricsButton.setOnClickListener(v -> {
            Song current = musicService != null ? musicService.getCurrentSong() : null;
            if (current == null && !songs.isEmpty()) current = songs.get(getSafePendingStartIndex());
            if (current == null) {
                Toast.makeText(this, "ابتدا یک آهنگ انتخاب کنید.", Toast.LENGTH_SHORT).show();
                return;
            }
            LyricsBottomSheetFragment.newInstance(current)
                    .show(getSupportFragmentManager(), "lyrics_sheet");
        });

        progressSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && currentTimeText != null) currentTimeText.setText(formatDurationMs(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                isUserSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                isUserSeeking = false;
                if (musicService != null) musicService.seekTo(seekBar.getProgress());
            }
        });

        scheduleButton.setOnClickListener(v ->
                new ScheduleBottomSheetFragment()
                        .show(getSupportFragmentManager(), "schedule_sheet")
        );
    }

    private void syncShuffleAndRepeatUi() {
        if (musicService == null) return;
        boolean shuffle = musicService.isShuffleEnabled();
        shuffleButton.setTextColor(Color.parseColor(shuffle ? "#FF2A85" : "#94A3B8"));

        MusicService.RepeatMode mode = musicService.getRepeatMode();
        if (mode == MusicService.RepeatMode.ONE) {
            repeatButton.setText("1x");
            repeatButton.setTextColor(Color.parseColor("#FF2A85"));
        } else if (mode == MusicService.RepeatMode.ALL) {
            repeatButton.setText("All");
            repeatButton.setTextColor(Color.parseColor("#00F5FF"));
        } else {
            repeatButton.setText("Off");
            repeatButton.setTextColor(Color.parseColor("#94A3B8"));
        }
    }

    private void ensureAudioPermissionAndLoad() {
        if (!isActivityStarted || isFinishing()) return;
        if (PermissionHelper.hasAudioReadPermission(this)) {
            loadSongsAndBindService();
        } else if (!audioPermissionRequestInProgress) {
            audioPermissionRequestInProgress = true;
            audioPermissionLauncher.launch(PermissionHelper.getAudioReadPermission(this));
        }
    }

    private void loadSongsAndBindService() {
        if (!isActivityStarted || isLoadingSongs) return;
        if (songsLoaded) {
            if (!songs.isEmpty()) bindMusicService();
            return;
        }
        if (!PermissionHelper.hasAudioReadPermission(this)) {
            ensureAudioPermissionAndLoad();
            return;
        }
        if (ioExecutor.isShutdown()) return;

        isLoadingSongs = true;
        ioExecutor.execute(() -> {
            List<Song> loadedSongs = null;
            String errorMessage = null;
            try {
                loadedSongs = musicRepository.loadAllSongs();
            } catch (MusicRepository.MissingAudioPermissionException e) {
                errorMessage = e.getMessage();
            } catch (RuntimeException e) {
                errorMessage = "خطا در خواندن آرشیو موسیقی: " + e.getMessage();
            }

            final List<Song> resultSongs = loadedSongs != null ? new ArrayList<>(loadedSongs) : new ArrayList<>();
            final String resultError = errorMessage;

            runOnUiThread(() -> {
                isLoadingSongs = false;
                if (!isActivityStarted || isFinishing() || isDestroyed()) return;
                if (resultError != null) {
                    Toast.makeText(MainActivity.this, resultError, Toast.LENGTH_LONG).show();
                    return;
                }
                songs.clear();
                songs.addAll(resultSongs);
                songsLoaded = true;
                applyActivePlaylistFilter();
                renderPlaylistTabs();

                if (songs.isEmpty()) {
                    titleText.setText("آهنگی پیدا نشد");
                    artistText.setText("");
                    return;
                }
                bindMusicService();
            });
        });
    }

    private void showSleepTimerDialog() {
        if (musicService == null) return;
        String[] labels = {"خاموش", "۱۵ دقیقه", "۳۰ دقیقه", "۴۵ دقیقه", "۶۰ دقیقه"};
        int[] minutes = {0, 15, 30, 45, 60};
        new android.app.AlertDialog.Builder(this)
                .setTitle("تایمر خواب")
                .setItems(labels, (d, which) -> {
                    if (musicService == null) return;
                    musicService.setSleepTimer(minutes[which]);
                    Toast.makeText(this,
                            which == 0 ? "تایمر خواب خاموش شد." : "پخش بعد از " + labels[which] + " متوقف می‌شود.",
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void bindMusicService() {
        if (!isActivityStarted || isBound || songs.isEmpty()) return;
        Intent intent = new Intent(this, MusicService.class);
        boolean result = bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
        isBound = result;
        if (!result) {
            musicService = null;
            Toast.makeText(this, "اتصال به سرویس موسیقی انجام نشد.", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean startPlaybackService() {
        Intent intent = new Intent(this, MusicService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this, intent);
            } else {
                startService(intent);
            }
            return true;
        } catch (RuntimeException e) {
            Toast.makeText(this, "شروع سرویس پخش ناموفق بود: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private int getSafePendingStartIndex() {
        if (songs.isEmpty()) return 0;
        return Math.max(0, Math.min(pendingStartIndex, songs.size() - 1));
    }

    private void startPendingPlayback() {
        if (musicService == null || songs.isEmpty() || !pendingPlaybackStart) return;
        if (!startPlaybackService()) return;
        requestNotificationPermissionIfNeeded();
        int safeIndex = getSafePendingStartIndex();
        pendingPlaybackStart = false;
        // صف پخش از همان تبی ساخته می‌شود که کاربر می‌بیند
        long startSongId = songs.get(safeIndex).getId();
        List<Song> queueSongs = new ArrayList<>(activeSongs.isEmpty() ? songs : activeSongs);
        int queueIndex = 0;
        for (int i = 0; i < queueSongs.size(); i++) {
            if (queueSongs.get(i).getId() == startSongId) {
                queueIndex = i;
                break;
            }
        }
        musicService.setQueue(queueSongs, queueIndex);
    }

    private void updateProgressUi() {
        if (musicService == null || progressSeekBar == null) return;
        int duration = Math.max(0, musicService.getDurationMs());
        int position = Math.max(0, musicService.getCurrentPositionMs());

        progressSeekBar.setMax(duration);
        if (!isUserSeeking) {
            progressSeekBar.setProgress(Math.min(position, duration));
            if (currentTimeText != null) currentTimeText.setText(formatDurationMs(position));
        }
        if (totalTimeText != null) totalTimeText.setText(formatDurationMs(duration));
    }

    private static String formatDurationMs(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long min = totalSec / 60L;
        long sec = totalSec % 60L;
        return String.format(Locale.US, "%d:%02d", min, sec);
    }

    private void registerAudioSettingsResultListener() {
        getSupportFragmentManager().setFragmentResultListener(
                AudioEffectsBottomSheetFragment.RESULT_REQUEST_KEY,
                this,
                (requestKey, result) -> {
                    AudioSettings updated = AudioEffectsBottomSheetFragment.settingsFromBundle(result);
                    handleAudioSettingsUpdate(updated);
                }
        );
    }

    private void handleAudioSettingsUpdate(@NonNull AudioSettings updated) {
        if (updated.isVisualizerEnabled()) {
            int permissionStatus = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO);
            if (permissionStatus != PackageManager.PERMISSION_GRANTED) {
                pendingVisualizerSettings = updated;
                visualizerPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
                return;
            }
        }
        applyAudioSettingsUpdate(updated);
    }

    private void applyAudioSettingsUpdate(@NonNull AudioSettings updated) {
        audioSettingsStorage.save(updated);
        if (musicService != null) musicService.applyAudioSettings(updated);
        if (visualizerView != null) {
            visualizerView.setVisibility(updated.isVisualizerEnabled() ? View.VISIBLE : View.GONE);
            if (!updated.isVisualizerEnabled()) visualizerView.setWaveformData(null);
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notificationPermissionRequested) return;
        notificationPermissionRequested = true;
        int status = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS);
        if (status != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private void loadLyricsAsync(@NonNull Song song) {
        if (ioExecutor.isShutdown()) return;
        final int requestId = ++lyricsRequestId;

        ioExecutor.execute(() -> {
            List<LyricsEntry> entries;
            try {
                entries = LrcFileLoader.loadLyricsForSong(getApplicationContext(), song);
            } catch (RuntimeException e) {
                entries = new ArrayList<>();
            }
            final List<LyricsEntry> result = new ArrayList<>(entries);
            runOnUiThread(() -> {
                if (requestId != lyricsRequestId || !isActivityStarted || isFinishing() || isDestroyed()) return;
                currentLyrics.clear();
                currentLyrics.addAll(result);
            });
        });
    }

    @Override
    public void onSongChanged(@Nullable Song song) {
        if (song == null) {
            titleText.setText("هیچ آهنگی انتخاب نشده");
            artistText.setText("");
            if (currentCoverView != null) currentCoverView.setImageResource(R.drawable.bg_album_placeholder);
            currentLyrics.clear();
            lyricsRequestId++;
            songAdapter.setCurrentPlayingSongId(-1L);
            updateProgressUi();
            return;
        }

        titleText.setText(song.getTitle());
        artistText.setText(song.getArtist());
        if (currentCoverView != null) {
            ArtworkLoader.loadInto(this, song, song.getAlbumId(), currentCoverView);
        }
        songAdapter.setCurrentPlayingSongId(song.getId());
        loadLyricsAsync(song);
        updateProgressUi();
    }

    @Override
    public void onPlaybackStateChanged(boolean isPlaying) {
        playPauseButton.setText(isPlaying ? "Pause" : "Play");
        progressHandler.removeCallbacks(progressTicker);
        if (isPlaying) progressHandler.post(progressTicker);
        updateProgressUi();
    }

    @Override
    public void onModesChanged() {
        syncShuffleAndRepeatUi();
    }

    @Override
    public void onPlaybackError(@NonNull String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @NonNull
    List<Song> getLibrarySongs() {
        return songs;
    }

    @Nullable
    MusicService getMusicServiceForEffects() {
        return musicService;
    }

    private void showSongOptionsMenu(@NonNull Song song, @NonNull View anchor) {
        android.widget.PopupMenu popup = new android.widget.PopupMenu(this, anchor);
        popup.getMenu().add(0, 1, 0, "ویرایش مشخصات");
        popup.getMenu().add(0, 2, 1, "حذف آهنگ");
        popup.getMenu().add(0, 3, 2, "افزودن به پلی‌لیست");
        popup.getMenu().add(0, 4, 3, "حذف از پلی‌لیست");
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                showEditMetadataDialog(song);
                return true;
            }
            if (item.getItemId() == 2) {
                confirmDeleteSong(song);
                return true;
            }
            if (item.getItemId() == 3) {
                showAddToPlaylistDialog(song);
                return true;
            }
            if (item.getItemId() == 4) {
                showRemoveFromPlaylistDialog(song);
                return true;
            }
            return false;
        });
        popup.show();
    }

    @NonNull
    private List<PlaylistStorage.CustomPlaylist> playlistsContaining(long songId) {
        List<PlaylistStorage.CustomPlaylist> result = new ArrayList<>();
        for (PlaylistStorage.CustomPlaylist p : new PlaylistStorage(this).loadPlaylists()) {
            if (p.songIds.contains(songId)) result.add(p);
        }
        return result;
    }

    private void showRemoveFromPlaylistDialog(@NonNull Song song) {
        List<PlaylistStorage.CustomPlaylist> playlists = playlistsContaining(song.getId());
        String[] names = new String[playlists.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = playlists.get(i).name;
        }
        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(this)
                .setTitle("از کدام پلی‌لیست حذف شود؟")
                .setNegativeButton("انصراف", null);
        if (names.length == 0) {
            builder.setMessage("این آهنگ در هیچ پلی‌لیستی نیست.");
        } else {
            builder.setItems(names, (d, which) -> {
                new PlaylistStorage(this)
                        .removeSongFromPlaylist(playlists.get(which).id, song.getId());
                renderPlaylistTabs();
                applyActivePlaylistFilter();
                Toast.makeText(this, "از «" + names[which] + "» حذف شد.", Toast.LENGTH_SHORT).show();
            });
        }
        builder.show();
    }

    private void showEditMetadataDialog(@NonNull Song song) {
        pendingCoverUri = null;

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad, pad, pad);

        ImageView coverPreview = new ImageView(this);
        int coverSize = (int) (96 * getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams coverLp = new LinearLayout.LayoutParams(coverSize, coverSize);
        coverLp.gravity = Gravity.CENTER_HORIZONTAL;
        coverPreview.setLayoutParams(coverLp);
        coverPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverPreview.setBackgroundResource(R.drawable.bg_album_placeholder);
        ArtworkLoader.loadInto(this, song, song.getAlbumId(), coverPreview);
        pendingCoverPreview = coverPreview;

        Button pickCoverBtn = new Button(this);
        pickCoverBtn.setText("انتخاب کاور جدید");
        pickCoverBtn.setOnClickListener(v -> pickCoverLauncher.launch("image/*"));

        EditText titleInput = new EditText(this);
        titleInput.setHint("عنوان");
        titleInput.setText(song.getTitle());

        EditText artistInput = new EditText(this);
        artistInput.setHint("خواننده");
        artistInput.setText(song.getArtist());

        EditText albumInput = new EditText(this);
        albumInput.setHint("آلبوم");
        albumInput.setText(song.getAlbum());

        container.addView(coverPreview);
        container.addView(pickCoverBtn);
        container.addView(titleInput);
        container.addView(artistInput);
        container.addView(albumInput);

        new android.app.AlertDialog.Builder(this)
                .setTitle("ویرایش مشخصات و کاور")
                .setView(container)
                .setPositiveButton("ذخیره", (d, w) -> {
                    String newTitle = titleInput.getText().toString().trim();
                    String newArtist = artistInput.getText().toString().trim();
                    String newAlbum = albumInput.getText().toString().trim();

                    runMetadataUpdate(song, newTitle, newArtist, newAlbum);

                    if (pendingCoverUri != null) {
                        final Uri coverUri = pendingCoverUri;
                        final long songId = song.getId();
                        final long albumId = song.getAlbumId();
                        ioExecutor.execute(() -> {
                            boolean saved = ArtworkLoader.saveCustomCover(MainActivity.this, songId, coverUri);
                            runOnUiThread(() -> {
                                if (!saved) {
                                    Toast.makeText(MainActivity.this, "خطا در ذخیره کاور.", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                Toast.makeText(MainActivity.this, "کاور ذخیره شد.", Toast.LENGTH_SHORT).show();
                                Song current = musicService != null ? musicService.getCurrentSong() : null;
                                if (current != null && current.getId() == songId && currentCoverView != null) {
                                    ArtworkLoader.loadInto(MainActivity.this, current, albumId, currentCoverView);
                                }
                                songAdapter.notifyDataSetChanged();
                            });
                        });
                    }
                })
                .setNegativeButton("لغو", (d, w) -> pendingCoverPreview = null)
                .setOnDismissListener(d -> pendingCoverPreview = null)
                .show();
    }

    private void runMetadataUpdate(
            @NonNull Song song,
            @Nullable String title,
            @Nullable String artist,
            @Nullable String album
    ) {
        new MetadataOverrides(this).save(
                song.getId(),
                title != null ? title : "",
                artist != null ? artist : "",
                album != null ? album : ""
        );
        Toast.makeText(this, "مشخصات به‌روز شد.", Toast.LENGTH_SHORT).show();
        songsLoaded = false;
        loadSongsAndBindService();
    }

    private void confirmDeleteSong(@NonNull Song song) {
        new android.app.AlertDialog.Builder(this)
                .setTitle("حذف آهنگ")
                .setMessage("«" + song.getTitle() + "» از حافظه حذف شود؟")
                .setPositiveButton("حذف", (d, w) -> runDeleteSong(song))
                .setNegativeButton("لغو", null)
                .show();
    }

    private void runDeleteSong(@NonNull Song song) {
        if (requestWritePermissionIfNeeded(() -> runDeleteSong(song))) return;
        MediaStoreEditor.OperationResult result = mediaStoreEditor.deleteSong(song.getContentUri());
        handleMediaOperationResult(result, () -> runDeleteSong(song), "آهنگ حذف شد.");
    }

    private void handleMediaOperationResult(
            @NonNull MediaStoreEditor.OperationResult result,
            @NonNull Runnable retryAction,
            @NonNull String successMessage
    ) {
        if (result.getStatus() == MediaStoreEditor.Status.SUCCESS) {
            Toast.makeText(this, successMessage, Toast.LENGTH_SHORT).show();
            songsLoaded = false;
            loadSongsAndBindService();
        } else if (result.getStatus() == MediaStoreEditor.Status.NEEDS_USER_PERMISSION
                && result.getResolutionIntentSender() != null) {
            pendingMediaStoreRetry = retryAction;
            mediaPermissionLauncher.launch(
                    new IntentSenderRequest.Builder(result.getResolutionIntentSender()).build()
            );
        } else {
            String msg = result.getErrorMessage() != null ? result.getErrorMessage() : "عملیات انجام نشد.";
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        }
    }

    // آهنگ‌هایی که از گوشی پاک شده‌اند شمرده نمی‌شوند
    private int countExistingSongs(@NonNull PlaylistStorage.CustomPlaylist playlist) {
        if (songs.isEmpty()) return playlist.songIds.size();
        int count = 0;
        for (Long id : playlist.songIds) {
            if (findSongIndexById(id) >= 0) count++;
        }
        return count;
    }

    private void renderPlaylistTabs() {
        LinearLayout tabsContainer = findViewById(R.id.container_playlist_tabs);
        if (tabsContainer == null) return;
        tabsContainer.removeAllViews();

        PlaylistStorage storage = new PlaylistStorage(this);
        List<PlaylistStorage.CustomPlaylist> playlists = storage.loadPlaylists();

        // تب اصلی: همه آهنگ‌ها
        tabsContainer.addView(createPlaylistTabView("همه", activePlaylistId == null, v -> {
            activePlaylistId = null;
            applyActivePlaylistFilter();
            renderPlaylistTabs();
        }));

        // تب به ازای هر پلی‌لیست سفارشی
        for (PlaylistStorage.CustomPlaylist playlist : playlists) {
            boolean selected = playlist.id.equals(activePlaylistId);
            View tab = createPlaylistTabView(playlist.name + " (" + countExistingSongs(playlist) + ")", selected, v -> {
                activePlaylistId = playlist.id;
                applyActivePlaylistFilter();
                renderPlaylistTabs();
            });

            // نگه‌داشتن طولانی روی تب برای پخش کل پلی‌لیست یا حذف آن
            tab.setOnLongClickListener(v -> {
                showPlaylistTabOptions(playlist);
                return true;
            });

            tabsContainer.addView(tab);
        }

        // تب ساخت پلی‌لیست جدید
        tabsContainer.addView(createPlaylistTabView("+ پلی‌لیست", false, v -> showCreatePlaylistDialog()));
    }

    private View createPlaylistTabView(String label, boolean selected, View.OnClickListener onClick) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(12f);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER);
        chip.setBackgroundResource(R.drawable.bg_song_item);
        chip.setActivated(selected);
        chip.setTextColor(Color.parseColor(selected ? "#00F5FF" : "#CBD5E1"));

        int hPad = (int) (14 * getResources().getDisplayMetrics().density);
        int vPad = (int) (8 * getResources().getDisplayMetrics().density);
        chip.setPadding(hPad, vPad, hPad, vPad);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.rightMargin = (int) (8 * getResources().getDisplayMetrics().density);
        chip.setLayoutParams(lp);
        chip.setOnClickListener(onClick);
        return chip;
    }

    private void applyActivePlaylistFilter() {
        List<Song> baseList = new ArrayList<>();
        if (activePlaylistId == null) {
            baseList.addAll(songs);
        } else {
            PlaylistStorage storage = new PlaylistStorage(this);
            for (PlaylistStorage.CustomPlaylist p : storage.loadPlaylists()) {
                if (p.id.equals(activePlaylistId)) {
                    for (Long id : p.songIds) {
                        int idx = findSongIndexById(id);
                        if (idx >= 0) baseList.add(songs.get(idx));
                    }
                    break;
                }
            }
        }

        activeSongs.clear();
        activeSongs.addAll(baseList);
        songAdapter.submitList(baseList);
        if (searchInput != null && searchInput.getText().length() > 0) {
            songAdapter.filter(searchInput.getText().toString());
        }
    }

    private void showCreatePlaylistDialog() {
        EditText input = new EditText(this);
        input.setHint("نام پلی‌لیست");
        new android.app.AlertDialog.Builder(this)
                .setTitle("پلی‌لیست جدید")
                .setView(input)
                .setPositiveButton("ساخت", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    PlaylistStorage storage = new PlaylistStorage(this);
                    storage.createPlaylist(name);
                    renderPlaylistTabs();
                })
                .setNegativeButton("لغو", null)
                .show();
    }

    private void showAddToPlaylistDialog(@NonNull Song song) {
        PlaylistStorage storage = new PlaylistStorage(this);
        List<PlaylistStorage.CustomPlaylist> playlists = storage.loadPlaylists();
        if (playlists.isEmpty()) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("پلی‌لیستی وجود ندارد")
                    .setMessage("ابتدا یک پلی‌لیست جدید بسازید.")
                    .setPositiveButton("ساخت پلی‌لیست", (d, w) -> showCreatePlaylistDialog())
                    .setNegativeButton("لغو", null)
                    .show();
            return;
        }

        String[] names = new String[playlists.size()];
        for (int i = 0; i < playlists.size(); i++) names[i] = playlists.get(i).name;

        new android.app.AlertDialog.Builder(this)
                .setTitle("افزودن به پلی‌لیست")
                .setItems(names, (d, which) -> {
                    PlaylistStorage.CustomPlaylist target = playlists.get(which);
                    boolean added = storage.addSongToPlaylist(target.id, song.getId());
                    Toast.makeText(
                            this,
                            added ? "به «" + target.name + "» اضافه شد." : "قبلاً در این پلی‌لیست هست.",
                            Toast.LENGTH_SHORT
                    ).show();
                    renderPlaylistTabs();
                })
                .show();
    }

    private void showPlaylistTabOptions(@NonNull PlaylistStorage.CustomPlaylist playlist) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, pad);

        android.widget.Button playButton = new android.widget.Button(this);
        playButton.setText("▶ پخش کل پلی‌لیست");
        android.widget.Button deleteButton = new android.widget.Button(this);
        deleteButton.setText("🗑 حذف پلی‌لیست");
        deleteButton.setBackgroundResource(R.drawable.bg_neon_delete);
        box.addView(playButton);
        box.addView(deleteButton);

        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle(playlist.name)
                .setView(box)
                .create();

        playButton.setOnClickListener(v -> {
            dialog.dismiss();
            List<Song> queueSongs = new ArrayList<>();
            for (Long id : playlist.songIds) {
                int idx = findSongIndexById(id);
                if (idx >= 0) queueSongs.add(songs.get(idx));
            }
            if (!queueSongs.isEmpty() && musicService != null && startPlaybackService()) {
                musicService.setQueue(queueSongs, 0);
            }
        });
        deleteButton.setOnClickListener(v -> {
            dialog.dismiss();
            new PlaylistStorage(this).deletePlaylist(playlist.id);
            if (playlist.id.equals(activePlaylistId)) {
                activePlaylistId = null;
                applyActivePlaylistFilter();
            }
            renderPlaylistTabs();
        });
        dialog.show();
    }
}