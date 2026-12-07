package com.example.musicplayer;

public class MusicServiceHelper {
    private static MusicService instance;
    public static void setInstance(MusicService service) { instance = service; }
    public static MusicService getInstance() { return instance; }
}
