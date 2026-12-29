package com.example.neonava;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class Playlist {
    private final String id;
    private String name;
    private final boolean mainPlaylist;
    private final List<Long> songIds = new ArrayList<>();

    public Playlist(String id, String name, boolean mainPlaylist) {
        this.id = id;
        this.name = name;
        this.mainPlaylist = mainPlaylist;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public boolean isMainPlaylist() { return mainPlaylist; }

    public void setName(String name) {
        if (name != null && !name.trim().isEmpty()) {
            this.name = name.trim();
        }
    }

    public List<Long> getSongIds() {
        return Collections.unmodifiableList(songIds);
    }

    public void addSongId(long songId) {
        if (!songIds.contains(songId)) {
            songIds.add(songId);
        }
    }

    public void removeSongId(long songId) {
        songIds.remove(Long.valueOf(songId));
    }

    // مرتب‌سازی ثابت و ساده بر اساس عنوان صعودی (A -> Z / الف -> ی)
    public List<Song> sortByTitleAsc(List<Song> sourceSongs) {
        List<Song> copy = new ArrayList<>(sourceSongs);
        Collections.sort(copy, Comparator.comparing(Song::getTitle, String.CASE_INSENSITIVE_ORDER));

        songIds.clear();
        for (Song song : copy) {
            songIds.add(song.getId());
        }
        return copy;
    }
}
