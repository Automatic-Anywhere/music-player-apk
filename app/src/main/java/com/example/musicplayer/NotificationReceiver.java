package com.example.musicplayer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class NotificationReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;

        MusicService service = MusicServiceHelper.getInstance();
        if (service == null) return;

        switch (action) {
            case "PREV":
                service.prev();
                break;
            case "PLAY_PAUSE":
                if (service.isPlaying()) {
                    service.pause();
                } else {
                    service.resume();
                }
                break;
            case "NEXT":
                service.next();
                break;
        }
    }
}
