package com.whyun.witv.data.repository;

import android.content.Context;
import android.util.Log;

import com.whyun.witv.data.GzipAwareStreams;
import com.whyun.witv.data.PreferenceManager;
import com.whyun.witv.data.db.AppDatabase;
import com.whyun.witv.data.db.dao.EpgChannelDao;
import com.whyun.witv.data.db.dao.EpgDao;
import com.whyun.witv.data.db.entity.EpgChannel;
import com.whyun.witv.data.db.entity.EpgProgram;
import com.whyun.witv.data.db.entity.EpgFeed;
import com.whyun.witv.data.db.entity.M3USource;
import com.whyun.witv.data.parser.EpgParser;

import org.xmlpull.v1.XmlPullParserException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Repository for EPG (Electronic Program Guide) data.
 */
public class EpgRepository {

    /** EPG 下载/解析/入库的日志 tag，失败一律走这个 tag，方便用 adb logcat 过滤。 */
    public static final String TAG = "WiTVEpg";

    // Shared across repository instances (player, settings, Web server). Fixed
    // stripes keep the lock set bounded; only a hash collision serializes two feeds.
    private static final Object[] REFRESH_LOCKS = new Object[32];
    static {
        for (int i = 0; i < REFRESH_LOCKS.length; i++) {
            REFRESH_LOCKS[i] = new Object();
        }
    }

    private final AppDatabase db;
    private final EpgDao epgDao;
    private final EpgChannelDao epgChannelDao;
    private final OkHttpClient httpClient;

    public EpgRepository(Context context) {
        this(AppDatabase.getInstance(context), new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build());
    }

    EpgRepository(AppDatabase db, OkHttpClient httpClient) {
        this.db = db;
        this.epgDao = db.epgDao();
        this.epgChannelDao = db.epgChannelDao();
        this.httpClient = httpClient;
    }

    // The exact effective URL identifies the XMLTV feed. A digest avoids
    // duplicating long URLs (possibly containing credentials) in every row.
    static String feedKey(String url) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder(64);
            for (byte b : digest) {
                key.append(Character.forDigit((b >> 4) & 0xf, 16));
                key.append(Character.forDigit(b & 0xf, 16));
            }
            return key.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private String keyForSource(long sourceId) {
        M3USource source = db.m3uSourceDao().getById(sourceId);
        return source == null || source.epgUrl == null || source.epgUrl.isEmpty()
                ? null : feedKey(source.epgUrl);
    }

