#!/usr/bin/env python3
"""104 人力銀行爬蟲：新竹縣 軟體工程師 / 後端工程師 職缺 -> Excel

用法:
    pip install requests pandas openpyxl
    python crawl_104.py                      # 輸出 104_hsinchu_jobs.xlsx
    python crawl_104.py -o out.xlsx -k 後端工程師 軟體工程師 Java
"""
import argparse
import sys
import time
from datetime import datetime

import pandas as pd
import requests

API_URLS = [
    "https://www.104.com.tw/jobs/search/list",  # 搜尋頁實際使用的端點
    "https://www.104.com.tw/jobs/search/api/jobs",  # 備用
]
SEARCH_PAGE = "https://www.104.com.tw/jobs/search/"

# Windows 終端機常見的亂碼問題
for _s in (sys.stdout, sys.stderr):
    try:
        _s.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass
HSINCHU_COUNTY = "6001006000"  # 104 地區代碼：新竹縣 (新竹市是 6001005000)
DEFAULT_KEYWORDS = ["軟體工程師", "後端工程師"]

HEADERS = {
    "User-Agent": (
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
        "(KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    ),
    "Referer": "https://www.104.com.tw/jobs/search/",
    "Accept": "application/json, text/plain, */*",
    "Accept-Language": "zh-TW,zh;q=0.9,en;q=0.8",
    "X-Requested-With": "XMLHttpRequest",
    "Sec-Fetch-Dest": "empty",
    "Sec-Fetch-Mode": "cors",
    "Sec-Fetch-Site": "same-origin",
}

COLUMNS = [
    ("關鍵字", "keyword"),
    ("職缺名稱", "jobName"),
    ("公司名稱", "custName"),
    ("工作地點", "address"),
    ("薪資", "salary"),
    ("經歷要求", "period"),
    ("學歷要求", "edu"),
    ("更新日期", "appearDate"),
    ("工作內容摘要", "desc"),
    ("職缺連結", "link"),
]


def make_session():
    """先造訪搜尋頁取得 cookie，之後的 API 請求才像真正的瀏覽器。"""
    session = requests.Session()
    try:
        session.get(
            SEARCH_PAGE,
            headers={**HEADERS, "Accept": "text/html,application/xhtml+xml"},
            timeout=15,
        )
    except requests.RequestException as e:
        print(f"[warn] 取得 cookie 失敗: {e}", file=sys.stderr)
    return session


def fetch_page(session, keyword, page, area=HSINCHU_COUNTY, retries=2):
    params = {
        "ro": 0,
        "kwop": 7,
        "keyword": keyword,
        "expansionType": "area,spec,com,job,wf,wktm",
        "area": area,
        "order": 14,
        "asc": 0,
        "page": page,
        "mode": "s",
        "jobsource": "index_s",
        "langFlag": 0,
        "langStatus": 0,
        "recommendJob": 1,
        "hotJob": 1,
    }
    for url in API_URLS:
        for attempt in range(1, retries + 1):
            try:
                r = session.get(url, params=params, headers=HEADERS, timeout=15)
                r.raise_for_status()
                return r.json()
            except (requests.RequestException, ValueError) as e:
                print(f"  [warn] {url.rsplit('/', 1)[-1]} {keyword} p{page} 第{attempt}次失敗: {e}", file=sys.stderr)
                time.sleep(2 * attempt)
    return None


def extract_jobs(payload):
    """相容新舊兩種回傳格式，回傳 (jobs, last_page)。"""
    if not payload:
        return [], 0
    data = payload.get("data")
    if isinstance(data, list):  # 新格式
        pg = (payload.get("metadata") or {}).get("pagination") or {}
        return data, int(pg.get("lastPage") or 1)
    if isinstance(data, dict):  # 舊格式
        return data.get("list") or [], int(data.get("totalPage") or 1)
    return [], 0


def salary_text(job):
    if job.get("salaryDesc"):
        return job["salaryDesc"]
    lo, hi = job.get("salaryLow"), job.get("salaryHigh")
    if lo or hi:
        return f"{lo or 0:,}~{hi:,}" if hi else f"{lo:,} 以上"
    return "面議"


def normalize(job, keyword):
    link = job.get("link") or {}
    url = link.get("job") if isinstance(link, dict) else link
    return {
        "keyword": keyword,
        "jobName": job.get("jobName", ""),
        "custName": job.get("custName", ""),
        "address": (job.get("jobAddrNoDesc") or "") + (job.get("jobAddress") or ""),
        "salary": salary_text(job),
        "period": job.get("periodDesc", ""),
        "edu": job.get("optionEdu") or job.get("eduDesc") or "",
        "appearDate": job.get("appearDate", ""),
        "desc": (job.get("descWithoutHighlight") or job.get("description") or "")
        .replace("\n", " ")[:200],
        "link": url or "",
    }


def crawl(keywords, max_pages=30, delay=1.0):
    session = make_session()
    seen, rows = set(), []
    for kw in keywords:
        print(f"== 搜尋: {kw}")
        page, last = 1, 1
        while page <= min(last, max_pages):
            jobs, last = extract_jobs(fetch_page(session, kw, page))
            print(f"  page {page}/{last}: {len(jobs)} 筆")
            if not jobs:
                break
            for j in jobs:
                row = normalize(j, kw)
                key = row["link"] or (row["jobName"], row["custName"])
                if key in seen:
                    continue
                seen.add(key)
                # 保險起見只留新竹縣
                if row["address"] and not row["address"].startswith("新竹縣"):
                    continue
                rows.append(row)
            page += 1
            time.sleep(delay)  # 禮貌性延遲，避免被封鎖
    return rows


def save_excel(rows, path):
    df = pd.DataFrame(rows, columns=[c for _, c in COLUMNS])
    df.columns = [n for n, _ in COLUMNS]
    with pd.ExcelWriter(path, engine="openpyxl") as w:
        df.to_excel(w, index=False, sheet_name="新竹縣職缺")
        ws = w.sheets["新竹縣職缺"]
        widths = [12, 30, 28, 28, 18, 12, 14, 12, 60, 50]
        for i, wd in enumerate(widths):
            ws.column_dimensions[chr(65 + i)].width = wd
        ws.freeze_panes = "A2"
        ws.auto_filter.ref = ws.dimensions
    return len(df)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("-k", "--keywords", nargs="+", default=DEFAULT_KEYWORDS)
    ap.add_argument("-o", "--output", default=f"104_hsinchu_jobs_{datetime.now():%Y%m%d}.xlsx")
    ap.add_argument("--max-pages", type=int, default=30)
    args = ap.parse_args()

    rows = crawl(args.keywords, args.max_pages)
    if not rows:
        print("沒有抓到資料，請檢查網路或 104 API 是否變動。", file=sys.stderr)
        sys.exit(1)
    n = save_excel(rows, args.output)
    print(f"完成：{n} 筆職缺 -> {args.output}")


if __name__ == "__main__":
    main()
