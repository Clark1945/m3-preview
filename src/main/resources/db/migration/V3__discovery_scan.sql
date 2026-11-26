-- 記錄掃過哪些社團,整季掃描中斷後可以接著跑
CREATE TABLE discovery_scan (
    season     text        NOT NULL,
    circle_id  bigint      NOT NULL,
    scanned_at timestamptz NOT NULL,
    PRIMARY KEY (season, circle_id)
);
