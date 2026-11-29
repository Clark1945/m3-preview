'use strict';

// 介面文字。社團名稱與連結來自社團自己,不翻譯。
const LANGUAGES = [
  { code: 'zh', label: '中文', html: 'zh-Hant', locale: 'zh-TW' },
  { code: 'en', label: 'English', html: 'en', locale: 'en' },
  { code: 'ja', label: '日本語', html: 'ja', locale: 'ja' },
  { code: 'ko', label: '한국어', html: 'ko', locale: 'ko' },
];

const MESSAGES = {
  zh: {
    title: 'M3 試聽', listen: '試聽', catalog: '官方目錄', mainMenu: '主選單', language: '語言',
    heroLead: '新譜', heroEm: '連續試聽', playAll: '連續播放', browse: '瀏覽社團', shuffle: '隨機播放',
    fullRanking: '看完整排行', popularNote: '依 YouTube 訂閱數排序,{n} 個社團有資料', subscribers: '訂閱 {n}',
    season: '季度', search: '搜尋', searchPlaceholder: '搜尋社團名、攤位號、帳號', genre: '類型', sort: '排序',
    sortSubscribers: '訂閱數高到低', sortSpace: '依攤位順序', playableOnly: '只看可連播', showAdult: '顯示成人向',
    allGenres: '全部類型', allSeasons: '全部季度', allSeasonsOption: 'ALL(全部季度)', spring: '{y} 春', autumn: '{y} 秋',
    seasonOption: '{season}(可播 {n})', loading: '讀取中…', loadFailed: '讀取失敗:{message}',
    httpError: '{url} 回應 {status}', empty: '資料庫沒有資料,請先匯入',
    summary: '{own} 個社團有 M3 試聽,另有 {latest} 個播頻道最新影片,共 {total} 個音樂社團',
    summaryNone: '這個範圍還沒有可播放的影片',
    status: '{season}:顯示 {shown} / {total} 個社團',
    statusHidden: '另有 {n} 個符合但沒有可連播影片,取消「只看可連播」可看到',
    statusSorted: '依訂閱數高到低,沒有資料的排最後',
    statusNoAdultFlag: '{seasons}的來源資料沒有成人標記,無法過濾',
    playFrom: '從 {name} 開始連播', play: '播放 {name}', openChannel: '開啟 {name} 的 YouTube',
    attended: '參加 {n} 季,最近 {season}', videos: '{n} 支影片', videosFound: '{n} 支影片(自動找到)',
    latestVideo: '最新影片(未確認是 M3)', found: '自動找到', unchecked: '日期未查', adult: '成人向',
    offSeason: '目錄試聽(非本季)', nicovideo: 'ニコニコ試聽', soundcloudPlay: '用 SoundCloud 播放',
    soundcloudNow: '{name}(SoundCloud,不列入連播)', player: '播放器', soundcloudPlayer: 'SoundCloud 播放器',
    prev: '上一首', next: '下一首', close: '關閉播放器', allFailed: '連續多支影片無法播放,已停止',
    separator: '。', listSeparator: '、',
    pagination: '分頁', prevPage: '上一頁', nextPage: '下一頁', contact: '聯絡我',
    skip: '跳過',
    sameVideo: '同影片的社團:{names}',
    updated: '資料更新於 {date}', updatedExpired: '資料更新於 {date},已超過 30 天,部分內容停用',
  },
  en: {
    title: 'M3 Previews', listen: 'Listen', catalog: 'Official catalog', mainMenu: 'Main menu', language: 'Language',
    heroLead: 'New releases,', heroEm: 'back to back', playAll: 'Play all', browse: 'Browse circles', shuffle: 'Shuffle',
    fullRanking: 'See full ranking', popularNote: 'Ranked by YouTube subscribers; {n} circles have data',
    subscribers: '{n} subscribers',
    season: 'Event', search: 'Search', searchPlaceholder: 'Circle name, booth, account', genre: 'Genre', sort: 'Sort',
    sortSubscribers: 'Most subscribers', sortSpace: 'Booth order', playableOnly: 'Playable only',
    showAdult: 'Show adult', allGenres: 'All genres', allSeasons: 'All events', allSeasonsOption: 'ALL events',
    spring: 'Spring {y}', autumn: 'Autumn {y}', seasonOption: '{season} ({n} playable)', loading: 'Loading…',
    loadFailed: 'Could not load: {message}', httpError: '{url} returned {status}',
    empty: 'The database is empty. Import the data first.',
    summary: '{own} circles with M3 previews, {latest} more playing their latest upload, {total} music circles in all',
    summaryNone: 'Nothing playable here yet',
    status: '{season}: showing {shown} of {total} circles',
    statusHidden: '{n} more match but have no video; turn off “Playable only” to see them',
    statusSorted: 'Most subscribers first; circles without data come last',
    statusNoAdultFlag: 'No adult flag in the source data for {seasons}, so it cannot be filtered',
    playFrom: 'Play from {name}', play: 'Play {name}', openChannel: 'Open {name} on YouTube',
    attended: '{n} events, last {season}', videos: '{n} video(s)', videosFound: '{n} video(s), auto-found',
    latestVideo: 'Latest upload (may not be M3)', found: 'auto-found', unchecked: 'Date not checked', adult: 'Adult',
    offSeason: 'Catalog preview (other event)', nicovideo: 'Niconico preview', soundcloudPlay: 'Play on SoundCloud',
    soundcloudNow: '{name} (SoundCloud, not in the queue)', player: 'Player', soundcloudPlayer: 'SoundCloud player',
    prev: 'Previous', next: 'Next', close: 'Close player', allFailed: 'Stopped: several videos in a row would not play',
    separator: '. ', listSeparator: ', ',
    pagination: 'Pages', prevPage: 'Previous page', nextPage: 'Next page', contact: 'Contact',
    skip: 'Skip',
    sameVideo: 'Same video: {names}',
    updated: 'Data updated {date}', updatedExpired: 'Data from {date} is over 30 days old; some content is off',
  },
  ja: {
    title: 'M3 試聴', listen: '試聴', catalog: '公式カタログ', mainMenu: 'メインメニュー', language: '言語',
    heroLead: '新譜を', heroEm: '連続試聴', playAll: '連続再生', browse: 'サークルを見る', shuffle: 'シャッフル',
    fullRanking: 'ランキングをすべて見る', popularNote: 'YouTube 登録者数順。{n} サークルにデータあり',
    subscribers: '登録者 {n}',
    season: '開催回', search: '検索', searchPlaceholder: 'サークル名・スペース番号・アカウント', genre: 'ジャンル', sort: '並び順',
    sortSubscribers: '登録者数が多い順', sortSpace: 'スペース順', playableOnly: '再生できるものだけ',
    showAdult: '成人向けを表示', allGenres: '全ジャンル', allSeasons: '全開催回', allSeasonsOption: 'ALL(全開催回)',
    spring: '{y}春', autumn: '{y}秋', seasonOption: '{season}(再生可 {n})', loading: '読み込み中…',
    loadFailed: '読み込みに失敗しました:{message}', httpError: '{url} の応答 {status}',
    empty: 'データがありません。先に取り込んでください。',
    summary: 'M3 試聴あり {own} サークル、ほか {latest} サークルは最新動画を再生。音楽サークルは計 {total}',
    summaryNone: 'この範囲に再生できる動画はまだありません',
    status: '{season}:{total} サークル中 {shown} を表示',
    statusHidden: 'ほかに {n} 件該当しますが動画がありません。「再生できるものだけ」を外すと表示されます',
    statusSorted: '登録者数が多い順。データのないサークルは最後',
    statusNoAdultFlag: '{seasons}の元データには成人向けの印がないため、絞り込めません',
    playFrom: '{name} から連続再生', play: '{name} を再生', openChannel: '{name} の YouTube を開く',
    attended: '{n}回参加、直近 {season}', videos: '動画 {n} 本', videosFound: '動画 {n} 本(自動検出)',
    latestVideo: '最新動画(M3 とは限りません)', found: '自動検出', unchecked: '投稿日未確認', adult: '成人向け',
    offSeason: 'カタログ試聴(別の回)', nicovideo: 'ニコニコ試聴', soundcloudPlay: 'SoundCloud で再生',
    soundcloudNow: '{name}(SoundCloud、連続再生の対象外)', player: 'プレーヤー', soundcloudPlayer: 'SoundCloud プレーヤー',
    prev: '前へ', next: '次へ', close: 'プレーヤーを閉じる', allFailed: '再生できない動画が続いたため停止しました',
    separator: '。', listSeparator: '、',
    pagination: 'ページ送り', prevPage: '前のページ', nextPage: '次のページ', contact: 'お問い合わせ',
    skip: 'スキップ',
    sameVideo: '同じ動画のサークル:{names}',
    updated: 'データ更新日 {date}', updatedExpired: 'データ更新日 {date}。30日を過ぎたため一部を停止しています',
  },
  ko: {
    title: 'M3 미리듣기', listen: '듣기', catalog: '공식 카탈로그', mainMenu: '주 메뉴', language: '언어',
    heroLead: '신보를', heroEm: '연속 감상', playAll: '연속 재생', browse: '서클 둘러보기', shuffle: '무작위 재생',
    fullRanking: '전체 순위 보기', popularNote: 'YouTube 구독자 수 순, {n}개 서클에 데이터 있음',
    subscribers: '구독자 {n}',
    season: '회차', search: '검색', searchPlaceholder: '서클명, 부스 번호, 계정', genre: '장르', sort: '정렬',
    sortSubscribers: '구독자 많은 순', sortSpace: '부스 순', playableOnly: '재생 가능한 것만', showAdult: '성인용 표시',
    allGenres: '모든 장르', allSeasons: '전체 회차', allSeasonsOption: 'ALL(전체 회차)', spring: '{y} 봄',
    autumn: '{y} 가을', seasonOption: '{season} (재생 가능 {n})', loading: '불러오는 중…',
    loadFailed: '불러오지 못했습니다: {message}', httpError: '{url} 응답 {status}',
    empty: '데이터가 없습니다. 먼저 가져오세요.',
    summary: 'M3 미리듣기 {own}개 서클, 그 밖의 {latest}개는 최신 영상 재생, 음악 서클 총 {total}개',
    summaryNone: '이 범위에는 아직 재생할 영상이 없습니다',
    status: '{season}: 서클 {total}개 중 {shown}개 표시',
    statusHidden: '{n}개가 더 해당하지만 영상이 없습니다. “재생 가능한 것만”을 끄면 보입니다',
    statusSorted: '구독자 많은 순, 데이터가 없는 서클은 맨 뒤',
    statusNoAdultFlag: '{seasons} 원본 데이터에는 성인용 표시가 없어 거를 수 없습니다',
    playFrom: '{name}부터 연속 재생', play: '{name} 재생', openChannel: '{name}의 YouTube 열기',
    attended: '{n}회 참가, 최근 {season}', videos: '영상 {n}개', videosFound: '영상 {n}개 (자동 검색)',
    latestVideo: '최신 영상 (M3가 아닐 수 있음)', found: '자동 검색', unchecked: '게시일 미확인', adult: '성인용',
    offSeason: '카탈로그 미리듣기 (다른 회차)', nicovideo: '니코니코 미리듣기', soundcloudPlay: 'SoundCloud로 재생',
    soundcloudNow: '{name} (SoundCloud, 연속 재생 제외)', player: '플레이어', soundcloudPlayer: 'SoundCloud 플레이어',
    prev: '이전', next: '다음', close: '플레이어 닫기', allFailed: '재생할 수 없는 영상이 이어져 중지했습니다',
    separator: '. ', listSeparator: ', ',
    pagination: '페이지', prevPage: '이전 페이지', nextPage: '다음 페이지', contact: '문의',
    skip: '건너뛰기',
    sameVideo: '같은 영상의 서클: {names}',
    updated: '데이터 갱신일 {date}', updatedExpired: '데이터 갱신일 {date}. 30일이 지나 일부 내용을 중지했습니다',
  },
};

