package com.whyun.witv.data.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.whyun.witv.data.db.entity.EpgFeed;

@Dao
public interface EpgFeedDao {
    @Query("SELECT * FROM epg_feeds WHERE feedKey = :feedKey")
    EpgFeed get(String feedKey);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void save(EpgFeed feed);
}
