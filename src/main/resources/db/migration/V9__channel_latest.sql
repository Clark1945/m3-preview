-- 找不到本季影片的社團,改播頻道最新的一支。YouTube API 資料最多保存 30 天
CREATE TABLE channel_latest (
    channel_id   text        PRIMARY KEY,
    video_id     text,                 -- null:頻道沒有可用的公開影片
    title        text,
    published_at timestamptz,
    fetched_at   timestamptz NOT NULL
);
