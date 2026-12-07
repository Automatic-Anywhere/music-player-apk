package com.example.musicplayer;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.MediaStore;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

public class MainActivity extends AppCompatActivity {

    private static final int PICK_AUDIO = 100;
    private static final int PERM_REQ = 101;

    private MediaPlayer mediaPlayer;
    private SeekBar seekBar;
    private TextView tvStatus, tvSubStatus, tvCurrent, tvTotal, tvAllHeader, tvPlaylistHeader;
    private ImageView ivDisc;
    private View discGlow, discContainer;
    private ListView lvAllSongs, lvPlaylist;
    private Button btnPlay, btnTimer, btnLoop, btnRandom;

    private Handler handler = new Handler();
    private boolean isUserSeeking = false;
    private int playingIndex = -1;

    private final ArrayList<SongAdapter.Song> allSongs = new ArrayList<>();
    private final ArrayList<SongAdapter.Song> playlist = new ArrayList<>();
    private SongAllAdapter allAdapter;
    private PlaylistAdapter playlistAdapter;

    // Trạng thái loop & random
    private boolean loopEnabled = false;
    private boolean randomEnabled = false;

    // Animation
    private ObjectAnimator discAnimator;      // xoay
    private ObjectAnimator glowAnimator;      // glow nhấp nháy
    private ObjectAnimator discScaleX;        // nổ ra nổ vào
    private ObjectAnimator discScaleY;        // nổ ra nổ vào

    // Hẹn giờ
    private final Handler timerHandler = new Handler();
    private Runnable timerRunnable;

    private final Random random = new Random();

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
        seekBar = findViewById(R.id.seekBar);
        tvStatus = findViewById(R.id.tvStatus);
        tvSubStatus = findViewById(R.id.tvSubStatus);
        tvCurrent = findViewById(R.id.tvCurrent);
        tvTotal = findViewById(R.id.tvTotal);
        tvAllHeader = findViewById(R.id.tvAllHeader);
        tvPlaylistHeader = findViewById(R.id.tvPlaylistHeader);
        ivDisc = findViewById(R.id.ivDisc);
        discGlow = findViewById(R.id.discGlow);
        discContainer = findViewById(R.id.discContainer);
        lvAllSongs = findViewById(R.id.lvAllSongs);
        lvPlaylist = findViewById(R.id.lvPlaylist);

