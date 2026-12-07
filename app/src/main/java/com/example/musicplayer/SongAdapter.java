package com.example.musicplayer;

public class SongAdapter {
    public static class Song {
        public String title;
        public android.net.Uri uri;
        public long duration;

        public Song(String title, android.net.Uri uri, long duration) {
            this.title = title;
            this.uri = uri;
            this.duration = duration;
        }
    }
}
