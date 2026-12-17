package com.papyjarvis.al;

import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile: one tap to start voice (or stop if a command/agent is running). */
public class PapyQuickTile extends TileService {
    @Override
    public void onClick() {
        super.onClick();
        Intent i = new Intent(this, PapyJarvisService.class);
        i.setAction(PapyJarvisService.ACTION_HEADSET_TOGGLE);
        startForegroundService(i);
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_ACTIVE);
            tile.updateTile();
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setLabel("Papy Voice");
            tile.setState(Tile.STATE_INACTIVE);
            tile.updateTile();
        }
    }
}
