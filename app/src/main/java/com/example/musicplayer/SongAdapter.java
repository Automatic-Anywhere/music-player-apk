package com.example.musicplayer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.ArrayList;

public class SongAdapter extends BaseAdapter {

    public static class Song {
        public String title;
        public android.net.Uri uri;
        public Song(String title, android.net.Uri uri) {
            this.title = title;
            this.uri = uri;
        }
    }

    private final Context ctx;
    private final ArrayList<Song> data;
    private int playingIndex = -1;

    public SongAdapter(Context ctx, ArrayList<Song> data) {
        this.ctx = ctx;
        this.data = data;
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
            convertView = LayoutInflater.from(ctx).inflate(R.layout.song_item, parent, false);
        }
        TextView tvIndex = convertView.findViewById(R.id.tvIndex);
        TextView tvTitle = convertView.findViewById(R.id.tvTitle);
        TextView tvSub = convertView.findViewById(R.id.tvSub);

        Song s = data.get(position);
        tvIndex.setText(String.valueOf(position + 1));
        tvTitle.setText(s.title);
        if (position == playingIndex) {
            tvSub.setText("Đang phát...");
            tvSub.setTextColor(ctx.getResources().getColor(R.color.accent_light));
        } else {
            tvSub.setText("Nhạc trong máy");
            tvSub.setTextColor(ctx.getResources().getColor(R.color.text_secondary));
        }
        return convertView;
    }
}
