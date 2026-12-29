package com.example.neonava;

import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SongAdapter extends RecyclerView.Adapter<SongAdapter.SongViewHolder> {

    public interface OnSongClickListener {
        void onSongClick(@NonNull Song song, int position);
    }

    public interface OnSongMoreClickListener {
        void onSongMoreClick(@NonNull Song song, int position, @NonNull View anchor);
    }

    private final List<Song> allItems = new ArrayList<>();
    private final List<Song> items = new ArrayList<>();
    private final OnSongClickListener listener;
    private final OnSongMoreClickListener moreClickListener;
    private long currentPlayingSongId = -1L;

    public SongAdapter(@NonNull OnSongClickListener listener) {
        this(listener, null);
    }

    public SongAdapter(
            @NonNull OnSongClickListener listener,
            OnSongMoreClickListener moreClickListener
    ) {
        this.listener = listener;
        this.moreClickListener = moreClickListener;
    }

    public void submitList(@NonNull List<Song> newSongs) {
        allItems.clear();
        allItems.addAll(newSongs);
        items.clear();
        items.addAll(newSongs);
        notifyDataSetChanged();
    }

    public void filter(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        items.clear();
        if (q.isEmpty()) {
            items.addAll(allItems);
        } else {
            for (Song s : allItems) {
                String title = s.getTitle() != null ? s.getTitle().toLowerCase(Locale.ROOT) : "";
                String artist = s.getArtist() != null ? s.getArtist().toLowerCase(Locale.ROOT) : "";
                String album = s.getAlbum() != null ? s.getAlbum().toLowerCase(Locale.ROOT) : "";
                if (title.contains(q) || artist.contains(q) || album.contains(q)) {
                    items.add(s);
                }
            }
        }
        notifyDataSetChanged();
    }

    public void setCurrentPlayingSongId(long songId) {
        if (currentPlayingSongId == songId) {
            return;
        }
        long previousId = currentPlayingSongId;
        currentPlayingSongId = songId;
        notifySongChanged(previousId);
        notifySongChanged(songId);
    }

    private void notifySongChanged(long songId) {
        if (songId == -1L) {
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).getId() == songId) {
                notifyItemChanged(i);
                return;
            }
        }
    }

    @NonNull
    @Override
    public SongViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_song, parent, false);
        return new SongViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull SongViewHolder holder, int position) {
        Song song = items.get(position);
        boolean isPlaying = song.getId() == currentPlayingSongId;
        holder.bind(song, isPlaying);

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos == RecyclerView.NO_POSITION) return;
            listener.onSongClick(items.get(pos), pos);
        });

        holder.moreButton.setVisibility(moreClickListener != null ? View.VISIBLE : View.GONE);
        holder.moreButton.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || moreClickListener == null) return;
            moreClickListener.onSongMoreClick(items.get(pos), pos, v);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class SongViewHolder extends RecyclerView.ViewHolder {
        private final ImageView coverImage;
        private final TextView titleText;
        private final TextView artistText;
        private final TextView durationText;
        private final ImageButton moreButton;
        private final ColorStateList defaultTitleColors;
        private final int activeTitleColor;

        SongViewHolder(@NonNull View itemView) {
            super(itemView);
            coverImage = itemView.findViewById(R.id.iv_item_cover);
            titleText = itemView.findViewById(R.id.tv_item_title);
            artistText = itemView.findViewById(R.id.tv_item_artist);
            durationText = itemView.findViewById(R.id.tv_item_duration);
            moreButton = itemView.findViewById(R.id.btn_more);

            defaultTitleColors = titleText.getTextColors();
            TypedValue value = new TypedValue();
            if (itemView.getContext().getTheme().resolveAttribute(
                    android.R.attr.colorAccent, value, true
            )) {
                activeTitleColor = value.data;
            } else {
                activeTitleColor = ContextCompat.getColor(
                        itemView.getContext(), android.R.color.holo_blue_light
                );
            }
        }

        void bind(@NonNull Song song, boolean isPlaying) {
            ArtworkLoader.loadInto(itemView.getContext(), song, song.getAlbumId(), coverImage);
            titleText.setText(song.getTitle());
            artistText.setText(song.getArtist());
            durationText.setText(formatDuration(song.getDurationMs()));
            if (isPlaying) {
                titleText.setTextColor(activeTitleColor);
            } else if (defaultTitleColors != null) {
                titleText.setTextColor(defaultTitleColors);
            }
            itemView.setAlpha(1.0f);
            itemView.setActivated(isPlaying);
        }

        @NonNull
        private static String formatDuration(long durationMs) {
            long totalSeconds = Math.max(0L, durationMs / 1000L);
            long minutes = totalSeconds / 60L;
            long seconds = totalSeconds % 60L;
            return String.format(Locale.US, "%d:%02d", minutes, seconds);
        }
    }
}
