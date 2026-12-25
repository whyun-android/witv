package com.whyun.witv.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class InteractionRequestsTest {
    @Test public void rapidTunesOnlyAllowLatestResult() {
        InteractionRequests requests = new InteractionRequests();
        long a = requests.newTune();
        long b = requests.newTune();
        long aAgain = requests.newTune();
        assertFalse(requests.isTuneCurrent(a));
        assertFalse(requests.isTuneCurrent(b));
        assertTrue(requests.isTuneCurrent(aAgain));
    }

    @Test public void crossDeviceSourceChangeInvalidatesOldTuneAndMenu() {
        InteractionRequests requests = new InteractionRequests();
        long oldSource = requests.newPlaylist();
        long oldTune = requests.newTune();
        long newSource = requests.newPlaylist();
        assertFalse(requests.isPlaylistCurrent(oldSource));
        assertFalse(requests.isTuneCurrent(oldTune));
        assertTrue(requests.isPlaylistCurrent(newSource));
        assertTrue(requests.isTuneCurrent(requests.newTune()));
    }
}
