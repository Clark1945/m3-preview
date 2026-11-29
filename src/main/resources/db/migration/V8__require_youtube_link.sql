-- 本站收錄範圍再加一個條件:社團要在連結欄填了 YouTube 網址。
-- 沒填的不顯示、不掃描,即使目錄試聽欄位有影片也一樣。circle 表仍保留完整資料。
-- registered_video 以這個檢視為基礎,會一併套用。
CREATE OR REPLACE VIEW music_circle AS
SELECT * FROM circle c
 WHERE (c.genre IS NULL OR c.genre ~ '^A[01]')
   AND EXISTS (SELECT 1 FROM circle_link l
                WHERE l.season = c.season AND l.circle_id = c.circle_id AND l.platform = 'youtube');