    /**
     * Loads EPG data from the given URL, parses it, and saves to database.
     *
     * @param epgUrl The URL of the XMLTV EPG data
     * @throws IOException if network request or parsing fails
     */
    private void loadEpg(String epgUrl, String key) throws IOException, XmlPullParserException {
        Request request = new Request.Builder()
                .url(epgUrl)
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("Failed to fetch EPG: " + response.code());
            }
            // 公开 EPG 源基本都提供 .xml.gz；这类响应是 Content-Type: application/gzip，
            // 不带 Content-Encoding，OkHttp 不会自动解压，必须自己按魔数判断
            // 先把整包读完再解析：解析是 CPU 活（7MB 的 XMLTV 在盒子上要几十秒），
            // 边下边解会让 OkHttp 的 readTimeout 在解析间隙里超时，大源永远拉不下来。
            byte[] payload = response.body().bytes();
            try (InputStream inputStream =
                         GzipAwareStreams.maybeDecompress(new ByteArrayInputStream(payload))) {
                EpgParser.ParseResult result = new EpgParser().parseFull(inputStream);

                List<EpgChannel> channelEntities = new ArrayList<>();
                for (EpgParser.EpgChannelData ch : result.channels) {
                    EpgChannel channel = new EpgChannel(ch.channelId, ch.displayName);
                    channel.feedKey = key;
                    channelEntities.add(channel);
                }

                List<EpgProgram> entities = new ArrayList<>();
                for (EpgParser.EpgProgramData p : result.programs) {
                    EpgProgram program = new EpgProgram(
                            p.channelId,
                            p.title,
                            p.description,
                            p.startTime,
                            p.endTime
                    );
                    program.feedKey = key;
                    entities.add(program);
                }
                if (entities.isEmpty()) {
                    throw new IOException("EPG contains no programs");
                }
                // A failed parse or insert leaves the previous snapshot and
                // refresh timestamp intact. Other feed partitions are untouched.
                db.runInTransaction(() -> {
                    epgDao.deleteFeed(key);
                    epgChannelDao.deleteFeed(key);
                    epgChannelDao.insertAll(channelEntities);
                    epgDao.insertAll(entities);
                    EpgFeed feed = new EpgFeed();
                    feed.feedKey = key;
                    feed.refreshedAt = System.currentTimeMillis();
                    db.epgFeedDao().save(feed);
                });
            }
        }
    }

    /**
     * Gets current and next program for a channel.
     * First tries matching by tvgId; falls back to tvgName via XMLTV channel display-name.
     */
    public List<EpgProgram> getCurrentAndNext(long sourceId, String tvgId, String tvgName) {
        return queryPrograms(sourceId, tvgId, tvgName,
                (key, id) -> epgDao.getCurrentAndNext(key, id, System.currentTimeMillis()));
    }

    /** Gets up to limit upcoming programs for the channel's configured feed. */
    public List<EpgProgram> getUpcomingPrograms(long sourceId, String tvgId, String tvgName, int limit) {
        final int boundedLimit = Math.max(limit, 1);
        return queryPrograms(sourceId, tvgId, tvgName,
                (key, id) -> epgDao.getUpcomingPrograms(key, id, System.currentTimeMillis(), boundedLimit));
    }

    /** All overlapping programs in the given day, including already-ended ones. */
    public List<EpgProgram> getDayPrograms(long sourceId, String tvgId, String tvgName, long from, long to) {
        return queryPrograms(sourceId, tvgId, tvgName,
                (key, id) -> epgDao.getProgramsInRange(key, id, from, to));
    }

    private interface ProgramQuery {
        List<EpgProgram> query(String feedKey, String tvgId);
    }

    private List<EpgProgram> queryPrograms(long sourceId, String tvgId, String tvgName,
                                             ProgramQuery query) {
        return db.runInTransaction(() -> {
            String key = keyForSource(sourceId);
            if (key == null) {
                return Collections.emptyList();
            }
            if (tvgId != null && !tvgId.isEmpty()) {
                List<EpgProgram> programs = query.query(key, tvgId);
                if (!programs.isEmpty()) {
                    return programs;
                }
            }
            if (tvgName != null && !tvgName.isEmpty()) {
                String mappedId = epgChannelDao.findChannelIdByDisplayName(key, tvgName);
                if (mappedId != null && !mappedId.isEmpty()) {
                    return query.query(key, mappedId);
                }
            }
            return Collections.emptyList();
        });
    }

    /**
     * Deletes EPG programs that have already ended.
     */
    public void cleanOldPrograms() {
        epgDao.deleteOld(System.currentTimeMillis());
    }

    /**
     * EPG 刷新的统一入口：判断该不该刷 → 下载解析入库 → 记录结果，三件事收在一处。
     *
     * <p>两个调用方复用它：{@link ChannelRepository} 在 M3U 源加载成功后做后台自动刷新；
     * 设置页与 Web 管理页在用户手动点「刷新EPG」时强制刷新。失败一律打 {@link #TAG}
     * 的 {@link Log#w}（带 URL 和异常摘要），不再是静默的 {@code printStackTrace()}。
     *
     * @param epgUrl EPG 源地址；为空时直接跳过
     * @param force  {@code true} 时忽略节流强制刷新（用户主动触发用）；{@code false} 时按
     *               当前 EPG URL 的上次成功记录判断
     *               （未成功刷新过，或距上次成功已满 {@link PreferenceManager#EPG_AUTO_REFRESH_INTERVAL_MS}）
     * @return 刷新结果，供调用方做 Toast / JSON 反馈
     */
    public RefreshResult refreshIfStale(String epgUrl, boolean force) {
        if (epgUrl == null || epgUrl.isEmpty()) {
            return RefreshResult.skipped();
        }
        String key = feedKey(epgUrl);
        Object lock = REFRESH_LOCKS[(key.hashCode() & Integer.MAX_VALUE) % REFRESH_LOCKS.length];
        synchronized (lock) {
            try {
                EpgFeed previous = db.epgFeedDao().get(key);
                long now = System.currentTimeMillis();
                if (!force && previous != null && now >= previous.refreshedAt
                        && now - previous.refreshedAt < PreferenceManager.EPG_AUTO_REFRESH_INTERVAL_MS) {
                    return RefreshResult.skipped();
                }
                loadEpg(epgUrl, key);
                Log.i(TAG, "EPG refreshed: " + epgUrl);
                return RefreshResult.ok();
            } catch (Exception e) {
                String reason = e.getClass().getSimpleName()
                        + (e.getMessage() != null ? ": " + e.getMessage() : "");
                Log.w(TAG, "EPG refresh failed: url=" + epgUrl + ", reason=" + reason, e);
                return RefreshResult.failed(reason);
            }
        }
    }

    /**
     * EPG 刷新结果。{@code refreshed == false} 表示被节流跳过（未真正下载）。
     */
    public static final class RefreshResult {
        /** 是否真正执行了刷新（被节流跳过时为 false） */
        public final boolean refreshed;
        /** 是否成功；被跳过时视为成功（无需刷新） */
        public final boolean success;
        /** 失败原因，成功或跳过后为 null */
        public final String errorMessage;

        private RefreshResult(boolean refreshed, boolean success, String errorMessage) {
            this.refreshed = refreshed;
            this.success = success;
            this.errorMessage = errorMessage;
        }

        static RefreshResult skipped() {
            return new RefreshResult(false, true, null);
        }

        static RefreshResult ok() {
            return new RefreshResult(true, true, null);
        }

        static RefreshResult failed(String errorMessage) {
            return new RefreshResult(true, false, errorMessage);
        }
    }
}