const LANGUAGE_KEY = 'm3.lang';

/**
 * 上次按過的語言優先;否則依瀏覽器的語言偏好(navigator.languages 就是 Accept-Language 送出的清單),
 * 都不支援時用英文。
 */
function detectLanguage(preferred, saved) {
  if (MESSAGES[saved]) return saved;
  for (const tag of preferred) {
    const code = tag.toLowerCase().split('-')[0];
    if (MESSAGES[code]) return code;
  }
  return 'en';
}

function readSavedLanguage() {
  try {
    return localStorage.getItem(LANGUAGE_KEY);
  } catch {
    return null;
  }
}

let language = typeof navigator === 'undefined'
  ? 'zh'
  : detectLanguage(navigator.languages ?? [], readSavedLanguage());

function t(key, values = {}) {
  const text = MESSAGES[language][key] ?? MESSAGES.en[key] ?? key;
  return text.replace(/\{(\w+)\}/g, (all, name) => name in values ? values[name] : all);
}

const formatNumber = n => n.toLocaleString(LANGUAGES.find(l => l.code === language).locale);

function setLanguage(code) {
  language = code;
  try {
    localStorage.setItem(LANGUAGE_KEY, code);
  } catch {
    // 無法儲存時只在這次有效
  }
}

/** 把 HTML 裡標了 data-i18n* 的元素換成目前語言。 */
function translatePage() {
  document.documentElement.lang = LANGUAGES.find(l => l.code === language).html;
  document.title = t('title');
  for (const node of document.querySelectorAll('[data-i18n]')) node.textContent = t(node.dataset.i18n);
  for (const node of document.querySelectorAll('[data-i18n-placeholder]')) {
    node.placeholder = t(node.dataset.i18nPlaceholder);
  }
  for (const node of document.querySelectorAll('[data-i18n-label]')) {
    node.setAttribute('aria-label', t(node.dataset.i18nLabel));
  }
  for (const node of document.querySelectorAll('[data-i18n-title]')) node.title = t(node.dataset.i18nTitle);
}
