package com.example.musicplayer;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;
import androidx.media.app.NotificationCompat.MediaStyle;
import androidx.media.session.MediaButtonReceiver;
import android.support.v4.media.session.MediaSessionCompat;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Random;

public class MusicService extends Service {

    public interface Callback {
        void onPlaybackStateChanged(boolean isPlaying, String title);
        void onProgressUpdate(int currentPos, int duration);
        void onSongChanged(int index);
    }

    private final IBinder binder = new LocalBinder();
    private Callback callback;
    private MediaPlayer mediaPlayer;
    private ArrayList<SongAdapter.Song> playlist = new ArrayList<>();
    private int playingIndex = -1;
    private boolean isLoop = false, isRandom = false;
    private Handler handler = new Handler();
    private final Random random = new Random();

    private AudioManager audioManager;
    private MediaSessionCompat mediaSession;
    private NotificationReceiver notificationReceiver;
    private boolean pausedByFocusLoss = false;

    private static final String CHANNEL_ID = "MusicChannel";
    private static final int NOTI_ID = 1;

    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> {
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    pausedByFocusLoss = true;
                    mediaPlayer.pause();
                    if (callback != null) callback.onPlaybackStateChanged(false, getCurrentTitle());
                    updateNotification(getCurrentTitle(), false);
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS:
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    mediaPlayer.pause();
                    if (callback != null) callback.onPlaybackStateChanged(false, getCurrentTitle());
                    updateNotification(getCurrentTitle(), false);
                }
                pausedByFocusLoss = false;
                break;
            case AudioManager.AUDIOFOCUS_GAIN:
                if (pausedByFocusLoss && mediaPlayer != null && !mediaPlayer.isPlaying()) {
                    mediaPlayer.start();
                    if (callback != null) callback.onPlaybackStateChanged(true, getCurrentTitle());
                    updateNotification(getCurrentTitle(), true);
                    updateProgress();
                    pausedByFocusLoss = false;
                }
                break;
        }
    };

    public class LocalBinder extends Binder {
        public MusicService getService() { return MusicService.this; }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        MusicServiceHelper.setInstance(this);

        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        createNotificationChannel();
        initMediaSession();

        notificationReceiver = new NotificationReceiver();
        IntentFilter filter = new IntentFilter();
        filter.addAction("PREV");
        filter.addAction("PLAY_PAUSE");
        filter.addAction("NEXT");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(notificationReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(notificationReceiver, filter);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            MediaButtonReceiver.handleIntent(mediaSession, intent);
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) { return binder; }

    public void setCallback(Callback cb) { this.callback = cb; }

    /**
     * Cập nhật playlist mới từ MainActivity.
     * Nếu bài đang phát còn tồn tại → tìm index mới và phát tiếp.
     * Nếu bài đang phát bị xoá → dừng luôn.
     */
    public void updatePlaylist(ArrayList<SongAdapter.Song> newPlaylist) {
        if (mediaPlayer == null || playingIndex < 0 || playingIndex >= playlist.size()) {
            // Không có gì đang phát → chỉ cập nhật playlist
            this.playlist = newPlaylist;
            return;
        }

        SongAdapter.Song currentSong = playlist.get(playingIndex);
        int newIndex = -1;
        for (int i = 0; i < newPlaylist.size(); i++) {
            if (newPlaylist.get(i).uri.equals(currentSong.uri)) {
                newIndex = i;
                break;
            }
        }

        if (newIndex == -1) {
            // Bài đang phát đã bị xoá khỏi playlist → dừng hẳn
            stop();
        } else {
            // Bài đang phát vẫn còn → cập nhật index mới, playlist mới
            this.playlist = newPlaylist;
            this.playingIndex = newIndex;
            if (callback != null) {
                callback.onSongChanged(newIndex);
            }
        }
    }

    public void play(ArrayList<SongAdapter.Song> list, int index) {
        this.playlist = list;
        this.playingIndex = index;
        playCurrent();
    }

    private void playCurrent() {
        if (playingIndex < 0 || playingIndex >= playlist.size()) return;
        if (!requestAudioFocus()) return;

        if (mediaPlayer != null) {
            try { mediaPlayer.reset(); } catch (Exception ignored) {}
            mediaPlayer.release();
            mediaPlayer = null;
        }

        mediaPlayer = new MediaPlayer();
        mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .build());
        try {
            mediaPlayer.setDataSource(this, playlist.get(playingIndex).uri);
            mediaPlayer.prepare();
            mediaPlayer.start();

            String title = playlist.get(playingIndex).title;
            if (callback != null) {
                callback.onSongChanged(playingIndex);
                callback.onPlaybackStateChanged(true, title);
            }
            updateNotification(title, true);
            updateProgress();

            mediaPlayer.setOnCompletionListener(mp -> playNext(true));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void pause() {
        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            pausedByFocusLoss = false;
            if (callback != null) callback.onPlaybackStateChanged(false, getCurrentTitle());
            updateNotification(getCurrentTitle(), false);
        }
    }

    public void resume() {
        if (mediaPlayer == null) {
            if (playingIndex >= 0 && playingIndex < playlist.size()) playCurrent();
            return;
        }
        if (mediaPlayer.isPlaying()) return;

        if (!requestAudioFocus()) {
            playCurrent();
            return;
        }

        try {
            mediaPlayer.start();
            pausedByFocusLoss = false;
            if (callback != null) callback.onPlaybackStateChanged(true, getCurrentTitle());
            updateNotification(getCurrentTitle(), true);
            updateProgress();
        } catch (IllegalStateException e) {
            playCurrent();
        }
    }

    public void stop() {
        if (mediaPlayer != null) {
            try { mediaPlayer.stop(); } catch (Exception ignored) {}
            mediaPlayer.release();
            mediaPlayer = null;
        }
        playingIndex = -1;
        pausedByFocusLoss = false;
        if (callback != null) callback.onPlaybackStateChanged(false, "");
        stopForeground(true);
        abandonAudioFocus();
    }

    public void seekTo(int ms) {
        if (mediaPlayer != null) {
            try { mediaPlayer.seekTo(ms); } catch (Exception ignored) {}
        }
    }

    private void playNext(boolean auto) {
        if (playlist.isEmpty()) return;
        int nextIdx;
        if (isRandom) {
            if (playlist.size() > 1) {
                do {
                    nextIdx = random.nextInt(playlist.size());
                } while (nextIdx == playingIndex);
            } else {
                nextIdx = 0;
            }
        } else {
            nextIdx = playingIndex + 1;
            if (nextIdx >= playlist.size()) {
                if (isLoop) nextIdx = 0;
                else { stop(); return; }
            }
        }
        playingIndex = nextIdx;
        playCurrent();
    }

    public void prev() {
        if (playlist.isEmpty()) return;
        int prevIdx = playingIndex - 1;
        if (prevIdx < 0) prevIdx = isLoop ? playlist.size() - 1 : 0;
        playingIndex = prevIdx;
        playCurrent();
    }

    public void next() {
        playNext(false);
    }

    private void updateProgress() {
        if (mediaPlayer != null && callback != null) {
            try {
                callback.onProgressUpdate(mediaPlayer.getCurrentPosition(), mediaPlayer.getDuration());
            } catch (Exception ignored) {}
            handler.postDelayed(this::updateProgress, 1000);
        }
    }

    public boolean isPlaying() {
        try { return mediaPlayer != null && mediaPlayer.isPlaying(); }
        catch (Exception e) { return false; }
    }

    public int getPlayingIndex() { return playingIndex; }
    public String getCurrentTitle() {
        return (playingIndex != -1 && playingIndex < playlist.size()) ? playlist.get(playingIndex).title : "";
    }
    public void setLoopEnabled(boolean b) { isLoop = b; }
    public boolean isLoopEnabled() { return isLoop; }
    public void setRandomEnabled(boolean b) { isRandom = b; }
    public boolean isRandomEnabled() { return isRandom; }

    private boolean requestAudioFocus() {
        int result = audioManager.requestAudioFocus(
                focusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
        );
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonAudioFocus() {
        audioManager.abandonAudioFocus(focusListener);
    }

    private void initMediaSession() {
        mediaSession = new MediaSessionCompat(this, "MusicService");
        mediaSession.setActive(true);
    }

    private void updateNotification(String title, boolean isPlaying) {
        Intent intent = new Intent(this, MainActivity.class);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        PendingIntent prevIntent = PendingIntent.getBroadcast(this, 1, new Intent("PREV").setPackage(getPackageName()), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent playIntent = PendingIntent.getBroadcast(this, 2, new Intent("PLAY_PAUSE").setPackage(getPackageName()), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent nextIntent = PendingIntent.getBroadcast(this, 3, new Intent("NEXT").setPackage(getPackageName()), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText("Music Player")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(contentIntent)
                .setOngoing(isPlaying)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .addAction(android.R.drawable.ic_media_previous, "Prev", prevIntent)
                .addAction(isPlaying ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, "Play", playIntent)
                .addAction(android.R.drawable.ic_media_next, "Next", nextIntent)
                .setStyle(new MediaStyle().setMediaSession(mediaSession.getSessionToken()).setShowActionsInCompactView(0, 1, 2));

        if (mediaPlayer != null) {
            try {
                int pos = mediaPlayer.getCurrentPosition();
                int dur = mediaPlayer.getDuration();
                builder.setProgress(dur, pos, false);
                builder.setSubText(formatTime(pos) + " / " + formatTime(dur));
            } catch (Exception ignored) {}
        }

        startForeground(NOTI_ID, builder.build());
    }

    private String formatTime(int ms) {
        int sec = ms / 1000;
        return String.format(Locale.getDefault(), "%d:%02d", sec / 60, sec % 60);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel serviceChannel = new NotificationChannel(
                    CHANNEL_ID, "Music Playback", NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(serviceChannel);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (notificationReceiver != null) unregisterReceiver(notificationReceiver);
        if (mediaPlayer != null) { mediaPlayer.release(); mediaPlayer = null; }
        handler.removeCallbacksAndMessages(null);
        abandonAudioFocus();
        MusicServiceHelper.setInstance(null);
    }
}
