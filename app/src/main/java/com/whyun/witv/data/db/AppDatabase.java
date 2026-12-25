package com.whyun.witv.data.db;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.whyun.witv.data.db.dao.ChannelDao;
import com.whyun.witv.data.db.dao.ChannelSourceDao;
import com.whyun.witv.data.db.dao.EpgChannelDao;
import com.whyun.witv.data.db.dao.EpgDao;
import com.whyun.witv.data.db.dao.EpgFeedDao;
import com.whyun.witv.data.db.dao.FavoriteChannelDao;
import com.whyun.witv.data.db.dao.M3USourceDao;
import com.whyun.witv.data.db.entity.Channel;
import com.whyun.witv.data.db.entity.ChannelSource;
import com.whyun.witv.data.db.entity.EpgChannel;
import com.whyun.witv.data.db.entity.EpgProgram;
import com.whyun.witv.data.db.entity.EpgFeed;
import com.whyun.witv.data.db.entity.FavoriteChannel;
import com.whyun.witv.data.db.entity.M3USource;

@Database(
    entities = {M3USource.class, Channel.class, ChannelSource.class, EpgProgram.class, FavoriteChannel.class, EpgChannel.class, EpgFeed.class},
    version = 5,
    exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {
    private static volatile AppDatabase INSTANCE;

    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS `favorite_channels` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`channelId` INTEGER NOT NULL, " +
                    "`addedAt` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`channelId`) REFERENCES `channels`(`id`) ON DELETE CASCADE)");
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_favorite_channels_channelId` ON `favorite_channels` (`channelId`)");
        }
    };

    static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS `epg_channels` (" +
                    "`channelId` TEXT NOT NULL, " +
                    "`displayName` TEXT, " +
                    "PRIMARY KEY(`channelId`))");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_epg_channels_displayName` ON `epg_channels` (`displayName`)");
        }
    };

    /**
     * EPG 地址拆成「直播源内 / 自定义」两份 + 切换开关。旧版只有一个 epgUrl，分不清是 M3U 写的还是用户填的，
     * 两边都先存一份：下次刷新直播源会把 m3uEpgUrl 换成真正的 x-tvg-url，用户原来填的仍留在 customEpgUrl 里可以切回去。
     */
    static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `m3u_sources` ADD COLUMN `m3uEpgUrl` TEXT");
            database.execSQL("ALTER TABLE `m3u_sources` ADD COLUMN `customEpgUrl` TEXT");
            database.execSQL("ALTER TABLE `m3u_sources` ADD COLUMN `useCustomEpg` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("UPDATE `m3u_sources` SET `m3uEpgUrl` = `epgUrl`, `customEpgUrl` = `epgUrl`");
        }
    };

    // The old global EPG cache may belong to any playlist. It cannot be safely
    // assigned to a feed. Rebuild only derived EPG data; keep channels, sources
    // and favorites so the app can continue using cached playlists.
    static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("DROP TABLE `epg_programs`");
            database.execSQL("DROP TABLE `epg_channels`");
            database.execSQL("CREATE TABLE `epg_programs` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`feedKey` TEXT NOT NULL, `channelTvgId` TEXT, `title` TEXT, " +
                    "`description` TEXT, `startTime` INTEGER NOT NULL, `endTime` INTEGER NOT NULL)");
            database.execSQL("CREATE INDEX `index_epg_programs_feedKey_channelTvgId_startTime` " +
                    "ON `epg_programs` (`feedKey`, `channelTvgId`, `startTime`)");
            database.execSQL("CREATE INDEX `index_epg_programs_startTime` ON `epg_programs` (`startTime`)");
            database.execSQL("CREATE TABLE `epg_channels` (" +
                    "`feedKey` TEXT NOT NULL, `channelId` TEXT NOT NULL, `displayName` TEXT, " +
                    "PRIMARY KEY(`feedKey`, `channelId`))");
            database.execSQL("CREATE INDEX `index_epg_channels_feedKey_displayName` " +
                    "ON `epg_channels` (`feedKey`, `displayName`)");
            database.execSQL("CREATE TABLE `epg_feeds` (" +
                    "`feedKey` TEXT NOT NULL, `refreshedAt` INTEGER NOT NULL, PRIMARY KEY(`feedKey`))");
        }
    };

    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                        context.getApplicationContext(),
                        AppDatabase.class,
                        "witv_database"
                    )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build();
                }
            }
        }
        return INSTANCE;
    }

    public abstract M3USourceDao m3uSourceDao();
    public abstract ChannelDao channelDao();
    public abstract ChannelSourceDao channelSourceDao();
    public abstract EpgDao epgDao();
    public abstract EpgFeedDao epgFeedDao();
    public abstract EpgChannelDao epgChannelDao();
    public abstract FavoriteChannelDao favoriteChannelDao();
}
