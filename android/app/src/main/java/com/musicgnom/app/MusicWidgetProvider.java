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
    private static final int COMPACT_WITH_VINYL = 248;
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
        updateAllWidgets(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        updateAllWidgets(context);
    }

    public static void updateAllWidgets(Context context) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        if (!UPDATE_QUEUED.compareAndSet(false, true)) return;
        WIDGET_WORKER.execute(() -> {
            UPDATE_QUEUED.set(false);
            refreshNow(appCtx);
        });
    }

    static synchronized void refreshNow(Context appCtx) {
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
    }

    static void updateCompact(Context context, AppWidgetManager manager, int[] ids) {
        updateWidgets(context, manager, ids, true);
    }

    private static void update(Context context, AppWidgetManager manager, int[] ids) {
        updateWidgets(context, manager, ids, false);
    }

    private static void updateWidgets(Context context, AppWidgetManager manager, int[] ids, boolean compact) {
        if (ids == null || ids.length == 0) return;
        hasWidgets = true;
        SharedPreferences prefs = context.getSharedPreferences(LibraryStoragePlugin.PREFS_NAME, Context.MODE_PRIVATE);
        WidgetColors colors = WidgetTheme.colors(prefs);
        String title = prefs.getString(LibraryStoragePlugin.KEY_LAST_TITLE, "");
        String trackId = prefs.getString("widget_track_id", "");
        PendingIntent like = null;
        boolean liked = false;
        if (UserTerms.accepted(context) && trackId != null && !trackId.isEmpty()) {
            Boolean state = WidgetLikeReceiver.liked(context, trackId);
            if (state != null) {
                liked = state;
                Intent command = new Intent(context, WidgetLikeReceiver.class)
                    .setData(android.net.Uri.fromParts("gnom-like", trackId, null));
                like = PendingIntent.getBroadcast(context, 204, command, FLAGS);
            }
        }
        if (title == null) title = "";

        Intent intent = new Intent(context, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open = PendingIntent.getActivity(context, 200, intent, FLAGS);
        PendingIntent prev = control(context, MediaPlaybackService.ACTION_PREV, 201);
        PendingIntent toggle = control(context, MediaPlaybackService.ACTION_PLAY_PAUSE, 202);
        PendingIntent next = control(context, MediaPlaybackService.ACTION_NEXT, 203);

        float density = context.getResources().getDisplayMetrics().density;
        for (int id : ids) {
            Bundle sizes = manager.getAppWidgetOptions(id);
            boolean locked = (sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY)
                & android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD) != 0;
            int extra = locked ? 4 : 0;
            int vinylWidth = COMPACT_WITH_VINYL + 12 + 2 * extra;
            int largeWidth = LARGE_WIDTH;
            RemoteViews large = compact ? null : render(context, true, colors, title, open, prev, toggle, next);
            RemoteViews small = render(context, false, colors, title, open, prev, toggle, next);
            RemoteViews narrow = render(context, false, colors, title, open, prev, toggle, next);
            narrow.setViewVisibility(R.id.widget_vinyl_icon, View.GONE);
            for (RemoteViews view : new RemoteViews[]{large, small, narrow}) {
                if (view == null) continue;
                view.setViewVisibility(R.id.widget_btn_like, like != null ? View.VISIBLE : View.GONE);
                view.setImageViewResource(R.id.widget_btn_like,
                    liked ? R.drawable.ic_widget_heart_filled : R.drawable.ic_widget_heart);
                view.setContentDescription(R.id.widget_btn_like,
                    context.getString(liked ? R.string.widget_unlike : R.string.widget_like));
                view.setOnClickPendingIntent(R.id.widget_btn_like, like);
                // The inner row owns the permanent margins even if a lock screen resets root padding.
                int side = Math.round(extra * density);
                view.setViewPadding(R.id.widget_root, side, 0, side, 0);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Map<SizeF, RemoteViews> variants = new java.util.LinkedHashMap<>();
                variants.put(new SizeF(1, 1), narrow);
                variants.put(new SizeF(vinylWidth, 1), small);
                if (!compact) variants.put(new SizeF(largeWidth, LARGE_HEIGHT), large);
                manager.updateAppWidget(id, new RemoteViews(variants));
            } else {
                int width = sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
                int height = sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
                int wideWidth = sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
                int wideHeight = sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
                RemoteViews portrait = !compact && width >= largeWidth && height >= LARGE_HEIGHT ? large
                    : width >= vinylWidth ? small : narrow;
                RemoteViews landscape = !compact && wideWidth >= largeWidth && wideHeight >= LARGE_HEIGHT ? large
                    : wideWidth >= vinylWidth ? small : narrow;
                manager.updateAppWidget(id, portrait == landscape ? portrait : new RemoteViews(landscape, portrait));
            }
        }
    }

    private static PendingIntent control(Context ctx, String action, int code) {
        Intent command = new Intent(ctx, MediaPlaybackService.class)
            .setAction(action).putExtra("isForegroundLaunch", true);
        return PendingIntent.getForegroundService(ctx, code, command, FLAGS);
    }

    private static RemoteViews render(Context ctx, boolean large, WidgetColors colors, String title,
                                      PendingIntent open, PendingIntent prev, PendingIntent toggle, PendingIntent next) {
        RemoteViews views = new RemoteViews(ctx.getPackageName(),
            large ? R.layout.widget_music_gnom : R.layout.widget_music_compact);
        int color = colors.getAccent();
        views.setInt(R.id.widget_base, "setColorFilter", colors.getBackground());
        views.setViewVisibility(R.id.widget_glow, colors.getGlass() ? View.VISIBLE : View.GONE);
        views.setInt(R.id.widget_glow, "setColorFilter", colors.getGlow());
        views.setInt(R.id.widget_play_fill, "setColorFilter", color);
        views.setInt(R.id.widget_label, "setColorFilter", color);
        views.setInt(R.id.widget_progress, "setColorFilter", color);
        views.setTextColor(R.id.widget_track_status, color);
        views.setViewVisibility(R.id.widget_vinyl_icon, View.VISIBLE);

        boolean playing = MediaPlaybackService.isPlayingNow;
        boolean empty = !UserTerms.accepted(ctx) || (title.isEmpty() && !playing);
        long duration = MediaPlaybackService.activeDurationMs;
        long position = MediaPlaybackService.activePositionMs;
        int level = duration > 0 ? (int) Math.min(10000L, 10000L * position / duration) : 0;
        views.setInt(R.id.widget_progress, "setImageLevel", level);

        String displayTitle = empty ? ctx.getString(R.string.app_name) : title;
        String displaySubtitle = ctx.getString(empty ? R.string.widget_empty
            : playing ? R.string.widget_playing : R.string.widget_paused);
        if (!empty) {
            int dash = title.indexOf(" - ");
            if (dash < 0) dash = title.indexOf(" — ");
            if (dash < 0) dash = title.indexOf(" – ");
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
