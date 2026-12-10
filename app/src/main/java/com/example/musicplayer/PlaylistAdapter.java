package com.example.musicplayer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

public class PlaylistAdapter extends BaseAdapter {

    public interface OnRemoveClickListener {
        void onRemove(int position);
    }

    private final Context ctx;
    private final ArrayList<SongAdapter.Song> data;
    private final OnRemoveClickListener listener;
    private int playingIndex = -1;

    public PlaylistAdapter(Context ctx, ArrayList<SongAdapter.Song> data, OnRemoveClickListener l) {
        this.ctx = ctx;
        this.data = data;
        this.listener = l;
    }

    public void setPlayingIndex(int idx) {
        this.playingIndex = idx;
        notifyDataSetChanged();
    }

    @Override public int getCount() { return data.size(); }
    @Override public Object getItem(int i) { return data.get(i); }
    @Override public long getItemId(int i) { return i; }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        if (convertView == null) {
            convertView = LayoutInflater.from(ctx).inflate(R.layout.song_playlist_item, parent, false);
        }
        TextView tvIndex = convertView.findViewById(R.id.tvIndex);
        TextView tvTitle = convertView.findViewById(R.id.tvTitle);
        TextView tvSub = convertView.findViewById(R.id.tvSub);
        // btnRemove giờ là TextView
        TextView btnRemove = convertView.findViewById(R.id.btnRemove);

        SongAdapter.Song s = data.get(position);
        tvIndex.setText(String.valueOf(position + 1));
        tvTitle.setText(s.title);

        if (position == playingIndex) {
            tvTitle.setTextColor(ctx.getResources().getColor(R.color.gold_playing));
            tvSub.setText("🎵 " + formatTime(s.duration));
            tvSub.setTextColor(ctx.getResources().getColor(R.color.gold_playing));
            tvIndex.setTextColor(ctx.getResources().getColor(R.color.gold_playing));
        } else {
            tvTitle.setTextColor(ctx.getResources().getColor(R.color.text_primary));
            tvSub.setText(formatTime(s.duration));
            tvSub.setTextColor(ctx.getResources().getColor(R.color.text_secondary));
            tvIndex.setTextColor(ctx.getResources().getColor(R.color.accent_light));
        }

        // Click vào nút xoá → gọi listener, KHÔNG chặn click vào item
        btnRemove.setOnClickListener(v -> listener.onRemove(position));

        return convertView;
    }

    private String formatTime(long ms) {
        if (ms <= 0) return "0:00";
        int sec = (int) (ms / 1000);
        return String.format(Locale.getDefault(), "%d:%02d", sec / 60, sec % 60);
    }
}
