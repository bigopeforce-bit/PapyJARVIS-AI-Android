package com.papyjarvis.al;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home-screen widget: tap to open the HUD, long-press area (via config) not needed. */
public class PapyWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context ctx, AppWidgetManager awm, int[] appWidgetIds) {
        for (int id : appWidgetIds) {
            Intent intent = new Intent(ctx, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(ctx, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            RemoteViews views = new RemoteViews(ctx.getPackageName(), R.layout.widget_papy);
            views.setOnClickPendingIntent(R.id.widget_root, pi);
            awm.updateAppWidget(id, views);
        }
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
    }
}
