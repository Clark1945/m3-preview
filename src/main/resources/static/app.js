'use strict';

// 類型代碼在各語言的名稱;只收本站會顯示的音樂類
const GENRES = {
  A00: { zh: '古典・環境・民族・爵士', en: 'Classical / Ambient / World / Jazz', ja: 'クラシック・環境・民族・ジャズ', ko: '클래식・앰비언트・민속・재즈' },
  A01: { zh: '流行', en: 'Pop', ja: 'ポップス', ko: '팝' },
  A02: { zh: '搖滾', en: 'Rock', ja: 'ロック', ko: '록' },
  A03: { zh: '電子・Club', en: 'Techno / Club', ja: 'テクノ・クラブ', ko: '테크노・클럽' },
  A10: { zh: '動畫歌曲', en: 'Anime songs', ja: 'アニメソング', ko: '애니메이션 송' },
  A11: { zh: '復古遊戲', en: 'Retro games', ja: 'レトロゲーム', ko: '레트로 게임' },
  A12: { zh: '主機・街機遊戲', en: 'Console / Arcade games', ja: 'コンシューマ・アーケード', ko: '콘솔・아케이드 게임' },
  A13: { zh: 'PC・網路遊戲', en: 'PC / Online games', ja: 'PC・ネットゲーム', ko: 'PC・온라인 게임' },
  A14: { zh: '東方Project', en: 'Touhou Project', ja: '東方Project', ko: '동방 Project' },
  A15: { zh: 'VOCALOID', en: 'VOCALOID', ja: 'VOCALOID', ko: 'VOCALOID' },
  A16: { zh: '音樂遊戲', en: 'Rhythm games', ja: '音ゲー', ko: '리듬 게임' },
};
const genreName = code => GENRES[code]?.[language] ?? code;

const $ = id => document.getElementById(id);
let seasons = [];
let circles = [];
let queue = [];       // {circle, videoId}
let position = -1;
let player = null;
let playerReady = false;
let failures = 0;     // 連續播不出來的次數
let nowText = () => '';  // 播放列文字;換語言時重算

const ALL = 'all';
// 靜態版讀匯出的 JSON,本機版呼叫後端
const CONFIG = window.M3_CONFIG ?? { static: false };
const seasonsUrl = CONFIG.static ? 'data/seasons.json' : 'api/seasons';
const circlesUrl = code => CONFIG.static ? `data/${code}.json` : `api/seasons/${code}/circles`;
// YouTube API 資料最多保存 30 天:靜態檔過期後,不再使用自動找到的影片、最新影片與訂閱數
const expired = CONFIG.static && Date.now() - Date.parse(CONFIG.generatedAt) > 30 * 24 * 60 * 60 * 1000;
const dropExpired = list => expired ? list.map(c => ({ ...c, auto: [], latest: [], subscribers: null })) : list;
const PAGE_SIZE = 24;  // 2、3、4 欄都排得滿
let shown = [];        // 目前篩選結果(連播用整份,不只這一頁)
let page = 1;

// 本季影片:社團登錄的,或(沒登錄時)自動找到的
const seasonVideos = c => c.youtube.length ? c.youtube : c.auto;
// 可連播的影片:沒有本季影片就用頻道最新的一支。跨季合併的社團直接帶清單
const videos = c => c.videoList ?? (seasonVideos(c).length ? seasonVideos(c) : c.latest);
const onlyLatest = c => c.isLatest ?? (!seasonVideos(c).length && c.latest.length > 0);
const fromSearch = c => !onlyLatest(c) && (c.autoOnly ?? !c.youtube.length);
const sourceNote = c => onlyLatest(c) ? t('latestVideo') : fromSearch(c) ? t('found') : '';

const seasonLabel = s => s === ALL ? t('allSeasons') : t(s.endsWith('f') ? 'autumn' : 'spring', { y: s.slice(0, 4) });

const linkLabel = link => link.platform === 'other'
  ? new URL(link.url, location.href).hostname.replace(/^www\./, '')
  : link.platform;

