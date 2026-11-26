CREATE TABLE circle (
    season      text        NOT NULL,
    circle_id   bigint      NOT NULL,
    name        text        NOT NULL,
    phonetic    text,
    genre       text,
    area        text,
    number      text,
    adult       boolean     NOT NULL DEFAULT false,
    updated_at  timestamptz,
    PRIMARY KEY (season, circle_id)
);

-- 社團自己填的連結。platform 依網域判斷,不看目錄的欄位名稱
CREATE TABLE circle_link (
    season      text   NOT NULL,
    circle_id   bigint NOT NULL,
    field       text   NOT NULL,
    url         text   NOT NULL,
    platform    text   NOT NULL,
    kind        text   NOT NULL,
    external_id text,
    PRIMARY KEY (season, circle_id, field),
    FOREIGN KEY (season, circle_id) REFERENCES circle ON DELETE CASCADE
);
CREATE INDEX circle_link_platform_idx ON circle_link (platform, kind);

-- 目錄 embeds 欄位(2025 春起)
CREATE TABLE circle_embed (
    season    text   NOT NULL,
    circle_id bigint NOT NULL,
    position  int    NOT NULL,
    type      text   NOT NULL,
    embed_id  text   NOT NULL,
    PRIMARY KEY (season, circle_id, position),
    FOREIGN KEY (season, circle_id) REFERENCES circle ON DELETE CASCADE
);
