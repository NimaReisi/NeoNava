package com.example.neonava;

import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LyricsBottomSheetFragment extends BottomSheetDialogFragment {

    private static final String ARG_SONG_ID = "song_id";
    private static final String ARG_TITLE = "title";
    private static final String ARG_ARTIST = "artist";

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final List<LyricsEntry> entries = new ArrayList<>();

    private long songId = -1L;
    private String songTitle = "";
    private String songArtist = "";
    private int lastActiveIndex = -1;

    private TextView titleView;
    private TextView statusView;
    private TextView contentView;
    private ScrollView scrollView;

    private final Runnable syncTicker = new Runnable() {
        @Override
        public void run() {
            syncActiveLine();
            uiHandler.postDelayed(this, 250L);
        }
    };

    private final ActivityResultLauncher<String[]> pickLrcLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null || getContext() == null) {
                    return;
                }
                Song current = getCurrentSongFromHost();
                if (current == null) {
                    return;
                }
                ioExecutor.execute(() -> {
                    boolean saved = LrcFileLoader.saveSidecarCopy(getContext(), current, uri);
                    List<LyricsEntry> loaded = saved
                            ? LrcFileLoader.loadLyricsForSong(getContext(), current)
                            : LrcFileLoader.loadFromUri(getContext(), uri);

                    uiHandler.post(() -> {
                        if (!isAdded()) return;
                        entries.clear();
                        entries.addAll(loaded);
                        lastActiveIndex = -1;
                        renderLyrics();
                        Toast.makeText(
                                getContext(),
                                entries.isEmpty() ? "متن معتبری پیدا نشد." : "متن آهنگ بارگذاری شد.",
                                Toast.LENGTH_SHORT
                        ).show();
                    });
                });
            });

    private final ActivityResultLauncher<Uri> pickFolderLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
                if (uri == null || getContext() == null) {
                    return;
                }
                getContext().getContentResolver().takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                LrcFileLoader.saveLyricsFolder(getContext(), uri);
                if (contentView != null) {
                    loadLyrics();
                }
            });

    @NonNull
    public static LyricsBottomSheetFragment newInstance(@NonNull Song song) {
        LyricsBottomSheetFragment fragment = new LyricsBottomSheetFragment();
        Bundle args = new Bundle();
        args.putLong(ARG_SONG_ID, song.getId());
        args.putString(ARG_TITLE, song.getTitle());
        args.putString(ARG_ARTIST, song.getArtist());
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle args = getArguments();
        if (args != null) {
            songId = args.getLong(ARG_SONG_ID, -1L);
            songTitle = args.getString(ARG_TITLE, "");
            songArtist = args.getString(ARG_ARTIST, "");
        }
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.bottom_sheet_lyrics, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        titleView = view.findViewById(R.id.tv_lyrics_title);
        statusView = view.findViewById(R.id.tv_lyrics_status);
        contentView = view.findViewById(R.id.tv_lyrics_content);
        scrollView = view.findViewById(R.id.scroll_lyrics);
        Button pickButton = view.findViewById(R.id.btn_pick_lrc);
        Button searchButton = view.findViewById(R.id.btn_search_lyrics);

        titleView.setText(songTitle.isEmpty() ? "متن آهنگ" : songTitle);

        pickButton.setOnClickListener(v -> pickLrcLauncher.launch(new String[]{"*/*"}));

        searchButton.setOnClickListener(v -> {
            Uri uri = LyricsEntry.buildGoogleSearchUri(songTitle, songArtist);
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        });

        view.findViewById(R.id.btn_pick_lrc_folder)
                .setOnClickListener(v -> pickFolderLauncher.launch(null));

        loadLyrics();
    }

    private void loadLyrics() {
        Song current = getCurrentSongFromHost();
        if (current == null || getContext() == null) {
            statusView.setText("آهنگی انتخاب نشده است.");
            return;
        }

        statusView.setText("در حال بارگذاری متن...");
        ioExecutor.execute(() -> {
            List<LyricsEntry> loaded = LrcFileLoader.loadLyricsForSong(getContext(), current);
            uiHandler.post(() -> {
                if (!isAdded()) return;
                entries.clear();
                entries.addAll(loaded);
                lastActiveIndex = -1;
                renderLyrics();
            });
        });
    }

    private void renderLyrics() {
        if (entries.isEmpty()) {
            statusView.setText("فایل .lrc پیدا نشد؛ می‌توانید دستی انتخاب کنید یا در گوگل بجویید.");
            contentView.setText("");
            return;
        }

        boolean timed = entries.get(0).isTimed();
        statusView.setText(timed ? "همگام‌سازی زنده با پخش" : "متن ساده (بدون زمان‌بندی)");
        syncActiveLine();
    }

    private void syncActiveLine() {
        if (!isAdded() || entries.isEmpty()) {
            return;
        }

        MusicService service = (getActivity() instanceof MainActivity)
                ? ((MainActivity) getActivity()).getMusicServiceForEffects()
                : null;

        long positionMs = service != null ? service.getCurrentPositionMs() : 0L;
        int activeIndex = LrcParser.findActiveLineIndex(entries, positionMs);

        if (activeIndex == lastActiveIndex && contentView.getText().length() > 0) {
            return;
        }
        lastActiveIndex = activeIndex;

        SpannableStringBuilder builder = new SpannableStringBuilder();
        int activeStart = 0;
        int activeEnd = 0;

        for (int i = 0; i < entries.size(); i++) {
            String line = entries.get(i).getText();
            int start = builder.length();
            builder.append(line);
            int end = builder.length();

            if (i == activeIndex) {
                activeStart = start;
                activeEnd = end;
                builder.setSpan(new ForegroundColorSpan(Color.parseColor("#00F5FF")), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                builder.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                builder.setSpan(new ForegroundColorSpan(Color.parseColor("#94A3B8")), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            if (i < entries.size() - 1) {
                builder.append("\n");
            }
        }

        contentView.setText(builder);

        if (activeIndex >= 0 && scrollView != null && contentView.getLayout() != null) {
            int lineTop = contentView.getLayout().getLineTop(activeIndex);
            int targetY = Math.max(0, lineTop - (scrollView.getHeight() / 3));
            scrollView.smoothScrollTo(0, targetY);
        }
    }

    @Nullable
    private Song getCurrentSongFromHost() {
        if (!(getActivity() instanceof MainActivity)) {
            return null;
        }
        MusicService service = ((MainActivity) getActivity()).getMusicServiceForEffects();
        if (service != null && service.getCurrentSong() != null) {
            return service.getCurrentSong();
        }
        return songId > 0 ? new Song(songId, songTitle, songArtist, "", 0L, Uri.EMPTY) : null;
    }

    @Override
    public void onStart() {
        super.onStart();
        uiHandler.post(syncTicker);
    }

    @Override
    public void onStop() {
        uiHandler.removeCallbacks(syncTicker);
        super.onStop();
    }

    @Override
    public void onDestroy() {
        uiHandler.removeCallbacksAndMessages(null);
        ioExecutor.shutdownNow();
        super.onDestroy();
    }
}