#!/usr/bin/env python3
"""104 爬蟲（瀏覽器版）：用真實瀏覽器通過 104 的防爬 (403)。

安裝:
    pip install playwright pandas openpyxl
    # 優先使用你電腦上已安裝的 Chrome，不需另外下載；若沒有 Chrome 再執行：
    # playwright install chromium

用法:
    python crawl_104_browser.py
    python crawl_104_browser.py -k 後端工程師 軟體工程師 Java -o jobs.xlsx
    python crawl_104_browser.py --headless      # 不顯示視窗（較容易被擋，預設會開視窗）
"""
import argparse
import sys
import time
from datetime import datetime
from urllib.parse import quote

from playwright.sync_api import sync_playwright

from crawl_104 import (
    DEFAULT_KEYWORDS,
    HSINCHU_COUNTY,
    extract_jobs,
    normalize,
    save_excel,
)

# 在頁面內用 fetch 呼叫 API：自動帶上瀏覽器的 cookie / 指紋 / Referer
FETCH_JS = """
async (url) => {
  const r = await fetch(url, {
    headers: {"Accept": "application/json, text/plain, */*"},
    credentials: "include",
  });
  if (!r.ok) return {__error: r.status};
  return await r.json();
}
"""


def api_url(keyword, page):
    return (
        "https://www.104.com.tw/jobs/search/list?ro=0&kwop=7"
        f"&keyword={quote(keyword)}&expansionType=area,spec,com,job,wf,wktm"
        f"&area={HSINCHU_COUNTY}&order=14&asc=0&page={page}&mode=s"
        "&jobsource=index_s&langFlag=0&langStatus=0&recommendJob=1&hotJob=1"
    )


def launch(p, headless):
    try:  # 用本機 Chrome
        return p.chromium.launch(channel="chrome", headless=headless)
    except Exception:
        return p.chromium.launch(headless=headless)


def crawl(keywords, max_pages, delay, headless):
    seen, rows = set(), []
    with sync_playwright() as p:
        browser = launch(p, headless)
        ctx = browser.new_context(locale="zh-TW", viewport={"width": 1366, "height": 800})
        page = ctx.new_page()
        for kw in keywords:
            print(f"== 搜尋: {kw}")
            page.goto(
                f"https://www.104.com.tw/jobs/search/?keyword={quote(kw)}&area={HSINCHU_COUNTY}",
                wait_until="domcontentloaded",
            )
            page.wait_for_timeout(2500)  # 讓頁面完成驗證 / 設定 cookie
            pg, last = 1, 1
            while pg <= min(last, max_pages):
                payload = page.evaluate(FETCH_JS, api_url(kw, pg))
                if isinstance(payload, dict) and "__error" in payload:
                    print(f"  [warn] page {pg} HTTP {payload['__error']}", file=sys.stderr)
                    break
                jobs, last = extract_jobs(payload)
                print(f"  page {pg}/{last}: {len(jobs)} 筆")
                if not jobs:
                    break
                for j in jobs:
                    row = normalize(j, kw)
                    key = row["link"] or (row["jobName"], row["custName"])
                    if key in seen:
                        continue
                    seen.add(key)
                    if row["address"] and not row["address"].startswith("新竹縣"):
                        continue
                    if row["link"].startswith("//"):
                        row["link"] = "https:" + row["link"]
                    rows.append(row)
                pg += 1
                time.sleep(delay)
        browser.close()
    return rows


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("-k", "--keywords", nargs="+", default=DEFAULT_KEYWORDS)
    ap.add_argument("-o", "--output", default=f"104_hsinchu_jobs_{datetime.now():%Y%m%d}.xlsx")
    ap.add_argument("--max-pages", type=int, default=30)
    ap.add_argument("--delay", type=float, default=1.5)
    ap.add_argument("--headless", action="store_true")
    args = ap.parse_args()

    rows = crawl(args.keywords, args.max_pages, args.delay, args.headless)
    if not rows:
        print("沒有抓到資料。請看瀏覽器視窗是否出現驗證畫面，或把訊息貼給我。", file=sys.stderr)
        sys.exit(1)
    print(f"完成：{save_excel(rows, args.output)} 筆職缺 -> {args.output}")


if __name__ == "__main__":
    main()