        // Adapter cột trái
        allAdapter = new SongAllAdapter(this, allSongs, position -> {
            SongAdapter.Song s = allSongs.get(position);
            for (SongAdapter.Song p : playlist) {
                if (p.uri.equals(s.uri)) {
                    Toast.makeText(this, "Bài này đã có trong danh sách phát", Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            playlist.add(s);
            playlistAdapter.notifyDataSetChanged();
            updatePlaylistHeader();
            refreshAllSongsAddedState();
            Toast.makeText(this, "Đã thêm: " + s.title, Toast.LENGTH_SHORT).show();
        });
        lvAllSongs.setAdapter(allAdapter);

        // Adapter cột phải
        playlistAdapter = new PlaylistAdapter(this, playlist, position -> {
            SongAdapter.Song removed = playlist.remove(position);
            playlistAdapter.notifyDataSetChanged();
            updatePlaylistHeader();

            if (position == playingIndex) {
                stopPlayback();
            } else if (position < playingIndex) {
                playingIndex--;
                playlistAdapter.setPlayingIndex(playingIndex);
            }
            refreshAllSongsAddedState();
            Toast.makeText(this, "Đã xoá: " + removed.title, Toast.LENGTH_SHORT).show();
        });
        lvPlaylist.setAdapter(playlistAdapter);

        lvPlaylist.setOnItemClickListener((parent, view, position, id) -> {
            playingIndex = position;
            playlistAdapter.setPlayingIndex(position);
            playUri(playlist.get(position).uri, playlist.get(position).title);
        });

        // ============ ANIMATION ============
        // Xoay đĩa
        discAnimator = ObjectAnimator.ofFloat(ivDisc, "rotation", 0f, 360f);
        discAnimator.setDuration(10000);
        discAnimator.setRepeatCount(ValueAnimator.INFINITE);
        discAnimator.setInterpolator(new LinearInterpolator());

        // Glow nhấp nháy
        glowAnimator = ObjectAnimator.ofFloat(discGlow, "alpha", 0.3f, 1f);
        glowAnimator.setDuration(1500);
        glowAnimator.setRepeatMode(ValueAnimator.REVERSE);
        glowAnimator.setRepeatCount(ValueAnimator.INFINITE);

        // HIỆU ỨNG NỔ RA / NỔ VÀO (scale 1.0 -> 1.08 -> 1.0)
        discScaleX = ObjectAnimator.ofFloat(discContainer, "scaleX", 1f, 1.08f);
        discScaleX.setDuration(700);
        discScaleX.setRepeatMode(ValueAnimator.REVERSE);
        discScaleX.setRepeatCount(ValueAnimator.INFINITE);

        discScaleY = ObjectAnimator.ofFloat(discContainer, "scaleY", 1f, 1.08f);
        discScaleY.setDuration(700);
        discScaleY.setRepeatMode(ValueAnimator.REVERSE);
        discScaleY.setRepeatCount(ValueAnimator.INFINITE);

        askPermissions();

        // ============ NÚT ============
        btnPick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("audio/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, PICK_AUDIO);
        });

        btnScan.setOnClickListener(v -> scanSongs());

        // ▶/⏸ : nếu chưa có bài đang phát, tự phát bài đầu tiên trong playlist
        btnPlay.setOnClickListener(v -> {
            if (mediaPlayer == null) {
                if (playlist.isEmpty()) {
                    Toast.makeText(this, "Danh sách phát trống. Hãy thêm bài hát!", Toast.LENGTH_SHORT).show();
                    return;
                }
                int idx = randomEnabled ? random.nextInt(playlist.size()) : 0;
                playingIndex = idx;
                playlistAdapter.setPlayingIndex(idx);
                playUri(playlist.get(idx).uri, playlist.get(idx).title);
                return;
            }
            if (mediaPlayer.isPlaying()) {
                pausePlayback();
            } else {
                resumePlayback();
            }
        });

        btnStop.setOnClickListener(v -> stopPlayback());

        btnTimer.setOnClickListener(v -> showTimerDialog());

        // Nút LOOP
        btnLoop.setOnClickListener(v -> {
            loopEnabled = !loopEnabled;
            if (loopEnabled) {
                btnLoop.setBackgroundResource(R.drawable.btn_loop_active);
                Toast.makeText(this, "🔁 Bật vòng lặp", Toast.LENGTH_SHORT).show();
            } else {
                btnLoop.setBackgroundResource(R.drawable.btn_secondary);
                Toast.makeText(this, "🔁 Tắt vòng lặp", Toast.LENGTH_SHORT).show();
            }
        });

        // Nút RANDOM
        btnRandom.setOnClickListener(v -> {
            randomEnabled = !randomEnabled;
            if (randomEnabled) {
                btnRandom.setBackgroundResource(R.drawable.btn_loop_active);
                Toast.makeText(this, "🔀 Bật phát ngẫu nhiên", Toast.LENGTH_SHORT).show();
            } else {
                btnRandom.setBackgroundResource(R.drawable.btn_secondary);
                Toast.makeText(this, "🔀 Tắt phát ngẫu nhiên", Toast.LENGTH_SHORT).show();
            }
        });

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser) tvCurrent.setText(formatTime(p));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { isUserSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                if (mediaPlayer != null) mediaPlayer.seekTo(sb.getProgress());
                isUserSeeking = false;
            }
        });
    }

    // ============ AUTO NEXT ============
    private void playNextAuto() {
        if (playlist.isEmpty()) return;

        int nextIdx;
        if (randomEnabled) {
            nextIdx = random.nextInt(playlist.size());
        } else {
            nextIdx = playingIndex + 1;
            if (nextIdx >= playlist.size()) {
                if (loopEnabled) {
                    nextIdx = 0;
                } else {
                    // hết bài, dừng lại
                    stopPlayback();
                    tvSubStatus.setText("Hết danh sách phát");
                    return;
                }
            }
        }

        playingIndex = nextIdx;
        playlistAdapter.setPlayingIndex(nextIdx);
        playUri(playlist.get(nextIdx).uri, playlist.get(nextIdx).title);
    }

    // ============ ĐIỀU KHIỂN PHÁT ============
    private void pausePlayback() {
        if (mediaPlayer != null) mediaPlayer.pause();
        btnPlay.setText("▶");
        tvSubStatus.setText("Tạm dừng");
        pauseAnimations();
    }

    private void resumePlayback() {
        if (mediaPlayer != null) mediaPlayer.start();
        btnPlay.setText("⏸");
        tvSubStatus.setText("Đang phát");
        resumeAnimations();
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

    private void resumeAnimations() {
        if (discAnimator.isPaused()) discAnimator.resume();
        else if (!discAnimator.isStarted()) discAnimator.start();
        if (glowAnimator.isPaused()) glowAnimator.resume();
        else if (!glowAnimator.isStarted()) glowAnimator.start();
        if (discScaleX.isPaused()) discScaleX.resume();
        else if (!discScaleX.isStarted()) discScaleX.start();
        if (discScaleY.isPaused()) discScaleY.resume();
        else if (!discScaleY.isStarted()) discScaleY.start();
    }

    private void stopAnimations() {
        discAnimator.cancel();
        glowAnimator.cancel();
        discScaleX.cancel();
        discScaleY.cancel();
        discContainer.setScaleX(1f);
        discContainer.setScaleY(1f);
    }

    private void updatePlaylistHeader() {
        tvPlaylistHeader.setText("▶ Danh sách phát (" + playlist.size() + ")");
    }

    private void refreshAllSongsAddedState() {
        Set<String> addedUris = new HashSet<>();
        for (SongAdapter.Song s : playlist) addedUris.add(s.uri.toString());
        allAdapter.updateAddedUris(addedUris);
    }

    private void stopPlayback() {
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            mediaPlayer.release();
            mediaPlayer = null;
        }
        tvStatus.setText("Chưa chọn bài hát");
        tvSubStatus.setText("Đã dừng");
        btnPlay.setText("▶");
        seekBar.setProgress(0);
        tvCurrent.setText("0:00");
        tvTotal.setText("0:00");
        stopAnimations();
        playingIndex = -1;
        playlistAdapter.setPlayingIndex(-1);
    }

    // ===== HẸN GIỜ =====
    private void showTimerDialog() {
        final String[] options = {"5 phút", "10 phút", "15 phút", "30 phút", "60 phút", "Huỷ hẹn giờ"};
        new AlertDialog.Builder(this)
                .setTitle("⏰ Hẹn giờ tắt nhạc")
                .setItems(options, (dialog, which) -> {
                    if (which == options.length - 1) {
                        cancelTimer();
                        Toast.makeText(this, "Đã huỷ hẹn giờ", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    int[] minutes = {5, 10, 15, 30, 60};
                    startTimer(minutes[which]);
                })
                .show();
    }

    private void startTimer(int minutes) {
        cancelTimer();
        timerRunnable = () -> {
            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                pausePlayback();
            }
            tvSubStatus.setText("Đã tắt theo hẹn giờ");
            btnTimer.setText("⏰");
            Toast.makeText(this, "Hết giờ - tắt nhạc", Toast.LENGTH_LONG).show();
        };
        timerHandler.postDelayed(timerRunnable, minutes * 60L * 1000L);
        btnTimer.setText("⏰ " + minutes + "p");
        Toast.makeText(this, "Sẽ tắt sau " + minutes + " phút", Toast.LENGTH_SHORT).show();
    }

    private void cancelTimer() {
        if (timerRunnable != null) {
            timerHandler.removeCallbacks(timerRunnable);
            timerRunnable = null;
        }
        if (btnTimer != null) btnTimer.setText("⏰");
    }

    // ===== QUÉT NHẠC =====
    private void scanSongs() {
        if (!hasPermission()) { askPermissions(); return; }
        allSongs.clear();
        playingIndex = -1;

        ContentResolver cr = getContentResolver();
        Uri collection = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;

        String[] projection = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE};

        try (Cursor c = cr.query(collection, projection, null, null,
                MediaStore.Audio.Media.TITLE + " ASC")) {
            if (c != null) {
                int idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
                int titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
                while (c.moveToNext()) {
                    long id = c.getLong(idCol);
                    String title = c.getString(titleCol);
                    Uri uri = Uri.withAppendedPath(collection, String.valueOf(id));
                    allSongs.add(new SongAdapter.Song(title, uri));
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "Lỗi quét: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }

        allAdapter.notifyDataSetChanged();
        refreshAllSongsAddedState();
        tvAllHeader.setText("📚 Tất cả bài hát (" + allSongs.size() + ")");
        Toast.makeText(this, "Tìm thấy " + allSongs.size() + " bài", Toast.LENGTH_SHORT).show();
    }

    // ===== PHÁT NHẠC =====
    private void playUri(Uri uri, String name) {
        if (mediaPlayer != null) { mediaPlayer.release(); mediaPlayer = null; }
        try {
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(this, uri);
            mediaPlayer.prepare();
            mediaPlayer.start();

            tvStatus.setText(name);
            tvSubStatus.setText("Đang phát");
            btnPlay.setText("⏸");
            seekBar.setMax(mediaPlayer.getDuration());
            tvTotal.setText(formatTime(mediaPlayer.getDuration()));

            startAnimations();
            updateSeekBar();

            // KHI HẾT BÀI → TỰ ĐỘNG CHUYỂN BÀI
            mediaPlayer.setOnCompletionListener(mp -> playNextAuto());
        } catch (Exception e) {
            Toast.makeText(this, "Lỗi phát: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void updateSeekBar() {
        if (mediaPlayer != null && !isUserSeeking) {
            seekBar.setProgress(mediaPlayer.getCurrentPosition());
            tvCurrent.setText(formatTime(mediaPlayer.getCurrentPosition()));
        }
        handler.postDelayed(this::updateSeekBar, 500);
    }

    private String formatTime(int ms) {
        int sec = ms / 1000;
        return String.format(Locale.getDefault(), "%d:%02d", sec / 60, sec % 60);
    }

    // ===== PERMISSIONS =====
    private boolean hasPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
        } else {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
    }

    private void askPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_MEDIA_AUDIO}, PERM_REQ);
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, PERM_REQ);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_AUDIO && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            String name = uri.getLastPathSegment();
            SongAdapter.Song s = new SongAdapter.Song(name, uri);
            playlist.add(s);
            playlistAdapter.notifyDataSetChanged();
            updatePlaylistHeader();
            refreshAllSongsAddedState();
            playingIndex = playlist.size() - 1;
            playlistAdapter.setPlayingIndex(playingIndex);
            playUri(uri, name);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mediaPlayer != null) { mediaPlayer.release(); mediaPlayer = null; }
        handler.removeCallbacksAndMessages(null);
        cancelTimer();
        stopAnimations();
    }
}
