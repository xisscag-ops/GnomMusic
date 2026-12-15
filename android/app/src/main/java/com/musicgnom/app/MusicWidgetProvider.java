package com.musicgnom.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.util.Log;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class MusicWidgetProvider extends AppWidgetProvider {
    public static final String KEY_ACTIVE_APPEARANCE = "active_appearance";
    private static final int LARGE_WIDTH = 240;
    private static final int LARGE_HEIGHT = 72;
    private static final int COMPACT_WITH_VINYL = 230;
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
    private static volatile boolean hasWidgets;
    private static final ExecutorService WIDGET_WORKER = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean UPDATE_QUEUED = new AtomicBoolean(false);

    static void refreshHasWidgets(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager != null) {
            int[] mainIds = manager.getAppWidgetIds(new ComponentName(context, MusicWidgetProvider.class));
            int[] compactIds = manager.getAppWidgetIds(new ComponentName(context, CompactMusicWidgetProvider.class));
            hasWidgets = (mainIds != null && mainIds.length > 0) || (compactIds != null && compactIds.length > 0);
        } else {
            hasWidgets = false;
        }
    }

    @Override
    public void onDisabled(Context context) {
        refreshHasWidgets(context);
    }

    static boolean hasActiveWidgets() { return hasWidgets; }

    static void refreshProgress(Context context) {
        if (hasWidgets) updateAllWidgets(context);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        update(context, manager, ids);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        update(context, manager, new int[] { id });
    }

    public static void updateAllWidgets(Context context) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        if (!UPDATE_QUEUED.compareAndSet(false, true)) return;
        WIDGET_WORKER.execute(() -> {
            UPDATE_QUEUED.set(false);
            AppWidgetManager manager = AppWidgetManager.getInstance(appCtx);
            if (manager == null) return;
            try {
                int[] mainIds = manager.getAppWidgetIds(new ComponentName(appCtx, MusicWidgetProvider.class));
                int[] miniIds = manager.getAppWidgetIds(new ComponentName(appCtx, CompactMusicWidgetProvider.class));
                hasWidgets = (mainIds != null && mainIds.length > 0) || (miniIds != null && miniIds.length > 0);
                if (mainIds != null && mainIds.length > 0) update(appCtx, manager, mainIds);
                if (miniIds != null && miniIds.length > 0) updateCompact(appCtx, manager, miniIds);
            } catch (RuntimeException error) {
                Log.w("MusicWidget", "Could not refresh widgets", error);
            }
        });
    }

    static void updateCompact(Context context, AppWidgetManager manager, int[] ids) {
        if (ids == null || ids.length == 0) return;
        hasWidgets = true;
        SharedPreferences prefs = context.getSharedPreferences(LibraryStoragePlugin.PREFS_NAME, Context.MODE_PRIVATE);
        String theme = prefs.getString(LibraryStoragePlugin.KEY_ACTIVE_THEME, "green");
        if (theme == null) theme = "green";
        boolean plain = "plain".equals(prefs.getString(KEY_ACTIVE_APPEARANCE, "glass"));
        String title = MediaPlaybackService.activeTitle;
        if (title == null || title.isEmpty()) title = prefs.getString(LibraryStoragePlugin.KEY_LAST_TITLE, "");
        if (title == null) title = "";

        Intent intent = new Intent(context, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open = PendingIntent.getActivity(context, 210, intent, FLAGS);
        PendingIntent prev = control(context, MediaPlaybackService.ACTION_PREV, 211);
        PendingIntent toggle = control(context, MediaPlaybackService.ACTION_PLAY_PAUSE, 212);
        PendingIntent next = control(context, MediaPlaybackService.ACTION_NEXT, 213);

        RemoteViews small = render(context, false, theme, plain, title, open, prev, toggle, next);
        RemoteViews narrow = render(context, false, theme, plain, title, open, prev, toggle, next);
        narrow.setViewVisibility(R.id.widget_vinyl_icon, View.GONE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.updateAppWidget(ids, new RemoteViews(Map.of(
                new SizeF(1, 1), narrow,
                new SizeF(COMPACT_WITH_VINYL, 1), small
            )));
        } else {
            for (int id : ids) {
                Bundle sizes = manager.getAppWidgetOptions(id);
                int width = sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
                manager.updateAppWidget(id, width >= COMPACT_WITH_VINYL ? small : narrow);
            }
        }
    }

    private static void update(Context context, AppWidgetManager manager, int[] ids) {
        if (ids == null || ids.length == 0) return;
        hasWidgets = true;
        SharedPreferences prefs = context.getSharedPreferences(LibraryStoragePlugin.PREFS_NAME, Context.MODE_PRIVATE);
        String theme = prefs.getString(LibraryStoragePlugin.KEY_ACTIVE_THEME, "green");
        if (theme == null) theme = "green";
        boolean plain = "plain".equals(prefs.getString(KEY_ACTIVE_APPEARANCE, "glass"));
        String title = MediaPlaybackService.activeTitle;
        if (title == null || title.isEmpty()) title = prefs.getString(LibraryStoragePlugin.KEY_LAST_TITLE, "");
        if (title == null) title = "";

        Intent intent = new Intent(context, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open = PendingIntent.getActivity(context, 200, intent, FLAGS);
        PendingIntent prev = control(context, MediaPlaybackService.ACTION_PREV, 201);
        PendingIntent toggle = control(context, MediaPlaybackService.ACTION_PLAY_PAUSE, 202);
        PendingIntent next = control(context, MediaPlaybackService.ACTION_NEXT, 203);

        RemoteViews large = render(context, true, theme, plain, title, open, prev, toggle, next);
        RemoteViews small = render(context, false, theme, plain, title, open, prev, toggle, next);
        RemoteViews narrow = render(context, false, theme, plain, title, open, prev, toggle, next);
        narrow.setViewVisibility(R.id.widget_vinyl_icon, View.GONE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.updateAppWidget(ids, new RemoteViews(Map.of(
                new SizeF(1, 1), narrow,
                new SizeF(COMPACT_WITH_VINYL, 1), small,
                new SizeF(LARGE_WIDTH, LARGE_HEIGHT), large
            )));
        } else {
            for (int id : ids) {
                Bundle sizes = manager.getAppWidgetOptions(id);
                int width = sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
                int height = sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
                int wideWidth = sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
                int wideHeight = sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
                RemoteViews portrait = width >= LARGE_WIDTH && height >= LARGE_HEIGHT ? large
                    : width >= COMPACT_WITH_VINYL ? small : narrow;
                RemoteViews landscape = wideWidth >= LARGE_WIDTH && wideHeight >= LARGE_HEIGHT ? large
                    : wideWidth >= COMPACT_WITH_VINYL ? small : narrow;
                manager.updateAppWidget(id, portrait == landscape ? portrait : new RemoteViews(landscape, portrait));
            }
        }
    }

    private static PendingIntent control(Context ctx, String action, int code) {
        Intent command = new Intent(ctx, MediaPlaybackService.class)
            .setAction(action).putExtra("isForegroundLaunch", true);
        return PendingIntent.getForegroundService(ctx, code, command, FLAGS);
    }

    private static RemoteViews render(Context ctx, boolean large, String theme, boolean plain, String title,
                                      PendingIntent open, PendingIntent prev, PendingIntent toggle, PendingIntent next) {
        RemoteViews views = new RemoteViews(ctx.getPackageName(),
            large ? R.layout.widget_music_gnom : R.layout.widget_music_compact);
        int background;
        int button;
        int accent;
        switch (theme) {
            case "taupe":
                background = plain ? R.drawable.widget_bg_plain_taupe : R.drawable.widget_bg_taupe;
                button = R.drawable.widget_btn_play_taupe;
                accent = plain ? R.color.widget_plain_taupe : R.color.widget_taupe;
                break;
            case "sand":
                background = plain ? R.drawable.widget_bg_plain_sand : R.drawable.widget_bg_sand;
                button = R.drawable.widget_btn_play_sand;
                accent = plain ? R.color.widget_plain_sand : R.color.widget_sand;
                break;
            case "lavender":
                background = plain ? R.drawable.widget_bg_plain_lavender : R.drawable.widget_bg_lavender;
                button = R.drawable.widget_btn_play_lavender;
                accent = plain ? R.color.widget_plain_lavender : R.color.widget_lavender;
                break;
            default:
                background = plain ? R.drawable.widget_bg_plain_green : R.drawable.widget_bg_green;
                button = R.drawable.widget_btn_play_green;
                accent = plain ? R.color.widget_plain_green : R.color.widget_green;
                break;
        }
        int color = ctx.getColor(accent);
        views.setInt(R.id.widget_root, "setBackgroundResource", background);
        views.setInt(R.id.widget_btn_play, "setBackgroundResource", button);
        views.setInt(R.id.widget_label, "setColorFilter", color);
        views.setInt(R.id.widget_progress, "setColorFilter", color);
        views.setTextColor(R.id.widget_track_status, color);
        views.setViewVisibility(R.id.widget_vinyl_icon, View.VISIBLE);

        boolean playing = MediaPlaybackService.isPlayingNow;
        boolean empty = title.isEmpty() && !playing;
        long duration = MediaPlaybackService.activeDurationMs;
        long position = MediaPlaybackService.activePositionMs;
        int level = duration > 0 ? (int) Math.min(10000L, 10000L * position / duration) : 0;
        views.setInt(R.id.widget_progress, "setImageLevel", level);

        String displayTitle = empty ? ctx.getString(R.string.app_name) : title;
        String displaySubtitle = ctx.getString(empty ? R.string.widget_empty
            : playing ? R.string.widget_playing : R.string.widget_paused);
        if (!empty) {
            int dash = title.indexOf(" - ");
            if (dash > 0 && dash + 3 < title.length()) {
                displaySubtitle = title.substring(0, dash).trim();
                displayTitle = title.substring(dash + 3).trim();
            }
        }
        views.setTextViewText(R.id.widget_track_title, displayTitle);
        views.setTextViewText(R.id.widget_track_status, displaySubtitle);
        if (large) {
            views.setInt(R.id.widget_wave, "setColorFilter", color);
            views.setViewVisibility(R.id.widget_wave, playing ? View.VISIBLE : View.GONE);
            String timeText = "";
            if (duration > 0) {
                String total = DateUtils.formatElapsedTime(duration / 1000);
                timeText = (position > 0 || playing)
                    ? DateUtils.formatElapsedTime(Math.min(position, duration) / 1000) + " / " + total
                    : total;
            }
            views.setTextViewText(R.id.widget_duration, timeText);
        }
        views.setImageViewResource(R.id.widget_btn_play, playing ? R.drawable.ic_widget_pause : R.drawable.ic_widget_play);
        views.setContentDescription(R.id.widget_btn_play, ctx.getString(empty ? R.string.widget_open
            : playing ? R.string.widget_pause : R.string.widget_play));
        views.setOnClickPendingIntent(R.id.widget_info_area, open);
        views.setOnClickPendingIntent(R.id.widget_vinyl_icon, open);
        views.setOnClickPendingIntent(R.id.widget_btn_prev, empty ? open : prev);
        views.setOnClickPendingIntent(R.id.widget_btn_play, empty ? open : toggle);
        views.setOnClickPendingIntent(R.id.widget_btn_next, empty ? open : next);
        return views;
    }
}
