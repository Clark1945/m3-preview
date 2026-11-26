'use strict';

const SIGNALS = { preview: '標題像試聽', event: '本屆 M3', booth: '攤位號' };
const DECISIONS = { ACCEPT: '已收錄', REJECT: '不收' };

const $ = id => document.getElementById(id);
let circles = [];
let current = null;   // {circle, video}
let player = null;
let playerReady = false;
let saving = false;

const seasonLabel = s => s.slice(0, 4) + (s.endsWith('f') ? ' 秋' : ' 春');

function el(tag, props = {}, ...children) {
  const node = Object.assign(document.createElement(tag), props);
  node.append(...children);
  return node;
}

async function request(url, options) {
  const response = await fetch(url, options);
  if (!response.ok) throw new Error(`${url} 回應 ${response.status}`);
  return response.status === 204 ? null : response.json();
}

const showError = error => { $('status').textContent = `失敗:${error.message}`; };

/** 目前篩選條件下的影片,依畫面順序。 */
function visible() {
  const signal = $('signal').value;
  return circles
    .filter(c => $('showAdult').checked || !c.adult)
    .flatMap(circle => circle.videos
      .filter(v => (!signal || v.signals.includes(signal)) && (!$('pendingOnly').checked || !v.decision))
      .map(video => ({ circle, video })));
}

function render() {
  const items = visible();
  const total = circles.reduce((n, c) => n + c.videos.length, 0);
  const done = circles.reduce((n, c) => n + c.videos.filter(v => v.decision).length, 0);
  const accepted = circles.filter(c => c.videos.some(v => v.decision === 'ACCEPT')).length;
  $('status').textContent = `待確認社團 ${circles.length} 個、影片 ${total} 支;已處理 ${done} 支,`
    + `因此新增可播社團 ${accepted} 個。目前列出 ${items.length} 支`;

  const rows = [];
  let last = null;
  for (const item of items) {
    if (item.circle !== last) {
      last = item.circle;
      rows.push(el('li', {}, el('div', { className: 'name', textContent: `${last.name} ${last.space}` })));
    }
    rows.push(row(item));
  }
  $('list').replaceChildren(...rows);
}

function row(item) {
  const { video } = item;
  const meta = [video.date, ...video.signals.map(s => SIGNALS[s] || s), DECISIONS[video.decision]];
  const act = el('div', { className: 'act' },
    el('button', { textContent: '▶', title: '試看', disabled: !playerReady, onclick: () => play(item) }));
  const buttons = el('div', { className: 'controls' },
    el('button', { textContent: '收錄', onclick: () => decide(item, 'ACCEPT') }),
    el('button', { textContent: '不收', onclick: () => decide(item, 'REJECT') }));
  if (video.decision) {
    buttons.append(el('button', { textContent: '復原', onclick: () => decide(item, null) }));
  }
  const li = el('li', {}, act, el('div', { className: 'info' },
    el('div', { textContent: video.title }),
    el('div', { className: 'meta', textContent: meta.filter(Boolean).join(' · ') }),
    buttons));
  li.classList.toggle('playing', current?.video === video);
  return li;
}

function play(item) {
  if (!playerReady) return;
  current = item;
  player.loadVideoById(item.video.videoId);
  $('now').textContent = `${item.circle.name}:${item.video.title}`;
  for (const id of ['accept', 'reject', 'skip']) $(id).disabled = false;
  render();
  $('list').querySelector('.playing')?.scrollIntoView({ block: 'nearest' });
}

/** 播目前這支之後的下一支未處理影片。after 要在清單重畫前先取好。 */
function playNext(after) {
  const next = after.find(item => !item.video.decision);
  if (next) {
    play(next);
    return;
  }
  player.stopVideo();
  current = null;
  $('now').textContent = '這個篩選條件下沒有下一支了';
  for (const id of ['accept', 'reject', 'skip']) $(id).disabled = true;
  render();
}

function following(video) {
  const items = visible();
  const index = items.findIndex(item => item.video === video);
  return index < 0 ? items : items.slice(index + 1);
}

async function decide(item, decision) {
  if (saving) return;
  saving = true;
  try {
    const { circle, video } = item;
    const url = `api/seasons/${$('season').value}/review/${circle.id}/${encodeURIComponent(video.videoId)}`;
    const after = following(video);
    await request(url, decision
      ? { method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ decision }) }
      : { method: 'DELETE' });
    video.decision = decision;
    if (decision && current?.video === video) {
      playNext(after);
    } else {
      render();
    }
  } catch (error) {
    showError(error);
  } finally {
    saving = false;
  }
}

async function loadSeason() {
  const season = $('season').value;
  $('status').textContent = '讀取中…';
  $('list').replaceChildren();
  const data = await request(`api/seasons/${season}/review`);
  if (season !== $('season').value) return;
  circles = data;
  current = null;
  render();
}

window.onYouTubeIframeAPIReady = () => {
  player = new YT.Player('player', {
    playerVars: { rel: 0, playsinline: 1 },
    events: {
      onReady: () => {
        playerReady = true;
        if (circles.length) render();
      },
      onError: () => { $('now').textContent += '(無法播放,可按不收或跳過)'; },
    },
  });
};

$('season').onchange = () => loadSeason().catch(showError);
for (const id of ['signal', 'pendingOnly', 'showAdult']) {
  $(id).addEventListener('input', () => render());
}
$('accept').onclick = () => current && decide(current, 'ACCEPT');
$('reject').onclick = () => current && decide(current, 'REJECT');
$('skip').onclick = () => current && playNext(following(current.video));
document.addEventListener('keydown', event => {
  if (!current || event.repeat || event.ctrlKey || event.metaKey || event.altKey) return;
  const button = { a: 'accept', r: 'reject', s: 'skip' }[event.key.toLowerCase()];
  if (button) $(button).click();
});

(async () => {
  const seasons = await request('api/seasons');
  // 只列掃描過、有東西可審的季度
  const lists = await Promise.all(seasons.map(s => request(`api/seasons/${s.season}/review`)));
  const options = seasons.map((s, i) => ({ season: s.season, count: lists[i].length })).filter(s => s.count);
  if (!options.length) {
    $('status').textContent = '目前沒有待確認的影片';
    return;
  }
  $('season').replaceChildren(...options.map(s => new Option(`${seasonLabel(s.season)}(${s.count} 個社團)`, s.season)));
  await loadSeason();
})().catch(showError);
