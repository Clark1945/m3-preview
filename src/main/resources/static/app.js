'use strict';

const GENRES = {
  A00: '古典・環境・民族・爵士', A01: '流行', A02: '搖滾', A03: '電子・Club',
  A10: '動畫歌曲', A11: '復古遊戲', A12: '主機・街機遊戲', A13: 'PC・網路遊戲', A14: '東方Project',
  A15: 'VOCALOID', A16: '音樂遊戲', A20: '廣播劇・談話', A29: '音響作品其他',
  V00: '影像:動畫', V01: '影像:實拍', V02: '影像:靜態圖', V99: '影像:其他',
  M00: '軟體・遊戲', M01: '硬體・樂譜・書籍', M02: 'YouTuber/VTuber', M99: '其他',
};

const $ = id => document.getElementById(id);
let seasons = [];
let circles = [];
let queue = [];       // {circle, videoId}
let position = -1;
let player = null;
let playerReady = false;
let failures = 0;     // 連續播不出來的次數

// 可連播的影片:社團登錄的,或(沒登錄時)自動找到的
const videos = c => c.youtube.length ? c.youtube : c.auto;

const seasonLabel = s => s.slice(0, 4) + (s.endsWith('f') ? ' 秋' : ' 春');

function el(tag, props = {}, ...children) {
  const node = Object.assign(document.createElement(tag), props);
  node.append(...children);
  return node;
}

async function getJson(url) {
  const response = await fetch(url);
  if (!response.ok) throw new Error(`${url} 回應 ${response.status}`);
  return response.json();
}

