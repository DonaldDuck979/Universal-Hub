package com.universalhub.app;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick-settings button (swipe down from the top): play/pause the TV. */
public class PlayPauseTile extends TileService {

    @Override
    public void onStartListening() {
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(Tile.STATE_ACTIVE);
        t.setLabel(getString(R.string.tile_play_pause));
        t.updateTile();
    }

    @Override
    public void onClick() {
        Hub hub = new Hub(this);
        new Thread(() -> {
            try {
                hub.key("Play");
            } catch (Exception e) {
                Shortcuts.toast(this, e.getMessage());
            }
        }).start();
    }
}
