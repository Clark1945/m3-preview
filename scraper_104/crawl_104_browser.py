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

def page_url(keyword, pg):
    return (
        f"https://www.104.com.tw/jobs/search/?keyword={quote(keyword)}"
        f"&area={HSINCHU_COUNTY}&order=15&asc=0&page={pg}&mode=s&jobsource=index_s"
    )


def launch(p, headless):
    try:  # 用本機 Chrome
        return p.chromium.launch(channel="chrome", headless=headless)
    except Exception:
        return p.chromium.launch(headless=headless)


# DOM 備援：若攔不到 API，就直接從頁面上的職缺卡片讀
DOM_JS = """
() => {
  const out = [], seen = new Set();
  document.querySelectorAll('a[href*="/job/"]').forEach(a => {
    const href = a.href.split('?')[0];
    if (seen.has(href) || !/\\/job\\/[0-9a-z]+$/i.test(href)) return;
    const card = a.closest('article, [data-job-no], li, .vue-recycle-scroller__item-view') || a.parentElement;
    const text = (a.innerText || '').trim();
    if (!text) return;
    seen.add(href);
    out.push({
      jobName: card?.dataset?.jobName || text,
      custName: card?.dataset?.custName || '',
      jobAddrNoDesc: '',
      description: (card?.innerText || '').replace(/\\s+/g, ' ').slice(0, 200),
      link: {job: href},
    });
  });
  return out;
}
"""


def looks_like_jobs(payload):
    jobs, _ = extract_jobs(payload)
    return bool(jobs) and isinstance(jobs[0], dict) and "jobName" in jobs[0]


def dump_debug(page, tag):
    try:
        page.screenshot(path=f"debug_{tag}.png", full_page=True)
        with open(f"debug_{tag}.html", "w", encoding="utf-8") as f:
            f.write(page.content())
        print(f"  [debug] 已存 debug_{tag}.png / debug_{tag}.html", file=sys.stderr)
    except Exception as e:
        print(f"  [debug] 存檔失敗: {e}", file=sys.stderr)


def crawl(keywords, max_pages, delay, headless):
    seen, rows = set(), []
    with sync_playwright() as p:
        browser = launch(p, headless)
        ctx = browser.new_context(locale="zh-TW", viewport={"width": 1366, "height": 900})
        page = ctx.new_page()

        captured = []  # 頁面自己發出的職缺 API 回應
        log = []

        def on_response(resp):
            try:
                ct = resp.headers.get("content-type", "")
                if "104.com.tw" in resp.url and "json" in ct:
                    log.append(f"{resp.status} {resp.url[:140]}")
                    if resp.status == 200:
                        data = resp.json()
                        if looks_like_jobs(data):
                            captured.append(data)
            except Exception:
                pass

        page.on("response", on_response)

        for kw in keywords:
            print(f"== 搜尋: {kw}")
            pg, last = 1, 1
            while pg <= min(last, max_pages):
                captured.clear()
                log.clear()
                page.goto(page_url(kw, pg), wait_until="domcontentloaded")
                for _ in range(20):  # 最多等 10 秒讓 API 回應
                    if captured:
                        break
                    page.wait_for_timeout(500)
                if captured:
                    jobs, last = extract_jobs(captured[-1])
                    src = "API"
                else:
                    page.wait_for_timeout(1500)
                    jobs, src = page.evaluate(DOM_JS), "DOM"
                    last = 1  # DOM 備援無法得知總頁數
                print(f"  page {pg}/{last}: {len(jobs)} 筆 ({src})")
                if not jobs:
                    print("  [warn] 沒抓到職缺。頁面收到的 JSON 請求：", file=sys.stderr)
                    for l in log:
                        print("    ", l, file=sys.stderr)
                    dump_debug(page, "p1" if pg == 1 else f"p{pg}")
                    break
                for j in jobs:
                    row = normalize(j, kw)
                    key = row["link"] or (row["jobName"], row["custName"])
                    if key in seen:
                        continue
                    seen.add(key)
                    if src == "API" and row["address"] and not row["address"].startswith("新竹縣"):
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
        print("沒有抓到資料。請把上面的訊息，以及 debug_*.png 截圖貼給我。", file=sys.stderr)
        sys.exit(1)
    print(f"完成：{save_excel(rows, args.output)} 筆職缺 -> {args.output}")


if __name__ == "__main__":
    main()
