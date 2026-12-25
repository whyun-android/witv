package com.whyun.witv.data.db;

import static org.junit.Assert.*;

import android.content.Context;
import androidx.room.Room;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.test.core.app.ApplicationProvider;

import com.whyun.witv.data.db.entity.Channel;
import com.whyun.witv.data.db.entity.ChannelSource;
import com.whyun.witv.data.db.entity.FavoriteChannel;
import com.whyun.witv.data.db.entity.M3USource;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Collections;

@RunWith(RobolectricTestRunner.class)
public class EpgMigrationTest {
    @Test
    public void version4MigrationDropsOnlyUnattributableEpgCache() {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "epg-migration-test";
        context.deleteDatabase(name);
        AppDatabase db = Room.databaseBuilder(context, AppDatabase.class, name)
                .allowMainThreadQueries().build();
        long sourceId;
        long channelId;
        try {
            sourceId = db.m3uSourceDao().insert(new M3USource("Saved source",
                    "http://example.com/list", "http://example.com/epg", 0, true));
            channelId = db.channelDao().insert(new Channel(sourceId, "same", "TV",
                    "TV", null, "Group", 0));
            db.channelSourceDao().insertAll(Collections.singletonList(
                    new ChannelSource(channelId, "http://example.com/video", 0)));
            db.favoriteChannelDao().insert(new FavoriteChannel(channelId, 0));
            // Restore the exact v4 EPG table shapes and user_version while
            // preserving the unchanged parts of the v5 schema.
            SupportSQLiteDatabase sql = db.getOpenHelper().getWritableDatabase();
            sql.execSQL("DROP TABLE epg_feeds");
            sql.execSQL("DROP TABLE epg_programs");
            sql.execSQL("DROP TABLE epg_channels");
            sql.execSQL("CREATE TABLE epg_programs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "channelTvgId TEXT, title TEXT, description TEXT, startTime INTEGER NOT NULL, endTime INTEGER NOT NULL)");
            sql.execSQL("CREATE INDEX index_epg_programs_channelTvgId ON epg_programs(channelTvgId)");
            sql.execSQL("CREATE INDEX index_epg_programs_startTime ON epg_programs(startTime)");
            sql.execSQL("CREATE TABLE epg_channels (channelId TEXT NOT NULL PRIMARY KEY, displayName TEXT)");
            sql.execSQL("CREATE INDEX index_epg_channels_displayName ON epg_channels(displayName)");
            sql.execSQL("INSERT INTO epg_channels VALUES ('same','TV')");
            sql.execSQL("INSERT INTO epg_programs (channelTvgId,title,startTime,endTime) VALUES ('same','Old',1,2)");
            sql.setVersion(4);
        } finally {
            db.close();
        }

        // Open with Room's real migration path, including schema validation.
        db = Room.databaseBuilder(context, AppDatabase.class, name)
                .addMigrations(AppDatabase.MIGRATION_4_5)
                .allowMainThreadQueries().build();
        try {
            assertEquals("Saved source", db.m3uSourceDao().getById(sourceId).name);
            assertEquals(channelId, db.channelDao().getBySource(sourceId).get(0).id);
            assertEquals("http://example.com/video", db.channelSourceDao().getByChannel(channelId).get(0).url);
            assertTrue(db.favoriteChannelDao().isFavorite(channelId));
            for (String table : new String[]{"epg_programs", "epg_channels", "epg_feeds"}) {
                try (android.database.Cursor cursor = db.getOpenHelper().getWritableDatabase()
                        .query("SELECT count(*) FROM " + table)) {
                    assertTrue(cursor.moveToFirst());
                    assertEquals(0, cursor.getInt(0));
                }
            }
        } finally {
            db.close();
            context.deleteDatabase(name);
        }
    }
}
