package com.whyun.witv.ui;

/** Main-thread request ownership. A new playlist also invalidates outstanding tunes. */
final class InteractionRequests {
    private long playlist;
    private long tune;

    long newPlaylist() { tune++; return ++playlist; }
    long playlist() { return playlist; }
    boolean isPlaylistCurrent(long request) { return playlist == request; }
    long newTune() { return ++tune; }
    boolean isTuneCurrent(long request) { return tune == request; }
}
