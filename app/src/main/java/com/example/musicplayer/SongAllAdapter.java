package com.example.musicplayer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class SongAllAdapter extends BaseAdapter {

    public interface OnAddClickListener {
        void onAdd(int position);
    }

    private final Context ctx;
    private final ArrayList<SongAdapter.Song> data;
    private final OnAddClickListener listener;
    private final Set<String> addedUris = new HashSet<>();

    public SongAllAdapter(Context ctx, ArrayList<SongAdapter.Song> data, OnAddClickListener l) {
        this.ctx = ctx;
        this.data = data;
        this.listener = l;
    }

    public void updateAddedUris(Set<String> uris) {
        addedUris.clear();
        addedUris.addAll(uris);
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
        LinearLayout itemRoot = convertView.findViewById(R.id.itemRoot);
        TextView tvCheck = convertView.findViewById(R.id.tvCheck);
        TextView tvTitle = convertView.findViewById(R.id.tvTitle);
        TextView tvSub = convertView.findViewById(R.id.tvSub);
        Button btnAdd = convertView.findViewById(R.id.btnAdd);

        SongAdapter.Song s = data.get(position);
        tvTitle.setText(s.title);

        boolean added = addedUris.contains(s.uri.toString());
        if (added) {
            itemRoot.setBackgroundResource(R.drawable.song_item_added_bg);
            tvTitle.setTextColor(ctx.getResources().getColor(R.color.green_added));
            tvSub.setText("✓ Đã thêm • " + formatTime(s.duration));
            tvSub.setTextColor(ctx.getResources().getColor(R.color.green_added));
            tvCheck.setText("✓");
            btnAdd.setEnabled(false);
            btnAdd.setAlpha(0.3f);
        } else {
            itemRoot.setBackgroundResource(R.drawable.song_item_bg);
            tvTitle.setTextColor(ctx.getResources().getColor(R.color.text_primary));
            tvSub.setText(formatTime(s.duration));
            tvSub.setTextColor(ctx.getResources().getColor(R.color.text_secondary));
            tvCheck.setText("");
            btnAdd.setEnabled(true);
            btnAdd.setAlpha(1f);
        }

        btnAdd.setOnClickListener(v -> {
            if (!added) listener.onAdd(position);
        });
        return convertView;
    }

    private String formatTime(long ms) {
        if (ms <= 0) return "Nhạc trong máy";
        int sec = (int) (ms / 1000);
        return String.format(Locale.getDefault(), "%d:%02d", sec / 60, sec % 60);
    }
}
