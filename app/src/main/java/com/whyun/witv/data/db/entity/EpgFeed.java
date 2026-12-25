package com.whyun.witv.data.db.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Last successful replacement of a feed's cached EPG. */
@Entity(tableName = "epg_feeds")
public class EpgFeed {
    @PrimaryKey
    @NonNull
    public String feedKey = "";
    public long refreshedAt;
}
