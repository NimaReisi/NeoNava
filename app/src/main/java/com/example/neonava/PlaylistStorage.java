package com.example.neonava;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class PlaylistStorage {

    private static final String PREFS_NAME = "music_player_playlists";
    private static final String KEY_PLAYLISTS_JSON = "playlists_json";

    private final SharedPreferences prefs;

    public static final class CustomPlaylist {
        public final String id;
        public String name;
        public final List<Long> songIds;

        public CustomPlaylist(@NonNull String id, @NonNull String name, @NonNull List<Long> songIds) {
            this.id = id;
            this.name = name;
            this.songIds = new ArrayList<>(songIds);
        }
    }

    public PlaylistStorage(@NonNull Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @NonNull
    public List<CustomPlaylist> loadPlaylists() {
        List<CustomPlaylist> list = new ArrayList<>();
        String raw = prefs.getString(KEY_PLAYLISTS_JSON, null);
        if (raw == null || raw.trim().isEmpty()) {
            return list;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) continue;
                String id = obj.optString("id", UUID.randomUUID().toString());
                String name = obj.optString("name", "پلی‌لیست");
                List<Long> songIds = new ArrayList<>();
                JSONArray idsArr = obj.optJSONArray("songIds");
                if (idsArr != null) {
                    for (int j = 0; j < idsArr.length(); j++) {
                        songIds.add(idsArr.optLong(j));
                    }
                }
                list.add(new CustomPlaylist(id, name, songIds));
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    public void savePlaylists(@NonNull List<CustomPlaylist> playlists) {
        JSONArray array = new JSONArray();
        for (CustomPlaylist p : playlists) {
            JSONObject obj = new JSONObject();
            try {
                obj.put("id", p.id);
                obj.put("name", p.name);
                JSONArray idsArr = new JSONArray();
                for (Long songId : p.songIds) {
                    idsArr.put(songId);
                }
                obj.put("songIds", idsArr);
                array.put(obj);
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString(KEY_PLAYLISTS_JSON, array.toString()).apply();
    }

    public void createPlaylist(@NonNull String name) {
        List<CustomPlaylist> list = loadPlaylists();
        list.add(new CustomPlaylist(UUID.randomUUID().toString(), name.trim(), new ArrayList<>()));
        savePlaylists(list);
    }

    public void deletePlaylist(@NonNull String playlistId) {
        List<CustomPlaylist> list = loadPlaylists();
        list.removeIf(p -> p.id.equals(playlistId));
        savePlaylists(list);
    }

    public void removeSongFromPlaylist(@NonNull String playlistId, long songId) {
        List<CustomPlaylist> list = loadPlaylists();
        for (CustomPlaylist p : list) {
            if (p.id.equals(playlistId) && p.songIds.remove(Long.valueOf(songId))) {
                savePlaylists(list);
                return;
            }
        }
    }

    public boolean addSongToPlaylist(@NonNull String playlistId, long songId) {
        List<CustomPlaylist> list = loadPlaylists();
        for (CustomPlaylist p : list) {
            if (p.id.equals(playlistId)) {
                if (!p.songIds.contains(songId)) {
                    p.songIds.add(songId);
                    savePlaylists(list);
                    return true;
                }
                return false;
            }
        }
        return false;
    }
}