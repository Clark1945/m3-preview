-- 自動找到的影片。不對 circle 設外鍵,重新匯入目錄時才不會被連帶刪除
CREATE TABLE video_candidate (
    season       text        NOT NULL,
    circle_id    bigint      NOT NULL,
    video_id     text        NOT NULL,
    title        text        NOT NULL,
    published_at timestamptz NOT NULL,
    tier         text        NOT NULL,
    signals      text        NOT NULL,
    fetched_at   timestamptz NOT NULL,
    PRIMARY KEY (season, circle_id, video_id)
);
