package com.example.musicplayer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.TextView;

import java.util.ArrayList;

public class SongAllAdapter extends BaseAdapter {

    public interface OnAddClickListener {
        void onAdd(int position);
    }

    private final Context ctx;
    private final ArrayList<SongAdapter.Song> data;
    private final OnAddClickListener listener;

    public SongAllAdapter(Context ctx, ArrayList<SongAdapter.Song> data, OnAddClickListener l) {
        this.ctx = ctx;
        this.data = data;
        this.listener = l;
    }

    @Override public int getCount() { return data.size(); }
    @Override public Object getItem(int i) { return data.get(i); }
    @Override public long getItemId(int i) { return i; }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        if (convertView == null) {
            convertView = LayoutInflater.from(ctx).inflate(R.layout.song_all_item, parent, false);
        }
        TextView tvTitle = convertView.findViewById(R.id.tvTitle);
        TextView tvSub = convertView.findViewById(R.id.tvSub);
        Button btnAdd = convertView.findViewById(R.id.btnAdd);

        SongAdapter.Song s = data.get(position);
        tvTitle.setText(s.title);
        tvSub.setText("Nhạc trong máy");
        btnAdd.setOnClickListener(v -> listener.onAdd(position));
        return convertView;
    }
}
