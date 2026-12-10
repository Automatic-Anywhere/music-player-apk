package com.example.musicplayer;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.provider.MediaStore;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends AppCompatActivity implements MusicService.Callback {

    private static final int PICK_AUDIO = 100;
    private static final int PERM_REQ = 101;

    private MusicService musicService;
    private boolean isBound = false;

    private SeekBar seekBar;
    private TextView tvStatus, tvSubStatus, tvCurrent, tvTotal, tvAllHeader, tvPlaylistHeader, tvTimerCountdown;
    private ImageView ivDisc;
    private View discGlow, discContainer;
    private ListView lvAllSongs, lvPlaylist;
    private Button btnPlay, btnTimer, btnLoop, btnRandom, btnPrev, btnNext;

    private Handler handler = new Handler();
    private boolean isUserSeeking = false;

    private final ArrayList<SongAdapter.Song> allSongs = new ArrayList<>();
    private final ArrayList<SongAdapter.Song> playlist = new ArrayList<>();
    private SongAllAdapter allAdapter;
    private PlaylistAdapter playlistAdapter;

    private ObjectAnimator discAnimator, glowAnimator, discScaleX, discScaleY;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            MusicService.LocalBinder binder = (MusicService.LocalBinder) service;
            musicService = binder.getService();
            musicService.setCallback(MainActivity.this);
            isBound = true;

            SharedPreferences prefs = getSharedPreferences("MusicApp", MODE_PRIVATE);
            musicService.setLoopEnabled(prefs.getBoolean("loop", false));
            musicService.setRandomEnabled(prefs.getBoolean("random", false));
            updateLoopRandomState();

            if (musicService.isPlaying()) {
                onPlaybackStateChanged(true, musicService.getCurrentTitle());
                startAnimations();
            }
        }
        @Override
        public void onServiceDisconnected(ComponentName name) { isBound = false; }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Button btnPick = findViewById(R.id.btnPick);
        Button btnScan = findViewById(R.id.btnScan);
        Button btnStop = findViewById(R.id.btnStop);
        btnPlay = findViewById(R.id.btnPlay);
        btnTimer = findViewById(R.id.btnTimer);
        btnLoop = findViewById(R.id.btnLoop);
        btnRandom = findViewById(R.id.btnRandom);
        btnPrev = findViewById(R.id.btnPrev);
        btnNext = findViewById(R.id.btnNext);
        seekBar = findViewById(R.id.seekBar);
        tvStatus = findViewById(R.id.tvStatus);
        tvSubStatus = findViewById(R.id.tvSubStatus);
        tvCurrent = findViewById(R.id.tvCurrent);
        tvTotal = findViewById(R.id.tvTotal);
        tvAllHeader = findViewById(R.id.tvAllHeader);
        tvPlaylistHeader = findViewById(R.id.tvPlaylistHeader);
        tvTimerCountdown = findViewById(R.id.tvTimerCountdown);
        ivDisc = findViewById(R.id.ivDisc);
        discGlow = findViewById(R.id.discGlow);
        discContainer = findViewById(R.id.discContainer);
        lvAllSongs = findViewById(R.id.lvAllSongs);
        lvPlaylist = findViewById(R.id.lvPlaylist);

        // Cột trái: thêm bài
        allAdapter = new SongAllAdapter(this, allSongs, position -> {
            SongAdapter.Song s = allSongs.get(position);
            for (SongAdapter.Song p : playlist) {
                if (p.uri.equals(s.uri)) return;
            }
            playlist.add(s);
            playlistAdapter.notifyDataSetChanged();
            updatePlaylistHeader();
            refreshAllSongsAddedState();
            saveData();
        });
        lvAllSongs.setAdapter(allAdapter);

        // Cột phải: xoá bài
        playlistAdapter = new PlaylistAdapter(this, playlist, position -> {
            // Kiểm tra xem bài sắp xoá có đang phát không
            boolean isPlayingRemoved = (musicService != null && position == musicService.getPlayingIndex());

            // Xoá khỏi list
            playlist.remove(position);
            playlistAdapter.notifyDataSetChanged();
            updatePlaylistHeader();
            refreshAllSongsAddedState();
            saveData();

            // Đồng bộ với service
            if (musicService != null) {
                if (isPlayingRemoved) {
                    // Bài đang phát bị xoá → dừng luôn
                    musicService.stop();
                } else {
                    // Không phải bài đang phát → cập nhật lại playlist để đồng bộ index
                    musicService.updatePlaylist(playlist);
                }
            }
        });
        lvPlaylist.setAdapter(playlistAdapter);

        // Click vào item → phát bài đó
        lvPlaylist.setOnItemClickListener((parent, view, position, id) -> {
            if (musicService != null) {
                musicService.play(playlist, position);
            }
        });

        // Load dữ liệu đã lưu
        loadData();
        updatePlaylistHeader();
        refreshAllSongsAddedState();
        allAdapter.notifyDataSetChanged();
        playlistAdapter.notifyDataSetChanged();

        // Animation
        discAnimator = ObjectAnimator.ofFloat(ivDisc, "rotation", 0f, 360f);
        discAnimator.setDuration(10000);
        discAnimator.setRepeatCount(ValueAnimator.INFINITE);
        discAnimator.setInterpolator(new LinearInterpolator());

        glowAnimator = ObjectAnimator.ofFloat(discGlow, "alpha", 0.3f, 1f);
        glowAnimator.setDuration(1500);
        glowAnimator.setRepeatMode(ValueAnimator.REVERSE);
        glowAnimator.setRepeatCount(ValueAnimator.INFINITE);

        discScaleX = ObjectAnimator.ofFloat(discContainer, "scaleX", 1f, 1.15f);
        discScaleX.setDuration(500);
        discScaleX.setRepeatMode(ValueAnimator.REVERSE);
        discScaleX.setRepeatCount(ValueAnimator.INFINITE);

        discScaleY = ObjectAnimator.ofFloat(discContainer, "scaleY", 1f, 1.15f);
        discScaleY.setDuration(500);
        discScaleY.setRepeatMode(ValueAnimator.REVERSE);
        discScaleY.setRepeatCount(ValueAnimator.INFINITE);

        askPermissions();
        checkNotificationPermission();

        // Nút bấm
        btnPick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("audio/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, PICK_AUDIO);
        });

        btnScan.setOnClickListener(v -> scanSongs());

        btnPlay.setOnClickListener(v -> {
            if (musicService == null) return;
            if (musicService.isPlaying()) {
                musicService.pause();
            } else {
                if (musicService.getPlayingIndex() == -1) {
                    if (!playlist.isEmpty()) musicService.play(playlist, 0);
                } else {
                    musicService.resume();
                }
            }
        });

        btnNext.setOnClickListener(v -> {
            if (musicService != null && !playlist.isEmpty()) musicService.next();
        });

        btnPrev.setOnClickListener(v -> {
            if (musicService != null && !playlist.isEmpty()) musicService.prev();
        });

        btnStop.setOnClickListener(v -> {
            if (musicService != null) musicService.stop();
        });

        btnTimer.setOnClickListener(v -> showCustomTimerDialog());

        btnLoop.setOnClickListener(v -> {
            if (musicService != null) {
                boolean newVal = !musicService.isLoopEnabled();
                musicService.setLoopEnabled(newVal);
                saveLoopRandomState();
                updateLoopRandomState();
            }
        });

        btnRandom.setOnClickListener(v -> {
            if (musicService != null) {
                boolean newVal = !musicService.isRandomEnabled();
                musicService.setRandomEnabled(newVal);
                saveLoopRandomState();
                updateLoopRandomState();
            }
        });

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser) tvCurrent.setText(formatTime(p));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { isUserSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                if (musicService != null) musicService.seekTo(sb.getProgress());
                isUserSeeking = false;
            }
        });

        Intent serviceIntent = new Intent(this, MusicService.class);
        bindService(serviceIntent, connection, Context.BIND_AUTO_CREATE);
    }

    private void saveData() {
        SharedPreferences prefs = getSharedPreferences("MusicApp", MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        try {
            JSONArray jsonAll = new JSONArray();
            for (SongAdapter.Song s : allSongs) {
                JSONObject obj = new JSONObject();
                obj.put("title", s.title);
                obj.put("uri", s.uri.toString());
                obj.put("duration", s.duration);
                jsonAll.put(obj);
            }
            editor.putString("all_songs", jsonAll.toString());

            JSONArray jsonPlaylist = new JSONArray();
            for (SongAdapter.Song s : playlist) {
                JSONObject obj = new JSONObject();
                obj.put("title", s.title);
                obj.put("uri", s.uri.toString());
                obj.put("duration", s.duration);
                jsonPlaylist.put(obj);
            }
            editor.putString("playlist", jsonPlaylist.toString());
        } catch (Exception e) { e.printStackTrace(); }
        editor.apply();
    }

    private void loadData() {
        SharedPreferences prefs = getSharedPreferences("MusicApp", MODE_PRIVATE);
        try {
            String allJson = prefs.getString("all_songs", "[]");
            JSONArray jsonAll = new JSONArray(allJson);
            allSongs.clear();
            for (int i = 0; i < jsonAll.length(); i++) {
                JSONObject obj = jsonAll.getJSONObject(i);
                allSongs.add(new SongAdapter.Song(
                    obj.getString("title"),
                    Uri.parse(obj.getString("uri")),
                    obj.getLong("duration")
                ));
            }
        } catch (Exception e) { e.printStackTrace(); }

        try {
            String playlistJson = prefs.getString("playlist", "[]");
            JSONArray jsonPlaylist = new JSONArray(playlistJson);
            playlist.clear();
            for (int i = 0; i < jsonPlaylist.length(); i++) {
                JSONObject obj = jsonPlaylist.getJSONObject(i);
                playlist.add(new SongAdapter.Song(
                    obj.getString("title"),
                    Uri.parse(obj.getString("uri")),
                    obj.getLong("duration")
                ));
            }
        } catch (Exception e) { e.printStackTrace(); }
    }

    private void saveLoopRandomState() {
        if (musicService == null) return;
        SharedPreferences prefs = getSharedPreferences("MusicApp", MODE_PRIVATE);
        prefs.edit()
            .putBoolean("loop", musicService.isLoopEnabled())
            .putBoolean("random", musicService.isRandomEnabled())
            .apply();
    }

    private void updateLoopRandomState() {
        if (musicService == null) return;
        if (musicService.isLoopEnabled()) {
            btnLoop.setBackgroundResource(R.drawable.btn_square_active);
            btnLoop.setTextColor(ContextCompat.getColor(this, R.color.bg_dark));
        } else {
            btnLoop.setBackgroundResource(R.drawable.btn_square_secondary);
            btnLoop.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        }
        if (musicService.isRandomEnabled()) {
            btnRandom.setBackgroundResource(R.drawable.btn_square_active);
            btnRandom.setTextColor(ContextCompat.getColor(this, R.color.bg_dark));
        } else {
            btnRandom.setBackgroundResource(R.drawable.btn_square_secondary);
            btnRandom.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        }
    }

    @Override
    public void onPlaybackStateChanged(boolean isPlaying, String title) {
        runOnUiThread(() -> {
            if (isPlaying) {
                btnPlay.setText("⏸");
                tvSubStatus.setText("Đang phát");
                tvStatus.setText(title);
                startAnimations();
            } else {
                btnPlay.setText("▶");
                tvSubStatus.setText("Tạm dừng");
                pauseAnimations();
            }
            if (musicService != null) playlistAdapter.setPlayingIndex(musicService.getPlayingIndex());
        });
    }

    @Override
    public void onProgressUpdate(int currentPos, int duration) {
        runOnUiThread(() -> {
            if (!isUserSeeking && duration > 0) {
                seekBar.setMax(duration);
                seekBar.setProgress(currentPos);
                tvCurrent.setText(formatTime(currentPos));
                tvTotal.setText(formatTime(duration));
            }
        });
    }

    @Override
    public void onSongChanged(int index) {
        runOnUiThread(() -> playlistAdapter.setPlayingIndex(index));
    }

    private void startAnimations() {
        discAnimator.cancel(); discAnimator.start();
        glowAnimator.cancel(); glowAnimator.start();
        discScaleX.cancel(); discScaleX.start();
        discScaleY.cancel(); discScaleY.start();
    }

    private void pauseAnimations() {
        if (discAnimator.isStarted()) discAnimator.pause();
        if (glowAnimator.isStarted()) glowAnimator.pause();
        if (discScaleX.isStarted()) discScaleX.pause();
        if (discScaleY.isStarted()) discScaleY.pause();
    }

    private void updatePlaylistHeader() {
        tvPlaylistHeader.setText("▶ Danh sách phát (" + playlist.size() + ")");
        tvAllHeader.setText("📚 Tất cả bài hát (" + allSongs.size() + ")");
    }

    private void refreshAllSongsAddedState() {
        Set<String> addedUris = new HashSet<>();
        for (SongAdapter.Song s : playlist) addedUris.add(s.uri.toString());
        allAdapter.updateAddedUris(addedUris);
    }

    private String formatTime(int ms) {
        int sec = ms / 1000;
        return String.format(Locale.getDefault(), "%d:%02d", sec / 60, sec % 60);
    }

    private void showCustomTimerDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = getLayoutInflater().inflate(R.layout.dialog_timer, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        Button btn5 = view.findViewById(R.id.btn5);
        Button btn10 = view.findViewById(R.id.btn10);
        Button btn15 = view.findViewById(R.id.btn15);
        Button btn30 = view.findViewById(R.id.btn30);
        EditText edtCustom = view.findViewById(R.id.edtCustomTime);
        Button btnCustomStart = view.findViewById(R.id.btnCustomStart);
        Button btnCancel = view.findViewById(R.id.btnCancelTimer);

        btn5.setOnClickListener(v -> { startTimer(5 * 60 * 1000L); dialog.dismiss(); });
        btn10.setOnClickListener(v -> { startTimer(10 * 60 * 1000L); dialog.dismiss(); });
        btn15.setOnClickListener(v -> { startTimer(15 * 60 * 1000L); dialog.dismiss(); });
        btn30.setOnClickListener(v -> { startTimer(30 * 60 * 1000L); dialog.dismiss(); });

        btnCustomStart.setOnClickListener(v -> {
            String val = edtCustom.getText().toString();
            if (!val.isEmpty()) {
                try {
                    int mins = Integer.parseInt(val);
                    if (mins > 0) { startTimer(mins * 60 * 1000L); dialog.dismiss(); }
                } catch (NumberFormatException ignored) {}
            }
        });

        btnCancel.setOnClickListener(v -> { stopTimer(); dialog.dismiss(); });

        dialog.show();
    }

    private long timerEndTime = 0;
    private final Runnable timerTick = new Runnable() {
        @Override
        public void run() {
            long millisLeft = timerEndTime - System.currentTimeMillis();
            if (millisLeft <= 0) {
                tvTimerCountdown.setVisibility(View.GONE);
                btnTimer.setBackgroundResource(R.drawable.btn_outline);
                btnTimer.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.accent_light));
                if (musicService != null) musicService.pause();
                return;
            }
            int sec = (int) (millisLeft / 1000);
            tvTimerCountdown.setText(String.format(Locale.getDefault(), "⏰ %02d:%02d", sec / 60, sec % 60));
            handler.postDelayed(this, 1000);
        }
    };

    private void startTimer(long millis) {
        stopTimer();
        timerEndTime = System.currentTimeMillis() + millis;
        tvTimerCountdown.setVisibility(View.VISIBLE);
        btnTimer.setBackgroundResource(R.drawable.btn_square_active);
        btnTimer.setTextColor(ContextCompat.getColor(this, R.color.bg_dark));
        handler.post(timerTick);
    }

    private void stopTimer() {
        handler.removeCallbacks(timerTick);
        tvTimerCountdown.setVisibility(View.GONE);
        btnTimer.setBackgroundResource(R.drawable.btn_outline);
        btnTimer.setTextColor(ContextCompat.getColor(this, R.color.accent_light));
    }

    private void scanSongs() {
        if (!hasPermission()) { askPermissions(); return; }
        allSongs.clear();
        ContentResolver cr = getContentResolver();
        Uri collection = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.DURATION};

        try (Cursor c = cr.query(collection, projection, null, null, MediaStore.Audio.Media.TITLE + " ASC")) {
            if (c != null) {
                int idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
                int titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
                int durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
                while (c.moveToNext()) {
                    long id = c.getLong(idCol);
                    String title = c.getString(titleCol);
                    long duration = c.getLong(durCol);
                    Uri uri = Uri.withAppendedPath(collection, String.valueOf(id));
                    allSongs.add(new SongAdapter.Song(title, uri, duration));
                }
            }
        } catch (Exception e) { e.printStackTrace(); }

        allAdapter.notifyDataSetChanged();
        refreshAllSongsAddedState();
        updatePlaylistHeader();
        saveData();
    }

    private void checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 102);
            }
        }
    }

    private boolean hasPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED;
        } else {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
    }

    private void askPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_MEDIA_AUDIO}, PERM_REQ);
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, PERM_REQ);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_AUDIO && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            String name = uri.getLastPathSegment();
            SongAdapter.Song s = new SongAdapter.Song(name, uri, 0);
            playlist.add(s);
            playlistAdapter.notifyDataSetChanged();
            updatePlaylistHeader();
            refreshAllSongsAddedState();
            saveData();
            if (musicService != null) musicService.play(playlist, playlist.size() - 1);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isBound) unbindService(connection);
        handler.removeCallbacksAndMessages(null);
        stopTimer();
    }
}