/** 搜尋比對社團名、讀音、攤位號,以及連結網址(可用帳號名稱找社團)。 */
function matches(c, keyword) {
  // 網址去掉協定與 www,免得「http」「www」之類的字比對到所有社團
  const urls = c.links.map(link => link.url.replace(/^https?:\/\/(www\.)?/i, ''));
  return !keyword || [c.name, c.phonetic, c.space, ...urls].some(v => v && v.toLowerCase().includes(keyword));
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
  $('popularNote').textContent = `依 YouTube 訂閱數排序,${ranked.length} 個社團有資料`;
  $('popularList').replaceChildren(...ranked.slice(0, POPULAR_SIZE).map(circle => {
    const channel = circle.links.find(link => link.platform === 'youtube');
    const content = [
      videos(circle).length ? thumbnail(videos(circle)[0]) : el('span', { className: 'noart' }),
      el('span', { className: 'who' },
        el('span', { className: 'name', textContent: circle.name, lang: 'ja' }),
        el('span', { className: 'count', textContent: `訂閱 ${circle.subscribers.toLocaleString()}` })),
    ];
    let item;
    if (videos(circle).length) {
      item = el('button', { title: `播放 ${circle.name}`, disabled: !playerReady, onclick: () => startQueue(circle) },
        ...content);
    } else {
      item = el('a', { title: `開啟 ${circle.name} 的 YouTube`, target: '_blank', rel: 'noopener noreferrer' },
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
  render();
  $('browse').scrollIntoView();
}

function render() {
  const shown = filtered();
  const season = seasons.find(s => s.season === $('season').value);
  // 搜尋時,告訴使用者有幾筆是被「只看可連播」藏起來的
  const hidden = $('search').value.trim() ? filtered(false).length - shown.length : 0;
  $('status').textContent = `${seasonLabel(season.season)}:顯示 ${shown.length} / ${circles.length} 個社團`
    + (hidden ? `。另有 ${hidden} 個符合但沒有可連播影片,取消「只看可連播」可看到` : '')
    + ($('sort').value === 'subscribers' ? '。依訂閱數高到低,沒有資料的排最後' : '')
    + (season.hasAdultFlag ? '' : '。本季來源資料沒有成人標記,無法過濾');
  $('list').replaceChildren(...shown.map(card));
  $('playAll').disabled = !playerReady || !shown.some(c => videos(c).length);
  highlight();
}

const thumbnail = videoId => el('img', {
  src: `https://i.ytimg.com/vi/${videoId}/mqdefault.jpg`, alt: '', loading: 'lazy',
});

function card(circle) {
  const list = videos(circle);
  let art;
  if (list.length) {
    art = el('button', {
      className: 'art', title: `從 ${circle.name} 開始連播`, disabled: !playerReady,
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
  for (const link of circle.links) {
    external(link.url, link.platform === 'other' ? new URL(link.url, location.href).hostname : link.platform);
  }
  for (const id of circle.offSeason) external(`https://youtu.be/${id}`, '目錄試聽(非本季)');
  for (const id of circle.nicovideo) external(`https://www.nicovideo.jp/watch/${id}`, 'ニコニコ試聽');

  const meta = [circle.space, GENRES[circle.genre] || circle.genre,
    list.length ? `${list.length} 支影片${circle.youtube.length ? '' : '(自動找到)'}` : '',
    circle.unchecked ? '日期未查' : '',
    circle.subscribers == null ? '' : `訂閱 ${circle.subscribers.toLocaleString()}`,
    circle.adult ? '成人向' : ''];
  const li = el('li', { className: 'card' }, art,
    el('div', { className: 'name', textContent: circle.name, lang: 'ja' }),
    el('div', { className: 'meta' }, ...meta.filter(Boolean).map(text => el('span', { textContent: text }))),
    links);
  if (circle.soundcloud.length) {
    li.append(el('button', { className: 'sc', textContent: '用 SoundCloud 播放', onclick: () => playSoundcloud(circle) }));
  }
  li.dataset.id = circle.id;
  return li;
}

/** 首屏拼貼:從本季可播社團裡等距挑 20 個。 */
function renderCollage() {
  const playable = circles.filter(c => !c.adult && videos(c).length);
  const step = Math.max(1, Math.floor(playable.length / 20));
  const picks = playable.filter((_, i) => i % step === 0).slice(0, 20);
  $('collage').replaceChildren(...picks.map((circle, i) => {
    const tile = el('button', {
      title: `播放 ${circle.name}`, disabled: !playerReady, onclick: () => startQueue(circle),
    }, thumbnail(videos(circle)[0]));
    tile.setAttribute('aria-label', tile.title);
    tile.style.setProperty('--i', i);
    return tile;
  }));
  const season = $('season').value;
  $('heading').textContent = `M3 ${seasonLabel(season)}`;
  $('summary').textContent = playable.length
    ? `${playable.length} 個社團可以直接播放,共 ${circles.length} 個有 YouTube 的音樂社團`
    : '這一季還沒有可播放的影片';
}

/** 佇列 = 目前篩選結果裡的所有 YouTube 影片;start 指定從哪個社團開始。 */
function startQueue(start) {
  // 從首屏拼貼點的社團可能被目前的篩選排除,那就只套用「可連播」
  let source = filtered();
  if (start && !source.includes(start)) source = circles.filter(c => !c.adult && videos(c).length);
  queue = source.flatMap(circle => videos(circle).map(videoId => ({ circle, videoId })));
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
  $('now').textContent = `${position + 1} / ${queue.length}  ${circle.name}${circle.space ? `(${circle.space})` : ''}`
    + (circle.youtube.length ? '' : ' · 自動找到');
  $('prev').disabled = position === 0;
  $('next').disabled = position === queue.length - 1;
  highlight();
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
  $('now').textContent = `${circle.name}(SoundCloud,不列入連播)`;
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
          $('now').textContent = '連續多支影片無法播放,已停止';
          return;
        }
        play(position + 1);
      },
    },
  });
};

async function loadSeason() {
  const season = $('season').value;
  $('status').textContent = '讀取中…';
  $('list').replaceChildren();
  const data = await getJson(`api/seasons/${season}/circles`);
  if (season !== $('season').value) return;
  circles = data;
  $('catalog').href = `https://catalog.m3net.jp/${season}/circles/`;
  const codes = [...new Set(circles.map(c => c.genre).filter(Boolean))].sort();
  const selected = $('genre').value;
  $('genre').replaceChildren(new Option('全部類型', ''), ...codes.map(c => new Option(GENRES[c] || c, c)));
  $('genre').value = codes.includes(selected) ? selected : '';
  renderCollage();
  renderPopular();
  render();
}

const showError = error => { $('status').textContent = `讀取失敗:${error.message}`; };

$('season').onchange = () => loadSeason().catch(showError);
$('fullRanking').onclick = showFullRanking;
for (const id of ['search', 'genre', 'sort', 'playableOnly', 'showAdult']) {
  $(id).addEventListener('input', () => render());
}
$('playAll').onclick = () => startQueue();
$('prev').onclick = () => play(position - 1);
$('next').onclick = () => play(position + 1);
$('close').onclick = closePlayer;

(async () => {
  seasons = await getJson('api/seasons');
  if (!seasons.length) {
    $('status').textContent = '資料庫沒有資料,請先匯入';
    return;
  }
  $('season').replaceChildren(...seasons.map(s => new Option(`${seasonLabel(s.season)}(可播 ${s.playable})`, s.season)));
  await loadSeason();
})().catch(showError);
