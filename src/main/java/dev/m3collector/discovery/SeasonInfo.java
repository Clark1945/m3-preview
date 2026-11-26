package dev.m3collector.discovery;

import java.time.LocalDate;
import java.util.Map;

/**
 * 判定新曲需要的展會資訊。
 * 2023f、2024s 的日期是依「4 月、10 月最後一個週日」推定,沒有查到佐證;判定期間很寬,差一週影響小。
 */
public record SeasonInfo(String season, int year, boolean autumn, int edition, LocalDate eventDate) {

    private static final Map<String, SeasonInfo> KNOWN = Map.of(
            "2022f", new SeasonInfo("2022f", 2022, true, 50, LocalDate.of(2022, 10, 30)),
            "2023s", new SeasonInfo("2023s", 2023, false, 51, LocalDate.of(2023, 4, 30)),
            "2023f", new SeasonInfo("2023f", 2023, true, 52, LocalDate.of(2023, 10, 29)),
            "2024s", new SeasonInfo("2024s", 2024, false, 53, LocalDate.of(2024, 4, 28)),
            "2024f", new SeasonInfo("2024f", 2024, true, 54, LocalDate.of(2024, 10, 27)),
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
