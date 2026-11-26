-- 本站只看音樂類社團:類型代碼 A00~A16。音響作品 (A2x)、影像 (Vxx)、多媒體 (Mxx) 不顯示也不掃描。
-- 沒填類型的保留。circle 表仍是完整資料,要改範圍只需改這個檢視。
CREATE VIEW music_circle AS
SELECT * FROM circle WHERE genre IS NULL OR genre ~ '^A[01]';