// 比對網址是否相同:忽略協定、www、查詢字串、結尾斜線與大小寫
const urlKey = url => url.replace(/^https?:\/\//i, '').replace(/^www\./i, '').replace(/[?#].*$/, '')
  .replace(/\/+$/, '').toLowerCase();
const uniqueLinks = links => [...new Map(links.map(link => [urlKey(link.url), link])).values()];

/**
 * 播放內容完全相同的社團只留一張卡(常見於共用成員頻道的合作社團、改名或異體寫法)。
 * 其他社團名記在 aliases,搜尋也找得到。成人向與否不同的不合併。
 */
function mergeSameVideos(list) {
  const groups = new Map();
  for (const c of list) {
    const key = videos(c).length ? `${c.adult} ${[...videos(c)].sort().join()}` : c;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(c);
  }
  return [...groups.values()].map(group => {
    if (group.length === 1) return group[0];
    // 有確認是本季影片的社團當代表,而不是只當「最新影片」的
    const main = group.find(c => !onlyLatest(c)) ?? group[0];
    const union = field => [...new Set(group.flatMap(c => c[field]))];
    const counts = group.map(c => c.subscribers).filter(n => n != null);
    return {
      ...main,
      aliases: [...new Set(group.filter(c => c !== main).map(c => c.name))].filter(name => name !== main.name),
      links: uniqueLinks(group.flatMap(c => c.links)),
      soundcloud: union('soundcloud'),
      nicovideo: union('nicovideo'),
      offSeason: union('offSeason').filter(id => !videos(main).includes(id)),
      subscribers: counts.length ? Math.max(...counts) : null,
    };
  });
}

/** 同一張卡有兩個以上同類連結時,補上帳號名,看得出是不同帳號。 */
function displayLabel(link, links) {
  const label = linkLabel(link);
  if (links.filter(other => linkLabel(other) === label).length < 2) return label;
  const last = urlKey(link.url).split('/').slice(1).pop();
  if (!last) return label;
  const original = link.url.replace(/[?#].*$/, '').replace(/\/+$/, '').split('/').pop();
  try {
    return `${label} ${decodeURIComponent(original)}`;
  } catch {
    return `${label} ${original}`;
  }
}

/** 同名視為同一個社團。lists 依季度新到舊;名稱、連結、攤位以最新一季為主,影片合併。 */
function mergeSeasons(lists) {
  const merged = new Map();
  for (const { season, circles: list } of lists) {
    for (const c of list) {
      // 空白與各種波浪號寫法不同的視為同名
      const key = c.name.normalize('NFKC').replace(/[\s]/g, '').replace(/[〜～]/g, '~').toLowerCase();
      let m = merged.get(key);
      if (!m) {
        m = {
          ...c, id: merged.size + 1, lastSeason: season, seasonCount: 0, videoList: [], autoOnly: true,
          links: [], soundcloud: [], nicovideo: [], offSeason: [], latest: [],
          adult: false, unchecked: false, subscribers: null,
        };
        merged.set(key, m);
      }
      m.seasonCount++;
      m.videoList = [...new Set([...m.videoList, ...seasonVideos(c)])];
      if (!m.latest.length) m.latest = c.latest;
      if (c.youtube.length) m.autoOnly = false;
      // 各季寫法常不同(http/https、結尾斜線、換帳號):同一種連結只留最新一季填的
      const known = new Set(m.links.map(linkLabel));
      m.links.push(...c.links.filter(link => !known.has(linkLabel(link))));
      for (const field of ['soundcloud', 'nicovideo', 'offSeason']) {
        m[field] = [...new Set([...m[field], ...c[field]])];
      }
      m.adult ||= c.adult;
      m.unchecked ||= c.unchecked;
      if (c.subscribers != null) m.subscribers = Math.max(m.subscribers ?? 0, c.subscribers);
    }
  }
  const all = [...merged.values()];
  // 各季都找不到 M3 影片的,才用頻道最新的一支
  for (const m of all) {
    m.isLatest = !m.videoList.length && m.latest.length > 0;
    if (m.isLatest) m.videoList = m.latest;
  }
  // 某一季是舊曲、另一季是本季作品時,可播清單裡有的就不再列為非本季
  for (const m of all) m.offSeason = m.offSeason.filter(id => !m.videoList.includes(id));
  return all;
}

function el(tag, props = {}, ...children) {
  const node = Object.assign(document.createElement(tag), props);
  node.append(...children);
  return node;
}

async function getJson(url) {
  const response = await fetch(url);
  if (!response.ok) throw new Error(t('httpError', { url, status: response.status }));
  return response.json();
}

/** 搜尋比對社團名、讀音、攤位號,以及連結網址(可用帳號名稱找社團)。 */
function matches(c, keyword) {
  // 網址去掉協定與 www,免得「http」「www」之類的字比對到所有社團
  const urls = c.links.map(link => link.url.replace(/^https?:\/\/(www\.)?/i, ''));
  return !keyword || [c.name, c.phonetic, c.space, ...(c.aliases ?? []), ...urls]
    .some(v => v && v.toLowerCase().includes(keyword));
}

function filtered(playableOnly = $('playableOnly').checked) {
  const keyword = $('search').value.trim().toLowerCase();
  const genre = $('genre').value;
  const result = circles.filter(c =>
    ($('showAdult').checked || !c.adult)
    && (!playableOnly || videos(c).length)
    && (!genre || c.genre === genre)
    && matches(c, keyword));
  // 清單順序也是連播順序
  return $('sort').value === 'subscribers' ? result.sort(bySubscribers) : result;
}

/** 訂閱數高到低;沒有資料的排最後。 */
const bySubscribers = (a, b) => (b.subscribers ?? -1) - (a.subscribers ?? -1);

const POPULAR_SIZE = 12;

/** 本季訂閱數最高的社團。有可播影片的點了開始播,沒有的開 YouTube 頻道。 */
function renderPopular() {
  const ranked = circles.filter(c => !c.adult && c.subscribers != null).sort(bySubscribers);
  $('popular').hidden = !ranked.length;
  $('popularNote').textContent = t('popularNote', { n: formatNumber(ranked.length) });
  $('popularList').replaceChildren(...ranked.slice(0, POPULAR_SIZE).map(circle => {
    const channel = circle.links.find(link => link.platform === 'youtube');
    const content = [
      videos(circle).length ? thumbnail(videos(circle)[0]) : el('span', { className: 'noart' }),
      el('span', { className: 'who' },
        el('span', { className: 'name', textContent: circle.name, lang: 'ja' }),
        el('span', { className: 'count', textContent: t('subscribers', { n: formatNumber(circle.subscribers) }) })),
    ];
    let item;
    if (videos(circle).length) {
      item = el('button', { title: t('play', { name: circle.name }), disabled: !playerReady, onclick: () => startQueue(circle) },
        ...content);
    } else {
      item = el('a', { title: t('openChannel', { name: circle.name }), target: '_blank', rel: 'noopener noreferrer' },
        ...content);
      if (channel) item.href = channel.url;
    }
    return el('li', {}, item);
  }));
}

/** 完整排行:清單改成依訂閱數排序,並放寬「只看可連播」。 */
function showFullRanking() {
  $('sort').value = 'subscribers';
  $('playableOnly').checked = false;
  $('search').value = '';
  $('genre').value = '';
  filterChanged();
  $('browse').scrollIntoView();
}

function render() {
  shown = filtered();
  const code = $('season').value;
  const noAdultFlag = seasons.filter(s => (code === ALL || s.season === code) && !s.hasAdultFlag);
  // 搜尋時,告訴使用者有幾筆是被「只看可連播」藏起來的
  const hidden = $('search').value.trim() ? filtered(false).length - shown.length : 0;
  $('status').textContent = [
    t('status', { season: seasonLabel(code), shown: formatNumber(shown.length), total: formatNumber(circles.length) }),
    hidden ? t('statusHidden', { n: formatNumber(hidden) }) : '',
    $('sort').value === 'subscribers' ? t('statusSorted') : '',
    noAdultFlag.length
      ? t('statusNoAdultFlag', { seasons: noAdultFlag.map(s => seasonLabel(s.season)).join(t('listSeparator')) })
      : '',
  ].filter(Boolean).join(t('separator'));
  drawPage();
  $('playAll').disabled = !playerReady || !shown.some(c => videos(c).length);
}

const pageCount = () => Math.max(1, Math.ceil(shown.length / PAGE_SIZE));

function drawPage() {
  page = Math.min(Math.max(page, 1), pageCount());
  $('list').replaceChildren(...shown.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE).map(card));
  highlight();
  renderPager();
}

function goToPage(target) {
  page = target;
  drawPage();
  $('browse').scrollIntoView();
}

/** 第一頁、最後一頁、目前頁的前後兩頁;中間省略的用 … 表示。 */
function pageNumbers(current, total) {
  const wanted = [1, total, current - 2, current - 1, current, current + 1, current + 2]
    .filter(n => n >= 1 && n <= total);
  const numbers = [...new Set(wanted)].sort((a, b) => a - b);
  return numbers.flatMap((n, i) => i && n - numbers[i - 1] > 1 ? [null, n] : [n]);
}

function renderPager() {
  const total = pageCount();
  $('pager').hidden = total <= 1;
  const button = (label, target, props = {}) => el('button', {
    type: 'button', textContent: label, onclick: () => goToPage(target), ...props,
  });
  const numbers = pageNumbers(page, total).map(n => {
    if (n === null) return el('span', { textContent: '…' });
    const item = button(String(n), n);
    if (n === page) item.setAttribute('aria-current', 'page');
    return item;
  });
  $('pager').replaceChildren(
    button(t('prevPage'), page - 1, { disabled: page === 1 }),
    ...numbers,
    button(t('nextPage'), page + 1, { disabled: page === total }),
  );
}

/** 篩選條件改變時回到第一頁。 */
function filterChanged() {
  page = 1;
  render();
}

const thumbnail = videoId => el('img', {
  src: `https://i.ytimg.com/vi/${videoId}/mqdefault.jpg`, alt: '', loading: 'lazy',
});

function card(circle) {
  const list = videos(circle);
  let art;
  if (list.length) {
    art = el('button', {
      className: 'art', title: t('playFrom', { name: circle.name }), disabled: !playerReady,
      onclick: () => startQueue(circle),
    }, thumbnail(list[0]));
    art.setAttribute('aria-label', art.title);
  } else {
    art = el('div', { className: 'art poster', textContent: circle.space });
    art.style.setProperty('--hue', (circle.id * 47) % 360);
  }

  const links = el('div', { className: 'links' });
  const external = (href, label) => links.append(
    el('a', { href, textContent: label, target: '_blank', rel: 'noopener noreferrer' }));
  const own = uniqueLinks(circle.links);
  for (const link of own) {
    external(link.url, displayLabel(link, own));
  }
  for (const id of circle.offSeason) external(`https://youtu.be/${id}`, t('offSeason'));
  for (const id of circle.nicovideo) external(`https://www.nicovideo.jp/watch/${id}`, t('nicovideo'));

  const meta = [
    circle.lastSeason ? t('attended', { n: circle.seasonCount, season: seasonLabel(circle.lastSeason) }) : '',
    circle.space, circle.genre ? genreName(circle.genre) : '',
    onlyLatest(circle) ? sourceNote(circle)
      : list.length ? t(fromSearch(circle) ? 'videosFound' : 'videos', { n: list.length }) : '',
    circle.unchecked ? t('unchecked') : '',
    circle.subscribers == null ? '' : t('subscribers', { n: formatNumber(circle.subscribers) }),
    circle.adult ? t('adult') : ''];
  const li = el('li', { className: 'card' }, art,
    el('div', { className: 'name', textContent: circle.name, lang: 'ja' }),
    el('div', { className: 'meta' }, ...meta.filter(Boolean).map(text => el('span', { textContent: text }))),
    links);
  if (circle.aliases?.length) {
    links.before(el('div', { className: 'aliases', textContent: t('sameVideo', {
      names: circle.aliases.join(t('listSeparator')),
    }) }));
  }
  if (circle.soundcloud.length) {
    li.append(el('button', { className: 'sc', textContent: t('soundcloudPlay'), onclick: () => playSoundcloud(circle) }));
  }
  li.dataset.id = circle.id;
  return li;
}

/** 首屏拼貼:從本季可播社團裡等距挑 20 個。 */
function renderCollage() {
  const playable = circles.filter(c => !c.adult && videos(c).length);
  // 拼貼優先用有 M3 影片的社團
  const own = playable.filter(c => !onlyLatest(c));
  const pool = own.length >= 20 ? own : playable;
  const step = Math.max(1, Math.floor(pool.length / 20));
  const picks = pool.filter((_, i) => i % step === 0).slice(0, 20);
  $('collage').replaceChildren(...picks.map((circle, i) => {
    const tile = el('button', {
      title: t('play', { name: circle.name }), disabled: !playerReady, onclick: () => startQueue(circle),
    }, thumbnail(videos(circle)[0]));
    tile.setAttribute('aria-label', tile.title);
    tile.style.setProperty('--i', i);
    return tile;
  }));
  const season = $('season').value;
  $('heading').textContent = `M3 ${seasonLabel(season)}`;
  $('summary').textContent = playable.length
    ? t('summary', {
      own: formatNumber(own.length), latest: formatNumber(playable.length - own.length),
      total: formatNumber(circles.length),
    })
    : t('summaryNone');
}

/** 佇列 = 目前篩選結果裡的所有 YouTube 影片;start 指定從哪個社團開始。 */
function startQueue(start) {
  // 從首屏拼貼點的社團可能被目前的篩選排除,那就只套用「可連播」
  let source = filtered();
  if (start && !source.includes(start)) source = circles.filter(c => !c.adult && videos(c).length);
  // 同一支影片整個佇列只播一次
  const queued = new Map();
  for (const circle of start ? [start, ...source] : source) {
    for (const videoId of videos(circle)) {
      if (!queued.has(videoId)) queued.set(videoId, { circle, videoId });
    }
  }
  const order = new Map(source.map((circle, i) => [circle, i]));
  queue = [...queued.values()].sort((a, b) => order.get(a.circle) - order.get(b.circle));
  if ($('shuffle').checked) {
    for (let i = queue.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [queue[i], queue[j]] = [queue[j], queue[i]];
    }
    if (start) {
      queue = [...queue.filter(q => q.circle === start), ...queue.filter(q => q.circle !== start)];
    }
  }
  failures = 0;
  play(start ? Math.max(0, queue.findIndex(q => q.circle === start)) : 0);
}

function play(index) {
  if (!playerReady || index < 0 || index >= queue.length) return;
  position = index;
  const { circle, videoId } = queue[position];
  $('sc').removeAttribute('src');
  $('scBox').hidden = true;
  $('playerBox').hidden = false;
  $('dock').classList.add('open'); // 先讓播放器看得到,再開始播
  player.loadVideoById(videoId);
  const label = `${position + 1} / ${queue.length}  ${circle.name}${circle.space ? `(${circle.space})` : ''}`;
  showNow(() => label + (sourceNote(circle) ? ` · ${sourceNote(circle)}` : ''));
  $('prev').disabled = position === 0;
  $('next').disabled = position === queue.length - 1;
  highlight();
}

function showNow(text) {
  nowText = text;
  $('now').textContent = nowText();
}

function closePlayer() {
  if (playerReady) player.stopVideo();
  $('sc').removeAttribute('src');
  $('dock').classList.remove('open');
  position = -1;
  highlight();
}

function highlight() {
  const current = queue[position]?.circle.id;
  for (const li of $('list').children) {
    li.classList.toggle('playing', Number(li.dataset.id) === current);
  }
}

function playSoundcloud(circle) {
  if (playerReady) player.stopVideo();
  $('playerBox').hidden = true;
  $('dock').classList.add('open');
  position = -1;
  $('prev').disabled = $('next').disabled = true;
  showNow(() => t('soundcloudNow', { name: circle.name }));
  highlight();
  const track = encodeURIComponent(`https://api.soundcloud.com/tracks/${circle.soundcloud[0]}`);
  $('sc').src = `https://w.soundcloud.com/player/?url=${track}&auto_play=true`;
  $('scBox').hidden = false;
}

// YouTube IFrame API 載入完成後會呼叫這個全域函式
window.onYouTubeIframeAPIReady = () => {
  player = new YT.Player('player', {
    playerVars: { rel: 0, playsinline: 1 },
    events: {
      onReady: () => {
        playerReady = true;
        if (circles.length) {
          renderCollage();
          renderPopular();
          render();
        }
      },
      onStateChange: event => {
        if (event.data === YT.PlayerState.PLAYING) failures = 0;
        if (event.data === YT.PlayerState.ENDED) play(position + 1);
      },
      // 影片被刪除、設私人或禁止嵌入時跳下一首;連錯太多次就停
      onError: () => {
        if (++failures > 5) {
          showNow(() => t('allFailed'));
          return;
        }
        play(position + 1);
      },
    },
  });
};

function fillGenres() {
  const codes = [...new Set(circles.map(c => c.genre).filter(Boolean))].sort();
  const selected = $('genre').value;
  $('genre').replaceChildren(new Option(t('allGenres'), ''), ...codes.map(c => new Option(genreName(c), c)));
  $('genre').value = codes.includes(selected) ? selected : '';
}

function fillSeasons() {
  const selected = $('season').value || seasons[0]?.season; // 預設最新一季
  $('season').replaceChildren(new Option(t('allSeasonsOption'), ALL), ...seasons.map(s => new Option(
    t('seasonOption', { season: seasonLabel(s.season), n: formatNumber(s.playable) }), s.season)));
  $('season').value = selected;
}

/** 套用目前語言;資料不用重新讀取。 */
function applyLanguage() {
  if (circles.length) {
    delete $('summary').dataset.i18n;
    delete $('status').dataset.i18n;
  }
  translatePage();
  if (CONFIG.static) {
    // 成人向社團沒有匯出,篩選框沒有作用
    $('showAdult').closest('label').hidden = true;
    $('updated').hidden = false;
    const date = new Date(CONFIG.generatedAt).toISOString().slice(0, 10);
    $('updated').textContent = t(expired ? 'updatedExpired' : 'updated', { date });
  }
  for (const button of $('languages').children) {
    button.setAttribute('aria-pressed', button.value === language);
  }
  if (!seasons.length) return;
  fillSeasons();
  if (circles.length) {
    fillGenres();
    renderCollage();
    renderPopular();
    render();
  }
  $('now').textContent = nowText();
}

$('languages').replaceChildren(...LANGUAGES.map(l => el('button', {
  type: 'button', value: l.code, textContent: l.label, lang: l.html,
  onclick: () => {
    setLanguage(l.code);
    applyLanguage();
  },
})));
applyLanguage();

async function loadSeason() {
  const season = $('season').value;
  $('status').textContent = t('loading');
  $('list').replaceChildren();
  shown = [];
  const load = async code => dropExpired(await getJson(circlesUrl(code)));
  const data = season === ALL
    ? mergeSeasons(await Promise.all(seasons.map(async s => ({ season: s.season, circles: await load(s.season) }))))
    : await load(season);
  if (season !== $('season').value) return;
  circles = mergeSameVideos(data);
  page = 1;
  const catalogSeason = season === ALL ? seasons[0].season : season;
  $('catalog').href = `https://catalog.m3net.jp/${catalogSeason}/circles/`;
  fillGenres();
  renderCollage();
  renderPopular();
  render();
}

const showError = error => { $('status').textContent = t('loadFailed', { message: error.message }); };

$('season').onchange = () => loadSeason().catch(showError);
$('fullRanking').onclick = showFullRanking;
for (const id of ['search', 'genre', 'sort', 'playableOnly', 'showAdult']) {
  $(id).addEventListener('input', filterChanged);
}
$('playAll').onclick = () => startQueue();
$('prev').onclick = () => play(position - 1);
$('next').onclick = () => play(position + 1);
$('close').onclick = closePlayer;

(async () => {
  seasons = await getJson(seasonsUrl);
  if (!seasons.length) {
    $('status').textContent = t('empty');
    return;
  }
  fillSeasons();
  await loadSeason();
})().catch(showError);
