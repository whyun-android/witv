package com.whyun.witv.data.repository;

import static org.junit.Assert.*;

import android.content.Context;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.whyun.witv.data.db.AppDatabase;
import com.whyun.witv.data.db.entity.M3USource;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;

@RunWith(RobolectricTestRunner.class)
public class EpgRepositoryTest {
    private static final String A = "http://a.example.com/epg.xml";
    private static final String B = "http://b.example.com/epg.xml";
    private AppDatabase db;
    private long sourceA;
    private long sourceB;
    private final AtomicReference<String> bodyA = new AtomicReference<>();
    private final AtomicInteger requests = new AtomicInteger();

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries().build();
        sourceA = insertSource(A, true);
        sourceB = insertSource(B, false);
        bodyA.set(xml("A", "a-only"));
    }

    @After
    public void tearDown() {
        db.close();
    }

    private long insertSource(String url, boolean active) {
        return db.m3uSourceDao().insert(new M3USource("test",
                "http://example.com/list.m3u", url, 0L, active));
    }

    private static String xml(String title, String id) {
        // Match the formatted XMLTV used by the parser's own tests. This
        // suite tests feed persistence, not the separate compact-XML issue.
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<tv>\n"
                + "  <channel id=\"same\">\n"
                + "    <display-name>Shared TVG</display-name>\n"
                + "  </channel>\n"
                + "  <channel id=\"" + id + "\">\n"
                + "    <display-name>Same Name</display-name>\n"
                + "  </channel>\n"
                + program("same", title) + "\n" + program(id, title + " by name") + "\n</tv>";
    }

    private static String program(String id, String title) {
        return "<programme channel='" + id + "' start='20200101000000 +0000'"
                + " stop='20990101000000 +0000'><title>" + title + "</title></programme>";
    }

    private static Response response(okhttp3.Interceptor.Chain chain, String content) {
        return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body(ResponseBody.create(content, MediaType.get("application/xml")))
                .build();
    }

    private EpgRepository repository() {
        return new EpgRepository(db, new OkHttpClient.Builder().addInterceptor(chain -> {
            requests.incrementAndGet();
            return response(chain, A.equals(chain.request().url().toString())
                    ? bodyA.get() : xml("B", "b-only"));
        }).build());
    }

    @Test
    public void inactiveFeedRefreshKeepsActiveFeedAndNameMappings() {
        EpgRepository repo = repository();
        assertTrue(repo.refreshIfStale(A, false).success);
        assertTrue(repo.refreshIfStale(B, false).success);
        assertEquals("A", repo.getCurrentAndNext(sourceA, "same", null).get(0).title);
        assertEquals("B", repo.getUpcomingPrograms(sourceB, "same", null, 5).get(0).title);
        assertEquals("A by name", repo.getCurrentAndNext(sourceA, "missing", "Same Name").get(0).title);
        assertEquals("B by name", repo.getCurrentAndNext(sourceB, null, "Same Name").get(0).title);
        assertEquals("A", repo.getDayPrograms(sourceA, "same", null, 0, Long.MAX_VALUE).get(0).title);
        assertTrue(repo.getCurrentAndNext(sourceB, "a-only", null).isEmpty());

        db.m3uSourceDao().deactivateAll();
        db.m3uSourceDao().activate(sourceB);
        assertFalse(repo.refreshIfStale(B, false).refreshed);
        db.m3uSourceDao().deactivateAll();
        db.m3uSourceDao().activate(sourceA);
        assertFalse(repo.refreshIfStale(A, false).refreshed);
        assertEquals(2, requests.get());
        assertEquals("A", repo.getCurrentAndNext(sourceA, "same", null).get(0).title);
    }

    @Test
    public void changingEffectiveUrlCannotReturnOldFeed() {
        EpgRepository repo = repository();
        assertTrue(repo.refreshIfStale(A, false).success);
        M3USource row = db.m3uSourceDao().getById(sourceA);
        row.m3uEpgUrl = A;
        row.customEpgUrl = B;
        row.useCustomEpg = true;
        row.applyEffectiveEpgUrl();
        db.m3uSourceDao().update(row);
        assertTrue(repo.getCurrentAndNext(sourceA, "same", null).isEmpty());
        assertTrue(repo.refreshIfStale(B, false).success);
        assertEquals("B", repo.getCurrentAndNext(sourceA, "same", null).get(0).title);
        assertEquals("B", repo.getCurrentAndNext(sourceB, "same", null).get(0).title);
        assertTrue(repo.getCurrentAndNext(insertSource(null, false), "same", null).isEmpty());
    }

    @Test
    public void failedAndEmptyRefreshKeepSnapshotAndTimestamp() {
        EpgRepository repo = repository();
        assertTrue(repo.refreshIfStale(A, true).success);
        assertTrue(repo.refreshIfStale(B, true).success);
        long at = db.epgFeedDao().get(EpgRepository.feedKey(A)).refreshedAt;
        bodyA.set("<tv><channel id='same'><display-name>Wrong</display-name></channel></tv>");
        assertFalse(repo.refreshIfStale(A, true).success);
        bodyA.set("<tv><programme");
        assertFalse(repo.refreshIfStale(A, true).success);
        assertEquals(at, db.epgFeedDao().get(EpgRepository.feedKey(A)).refreshedAt);
        assertEquals("A by name", repo.getCurrentAndNext(sourceA, null, "Same Name").get(0).title);
        assertEquals("B", repo.getCurrentAndNext(sourceB, "same", null).get(0).title);

        // Force an insert failure after both DELETEs. The transaction must roll
        // back both tables and retain the last successful refresh time.
        db.getOpenHelper().getWritableDatabase().execSQL("CREATE TRIGGER fail_epg_insert "
                + "BEFORE INSERT ON epg_programs BEGIN SELECT RAISE(ABORT, 'test'); END");
        bodyA.set(xml("A2", "a2-only"));
        assertFalse(repo.refreshIfStale(A, true).success);
        assertEquals(at, db.epgFeedDao().get(EpgRepository.feedKey(A)).refreshedAt);
        assertEquals("A by name", repo.getCurrentAndNext(sourceA, null, "Same Name").get(0).title);
        db.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER fail_epg_insert");
        assertTrue(repo.refreshIfStale(A, true).success);
        assertEquals("A2", repo.getCurrentAndNext(sourceA, "same", null).get(0).title);
        assertTrue(repo.getCurrentAndNext(sourceA, "a-only", null).isEmpty());
        assertEquals("B", repo.getCurrentAndNext(sourceB, "same", null).get(0).title);
    }

    @Test
    public void concurrentAutomaticRefreshesOfSameFeedDownloadOnlyOnceAcrossInstances() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            requests.incrementAndGet();
            entered.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) throw new IOException("test timeout");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }
            return response(chain, xml("A", "a-only"));
        }).build();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<EpgRepository.RefreshResult> first =
                    pool.submit(() -> new EpgRepository(db, client).refreshIfStale(A, false));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            CountDownLatch secondStarted = new CountDownLatch(1);
            Future<EpgRepository.RefreshResult> second = pool.submit(() -> {
                secondStarted.countDown();
                return new EpgRepository(db, client).refreshIfStale(A, false);
            });
            assertTrue(secondStarted.await(5, TimeUnit.SECONDS));
            release.countDown();
            assertTrue(first.get(10, TimeUnit.SECONDS).success);
            EpgRepository.RefreshResult result = second.get(10, TimeUnit.SECONDS);
            assertTrue(result.success);
            assertFalse(result.refreshed);
            assertEquals(1, requests.get());
        } finally {
            release.countDown();
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }
    }
}
