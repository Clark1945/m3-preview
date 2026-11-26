-- 人工審核結果。和 video_candidate 分開存,重新掃描或資料過期都不會洗掉;只存 ID 與決定
CREATE TABLE video_review (
    season     text        NOT NULL,
    circle_id  bigint      NOT NULL,
    video_id   text        NOT NULL,
    decision   text        NOT NULL CHECK (decision IN ('ACCEPT', 'REJECT')),
    decided_at timestamptz NOT NULL,
    PRIMARY KEY (season, circle_id, video_id)
);
