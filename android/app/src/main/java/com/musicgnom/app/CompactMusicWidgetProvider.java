package com.musicgnom.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

/** Second, dedicated compact 4x1 widget ("Music Gnom · Мини") synced with app theme and playback. */
public class CompactMusicWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        MusicWidgetProvider.updateCompact(context, manager, ids);
    }

    @Override
    public void onDisabled(Context context) {
        MusicWidgetProvider.refreshHasWidgets(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        MusicWidgetProvider.updateCompact(context, manager, new int[] { id });
    }
}
