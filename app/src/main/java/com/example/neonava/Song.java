package com.example.neonava;

import android.net.Uri;

public class Song {
    private final long id;
    private final String title;
    private final String artist;
    private final String album;
    private final long durationMs;
    private final Uri contentUri;
    private final long albumId;

    public Song(long id, String title, String artist, String album, long durationMs, Uri contentUri) {
        this(id, title, artist, album, durationMs, contentUri, -1L);
    }

    public Song(
            long id,
            String title,
            String artist,
            String album,
            long durationMs,
            Uri contentUri,
            long albumId
    ) {
        this.id = id;
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.durationMs = durationMs;
        this.contentUri = contentUri;
        this.albumId = albumId;
    }

    public long getId() { return id; }
    public String getTitle() { return title; }
    public String getArtist() { return artist; }
    public String getAlbum() { return album; }
    public long getDurationMs() { return durationMs; }
    public Uri getContentUri() { return contentUri; }
    public long getAlbumId() { return albumId; }
}
