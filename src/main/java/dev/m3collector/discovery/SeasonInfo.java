package dev.m3collector.discovery;

import java.time.LocalDate;
import java.util.Map;

/** 判定新曲需要的展會資訊。只收錄查證過日期的季度。 */
public record SeasonInfo(String season, int year, boolean autumn, int edition, LocalDate eventDate) {

    private static final Map<String, SeasonInfo> KNOWN = Map.of(
            "2025s", new SeasonInfo("2025s", 2025, false, 55, LocalDate.of(2025, 4, 27)),
            "2025f", new SeasonInfo("2025f", 2025, true, 56, LocalDate.of(2025, 10, 26)),
            "2026s", new SeasonInfo("2026s", 2026, false, 57, LocalDate.of(2026, 4, 26)),
            "2026f", new SeasonInfo("2026f", 2026, true, 58, LocalDate.of(2026, 10, 25)));

    public static SeasonInfo of(String season) {
        SeasonInfo info = KNOWN.get(season);
        if (info == null) {
            throw new IllegalArgumentException("尚未設定展會日期的季度: " + season);
        }
        return info;
    }

    /** 上傳時間落在展前 90 天到展後 7 天。 */
    public boolean inWindow(LocalDate date) {
        return !date.isBefore(windowStart()) && !date.isAfter(eventDate.plusDays(7));
    }

    public LocalDate windowStart() {
        return eventDate.minusDays(90);
    }
}
