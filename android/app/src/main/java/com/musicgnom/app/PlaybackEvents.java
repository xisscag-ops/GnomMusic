package com.musicgnom.app;

final class PlaybackEvents {
    interface Listener { void changed(String command); }
    static Listener listener;
    static boolean isVisible() { return listener != null; }
    static void dispatchRemoteCommand(String command) {
        Listener current = listener;
        if (current != null) current.changed(command);
    }
    static void dispatchProgress(long position, long duration, boolean playing) { dispatchRemoteCommand("progress"); }
    static void dispatchPlaybackState(boolean playing, long position, long duration) { dispatchRemoteCommand("state"); }
    static void dispatchTrackChanged(String id, int index, boolean playing, String order) { dispatchRemoteCommand("track"); }
}
