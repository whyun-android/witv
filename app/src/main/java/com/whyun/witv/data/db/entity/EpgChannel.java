package com.whyun.witv.data.db.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;

@Entity(
    tableName = "epg_channels",
    primaryKeys = {"feedKey", "channelId"},
    indices = {@Index({"feedKey", "displayName"})}
)
public class EpgChannel {
    @NonNull
    public String feedKey = "";

    @NonNull
    public String channelId;

    public String displayName;

    public EpgChannel() {
        this.channelId = "";
    }

    @Ignore
    public EpgChannel(@NonNull String channelId, String displayName) {
        this.channelId = channelId;
        this.displayName = displayName;
    }
}
