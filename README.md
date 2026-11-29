# m3-collector

M3 各季社團的試聽整合(目前為自用版)。

## 啟動網頁

```
docker compose up -d --wait
mvn spring-boot:run
```

開 <http://127.0.0.1:8088>。只聽本機。

沒有本季影片的社團,改播頻道最新的一支(畫面標「未確認是 M3」)。
`video_review` 是舊審核頁留下的決定,仍然套用。

只顯示、掃描音樂類社團(類型代碼 A00~A16,以及沒填類型的),而且連結欄要有 YouTube 網址。
範圍定義在 `music_circle` 檢視。首頁的 Popular Artist 與排序依 YouTube 訂閱數。
季度選 ALL 時,同名社團合併成一筆。清單每頁 24 個社團。
播放內容完全相同的社團合併成一張卡,連播時同一支影片只播一次。
開啟網頁時有一段開場動畫(`static/intro.js`),點一下或按 Esc 跳過;系統設定減少動態效果時不播。

介面支援中、英、日、韓(`static/i18n.js`):依瀏覽器語言偏好自動選,右上角可切換並記住。

## 匯出靜態網站

```
mvn spring-boot:run "-Dspring-boot.run.arguments=--m3.export=true --spring.main.web-application-type=none"
```

產生 `dist/`(網頁加各季 JSON),可直接放到 Cloudflare Pages 等靜態主機:

```
npx wrangler pages deploy dist --project-name <專案名>
```

- 成人向社團不匯出。
- 資料超過 30 天後,網頁會停用自動找到的影片、最新影片與訂閱數,所以至少每月重抓、重匯出一次。
- `dist/` 含目錄與 YouTube 資料,公開前請自行確認授權問題;它不進版控。

## 查證登錄影片日期

社團登錄的影片可能是舊曲。上傳日期不在該季期間(展前 90 天到展後 7 天)的不會播;還沒查的先播並標「日期未查」。

```
mvn spring-boot:run "-Dspring-boot.run.arguments=--m3.verify=true --spring.main.web-application-type=none"
```

## 匯入資料

需要 JDK 21、Maven、Docker。

1. 複製 `.env.example` 為 `.env`,填入資料庫密碼。
2. `docker compose up -d --wait`
3. 把各季的 `circles.json` 存成 `data/{season}.json`(2022f ~ 2026f)。
   來源:`https://assets.catalog.m3net.jp/{season}/public/circles.json`
4. `mvn spring-boot:run "-Dspring-boot.run.arguments=--m3.import=true --spring.main.web-application-type=none"`

只匯入連結欄有 YouTube 網址的社團。重跑會整季覆蓋。資料庫只聽 `127.0.0.1:5442`。

## 新曲判定抽樣

`.env` 加上 `YOUTUBE_API_KEY`,然後:

```
mvn spring-boot:run "-Dspring-boot.run.arguments=--m3.discover=true --spring.main.web-application-type=none"
```

整季掃描加上 `--m3.full=true`(2026 秋約 3,000 配額單位;中斷後重跑會接著做,7 天內掃過的跳過)。
網頁只對「沒有登錄 YouTube 試聽」的社團使用自動找到的影片,每社團最多 3 支。

抽樣結果寫到 `reports/discovery-2026f.md`,候選影片存 `video_candidate` 表(最多保存 30 天)。
用 `--m3.season=2026s` 換季度。九季的展會日期在 `SeasonInfo`。配額用完會中止,重置後重跑即可接續。

## 頻道最新影片

要先跑過訂閱數(頻道 ID 從那裡來),然後:

```
mvn spring-boot:run "-Dspring-boot.run.arguments=--m3.latest=true --spring.main.web-application-type=none"
```

## YouTube 訂閱數

```
mvn spring-boot:run "-Dspring-boot.run.arguments=--m3.stats=true --spring.main.web-application-type=none"
```

預設抓九季的頻道,每頻道 1 配額單位。數值最多保存 30 天。

## 注意

M3 目錄使用手冊要求勿轉載、再散布或公表目錄內容,也勿以機械方式造成高負載。
`data/` 不進版控;抓取請保持低頻率。
