-- 頻道訂閱數。reference 對應 circle_link.external_id。YouTube API 統計資料最多保存 30 天
CREATE TABLE youtube_channel_stats (
    reference   text        PRIMARY KEY,
    channel_id  text,                 -- null:解析不到頻道
    subscribers bigint,               -- null:頻道主隱藏或解析不到
    fetched_at  timestamptz NOT NULL
);
