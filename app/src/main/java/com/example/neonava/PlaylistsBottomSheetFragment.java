package com.example.neonava;

import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.List;

public class PlaylistsBottomSheetFragment extends BottomSheetDialogFragment {

    public interface OnPlaylistActionListener {
        void onPlayPlaylist(@NonNull PlaylistStorage.CustomPlaylist playlist);
    }

    private PlaylistStorage storage;
    private LinearLayout container;
    private OnPlaylistActionListener actionListener;

    public void setOnPlaylistActionListener(@Nullable OnPlaylistActionListener listener) {
        this.actionListener = listener;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.bottom_sheet_playlists, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        storage = new PlaylistStorage(requireContext());
        container = view.findViewById(R.id.container_playlists);

        EditText nameInput = view.findViewById(R.id.et_new_playlist_name);
        Button createBtn = view.findViewById(R.id.btn_create_playlist);

        createBtn.setOnClickListener(v -> {
            String name = nameInput.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(requireContext(), "نام پلی‌لیست را وارد کنید.", Toast.LENGTH_SHORT).show();
                return;
            }
            storage.createPlaylist(name);
            nameInput.setText("");
            renderList();
        });

        renderList();
    }

    private void renderList() {
        container.removeAllViews();
        List<PlaylistStorage.CustomPlaylist> playlists = storage.loadPlaylists();

        if (playlists.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText("هنوز پلی‌لیستی نساخته‌اید.");
            empty.setTextColor(Color.parseColor("#94A3B8"));
            empty.setTextSize(13f);
            container.addView(empty);
            return;
        }

        for (PlaylistStorage.CustomPlaylist p : playlists) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.bg_song_item);
            row.setPadding(24, 16, 16, 16);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.topMargin = 10;
            row.setLayoutParams(lp);

            TextView title = new TextView(requireContext());
            title.setText(p.name + " (" + p.songIds.size() + " آهنگ)");
            title.setTextColor(Color.parseColor("#FFFFFF"));
            title.setTextSize(14f);

            Button playBtn = new Button(requireContext());
            playBtn.setText("پخش");
            playBtn.setTextSize(11f);
            playBtn.setOnClickListener(v -> {
                if (actionListener != null) {
                    actionListener.onPlayPlaylist(p);
                }
                dismiss();
            });

            Button deleteBtn = new Button(requireContext());
            deleteBtn.setText("حذف");
            deleteBtn.setTextSize(11f);
            deleteBtn.setOnClickListener(v -> {
                storage.deletePlaylist(p.id);
                renderList();
            });

            row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(playBtn);
            row.addView(deleteBtn);
            container.addView(row);
        }
    }
}
