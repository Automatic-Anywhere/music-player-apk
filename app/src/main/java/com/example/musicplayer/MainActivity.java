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
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final int PICK_AUDIO = 100;
    private static final int PERM_REQ = 101;

    private MediaPlayer mediaPlayer;
    private SeekBar seekBar;
    private TextView tvStatus, tvSubStatus, tvCurrent, tvTotal, tvListHeader;
    private ImageView ivDisc;
    private ListView lvSongs;
    private Button btnPlay, btnTimer;

    private Handler handler = new Handler();
    private boolean isUserSeeking = false;
    private int playingIndex = -1;

    private final ArrayList<SongAdapter.Song> songs = new ArrayList<>();
    private SongAdapter adapter;

    // Hiệu ứng xoay đĩa
    private ObjectAnimator discAnimator;

    // Hẹn giờ
    private final Handler timerHandler = new Handler();
    private Runnable timerRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Button btnPick = findViewById(R.id.btnPick);
        Button btnScan = findViewById(R.id.btnScan);
        Button btnStop = findViewById(R.id.btnStop);
        btnPlay = findViewById(R.id.btnPlay);
        btnTimer = findViewById(R.id.btnTimer);
        seekBar = findViewById(R.id.seekBar);
        tvStatus = findViewById(R.id.tvStatus);
        tvSubStatus = findViewById(R.id.tvSubStatus);
        tvCurrent = findViewById(R.id.tvCurrent);
        tvTotal = findViewById(R.id.tvTotal);
        tvListHeader = findViewById(R.id.tvListHeader);
        ivDisc = findViewById(R.id.ivDisc);
        lvSongs = findViewById(R.id.lvSongs);

        adapter = new SongAdapter(this, songs);
        lvSongs.setAdapter(adapter);

        // Hiệu ứng xoay đĩa
        discAnimator = ObjectAnimator.ofFloat(ivDisc, "rotation", 0f, 360f);
        discAnimator.setDuration(12000);
        discAnimator.setRepeatCount(ValueAnimator.INFINITE);
        discAnimator.setInterpolator(new LinearInterpolator());

        askPermissions();

        btnPick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("audio/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, PICK_AUDIO);
        });

        btnScan.setOnClickListener(v -> scanSongs());

        lvSongs.setOnItemClickListener((parent, view, position, id) -> {
            playingIndex = position;
            adapter.setPlayingIndex(position);
            playUri(songs.get(position).uri, songs.get(position).title);
        });

        btnPlay.setOnClickListener(v -> {
            if (mediaPlayer == null) {
                Toast.makeText(this, "Chọn nhạc trước", Toast.LENGTH_SHORT).show();
                return;
            }
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                btnPlay.setText("▶");
                tvSubStatus.setText("Tạm dừng");
                if (discAnimator.isStarted()) discAnimator.pause();
            } else {
                mediaPlayer.start();
                btnPlay.setText("⏸");
                tvSubStatus.setText("Đang phát");
                if (discAnimator.isPaused()) discAnimator.resume();
                else if (!discAnimator.isStarted()) discAnimator.start();
            }
        });

        btnStop.setOnClickListener(v -> {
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
            discAnimator.cancel();
            adapter.setPlayingIndex(-1);
            playingIndex = -1;
        });

        btnTimer.setOnClickListener(v -> showTimerDialog());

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
                mediaPlayer.pause();
                btnPlay.setText("▶");
                if (discAnimator.isStarted()) discAnimator.pause();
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
        songs.clear();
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
                    songs.add(new SongAdapter.Song(title, uri));
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "Lỗi quét: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }

        adapter.notifyDataSetChanged();
        tvListHeader.setText("Danh sách nhạc (" + songs.size() + ")");
        Toast.makeText(this, "Tìm thấy " + songs.size() + " bài", Toast.LENGTH_SHORT).show();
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

            discAnimator.cancel();
            discAnimator.start();

            updateSeekBar();

            mediaPlayer.setOnCompletionListener(mp -> {
                tvSubStatus.setText("Hết bài");
                btnPlay.setText("▶");
                discAnimator.cancel();
            });
        } catch (Exception e) {
            Toast.makeText(this, "Lỗi phát: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void updateSeekBar() {
        if (mediaPlayer != null) {
            if (!isUserSeeking) {
                seekBar.setProgress(mediaPlayer.getCurrentPosition());
                tvCurrent.setText(formatTime(mediaPlayer.getCurrentPosition()));
            }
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
            playUri(uri, uri.getLastPathSegment());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mediaPlayer != null) { mediaPlayer.release(); mediaPlayer = null; }
        handler.removeCallbacksAndMessages(null);
        cancelTimer();
        if (discAnimator != null) discAnimator.cancel();
    }
}
