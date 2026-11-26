-- 社團登錄影片(目錄試聽欄位、連結欄的單支影片)的上傳資訊,用來確認是不是該季的作品
CREATE TABLE video_info (
    video_id     text        PRIMARY KEY,
    channel_id   text,                 -- null:影片已刪除或設為私人
    published_at timestamptz,
    fetched_at   timestamptz NOT NULL
);

CREATE VIEW registered_video AS
SELECT e.season, e.circle_id, e.embed_id AS video_id, 'embed' AS source, e.position
  FROM circle_embed e JOIN music_circle c USING (season, circle_id)
 WHERE e.type = 'youtube' AND e.embed_id ~ '^[A-Za-z0-9_-]{11}$'
 UNION ALL
SELECT l.season, l.circle_id, l.external_id, 'link', 1000
  FROM circle_link l JOIN music_circle c USING (season, circle_id)
 WHERE l.platform = 'youtube' AND l.kind = 'video' AND l.external_id ~ '^[A-Za-z0-9_-]{11}$';
