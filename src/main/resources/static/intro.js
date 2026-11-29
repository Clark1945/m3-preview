'use strict';

// 開場動畫:粒子穿過隧道、聚成標題,然後淡出露出網頁。點一下或按 Esc 可跳過。
// 淡出由 app.css 的 intro-out 控制,即使這裡出錯,遮罩也會自己消失。
(() => {
  const TITLE = 'M3-同人音楽コレクションプレビュー';
  const NARROW_LINES = ['M3-同人音楽', 'コレクションプレビュー']; // 窄螢幕排成兩行才看得清楚
  const MIN_ONE_LINE_SIZE = 28;
  const FONT_WEIGHT = 500;
  // 日文字型排在前面,漢字用日文字形
  const FONT_FAMILY = 'Jost, "Noto Sans JP", "Yu Gothic UI", Meiryo, sans-serif';
  const PARTICLES = 2000;
  const TUNNEL_STARTS = 350;
  const GATHER_STARTS = 1000;
  const GATHER_DURATION = 1533;
  const TEXT_ENDS = 4067;
  const ENDS = 4833;

  const intro = document.getElementById('intro');
  if (!intro) return;
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
    intro.remove();
    return;
  }

  const canvas = intro.querySelector('canvas');
  const context = canvas.getContext('2d');
  const particles = [];
  const random = (min, max) => min + Math.random() * (max - min);
  let width = 0;
  let height = 0;
  let fontSize = 0;
  let startTime = 0;
  let done = false;

  /** 字級跟著視窗,太寬就縮到畫面的 88%;回傳要畫的各行文字。 */
  function applyFont(target) {
    const rem = parseFloat(getComputedStyle(document.documentElement).fontSize);
    const fit = lines => {
      fontSize = Math.min(5 * rem, Math.max(2 * rem, width * 0.07));
      const set = () => {
        target.font = `${FONT_WEIGHT} ${fontSize}px ${FONT_FAMILY}`;
        if ('letterSpacing' in target) target.letterSpacing = `${fontSize * 0.08}px`;
      };
      set();
      const measured = Math.max(...lines.map(line => target.measureText(line).width));
      if (measured > width * 0.88) {
        fontSize *= width * 0.88 / measured;
        set();
      }
      return lines;
    };
    const oneLine = fit([TITLE]);
    return fontSize >= MIN_ONE_LINE_SIZE ? oneLine : fit(NARROW_LINES);
  }

  /** 以畫面中央為準,逐行畫標題。 */
  function drawTitle(target) {
    const lines = applyFont(target);
    target.textAlign = 'center';
    target.textBaseline = 'middle';
    lines.forEach((line, i) => {
      target.fillText(line, width / 2, height / 2 + (i - (lines.length - 1) / 2) * fontSize * 1.5, width * 0.88);
    });
  }

  function textTargets() {
    const mask = document.createElement('canvas');
    mask.width = width;
    mask.height = height;
    const maskContext = mask.getContext('2d', { willReadFrequently: true });
    maskContext.fillStyle = '#fff';
    drawTitle(maskContext);

    const pixels = maskContext.getImageData(0, 0, width, height).data;
    const step = Math.max(2, Math.round(fontSize / 34));
    const points = [];
    for (let y = 0; y < height; y += step) {
      for (let x = 0; x < width; x += step) {
        if (pixels[(y * width + x) * 4 + 3] > 100) points.push({ x, y });
      }
    }
    return points;
  }

  function setup() {
    width = Math.max(1, Math.round(window.innerWidth));
    height = Math.max(1, Math.round(window.innerHeight));
    const ratio = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.round(width * ratio);
    canvas.height = Math.round(height * ratio);
    context.setTransform(ratio, 0, 0, ratio, 0, 0);

    const targets = textTargets();
    particles.length = 0;
    for (let i = 0; i < PARTICLES; i++) {
      particles.push({
        x: random(-1, 1),
        y: random(-0.8, 0.8),
        z: random(0.05, 1),
        speed: random(0.18, 0.58),
        size: random(0.6, 2.1),
        hue: Math.random() < 0.18 ? 190 : random(178, 205),
        target: targets[Math.floor(Math.random() * targets.length)] ?? { x: width / 2, y: height / 2 },
      });
    }
  }

  function project(particle, z, time) {
    const angle = time * 0.00007;
    const x = particle.x * Math.cos(angle) - particle.y * Math.sin(angle);
    const y = particle.x * Math.sin(angle) + particle.y * Math.cos(angle);
    const perspective = Math.min(width, height) * 0.72;
    return {
      x: width / 2 + x * perspective / Math.max(z, 0.045),
      y: height / 2 + y * perspective / Math.max(z, 0.045),
    };
  }

  function dot(x, y, radius, color, glow, blur) {
    context.beginPath();
    context.fillStyle = color;
    context.shadowColor = glow;
    context.shadowBlur = blur;
    context.arc(x, y, radius, 0, Math.PI * 2);
    context.fill();
  }

  function drawTunnel(time) {
    for (const particle of particles) {
      particle.z -= particle.speed * 0.008;
      if (particle.z < 0.045) {
        particle.z = 1;
        particle.x = random(-1, 1);
        particle.y = random(-0.8, 0.8);
      }
      const point = project(particle, particle.z, time);
      if (point.x < -30 || point.x > width + 30 || point.y < -30 || point.y > height + 30) continue;
      const radius = particle.size * (1.08 - particle.z) * Math.min(width, height) / 850;
      const alpha = Math.min(0.9, (1 - particle.z) * 1.45);
      dot(point.x, point.y, Math.max(0.55, radius), `hsla(${particle.hue}, 35%, 86%, ${alpha})`,
        `hsla(${particle.hue}, 80%, 75%, ${alpha})`, radius * 7);
    }
    context.shadowBlur = 0;
  }

  function drawText(progress, time) {
    const amount = Math.max(0, Math.min(1, progress));
    const ease = amount * amount * (3 - 2 * amount);
    const solid = Math.max(0, Math.min(1, (amount - 0.72) / 0.28));
    const grain = 1 - solid;
    const radius = Math.min(2.1, Math.max(0.7, Math.min(width, height) / 520));
    for (const particle of particles) {
      const source = project(particle, Math.max(0.06, particle.z), time);
      dot(source.x + (particle.target.x - source.x) * ease, source.y + (particle.target.y - source.y) * ease,
        radius, `rgba(222, 246, 247, ${(0.22 + ease * 0.72) * grain})`, 'rgba(151, 235, 244, .85)', 6 * grain);
    }
    context.shadowBlur = 0;

    if (solid > 0) {
      context.fillStyle = `rgba(238, 247, 248, ${solid})`;
      context.shadowColor = `rgba(155, 237, 244, ${solid * 0.18})`;
      context.shadowBlur = 10 * solid;
      drawTitle(context);
      context.shadowBlur = 0;
    }
  }

  function render(now) {
    if (done) return;
    const elapsed = now - startTime;
    context.clearRect(0, 0, width, height);
    const shade = context.createRadialGradient(width / 2, height / 2, 0, width / 2, height / 2,
      Math.max(width, height) * 0.7);
    shade.addColorStop(0, 'rgba(10, 24, 29, .25)');
    shade.addColorStop(1, 'rgba(0, 0, 0, .45)');
    context.fillStyle = shade;
    context.fillRect(0, 0, width, height);

    if (elapsed > TUNNEL_STARTS && elapsed < GATHER_STARTS) drawTunnel(now);
    if (elapsed >= GATHER_STARTS && elapsed < TEXT_ENDS) {
      drawText((elapsed - GATHER_STARTS) / GATHER_DURATION, now);
    }

    if (elapsed >= ENDS) {
      finish();
      return;
    }
    requestAnimationFrame(render);
  }

  function finish() {
    if (done) return;
    done = true;
    window.removeEventListener('resize', setup);
    window.removeEventListener('keydown', onKey);
    intro.remove();
  }

  function onKey(event) {
    if (event.key === 'Escape') finish();
  }

  intro.addEventListener('click', finish);
  window.addEventListener('keydown', onKey);
  window.addEventListener('resize', setup);
  // 分頁在背景時 requestAnimationFrame 會停,另外計時確保遮罩一定移除
  setTimeout(finish, ENDS + 200);

  // 等字型載入,粒子聚出來的字形才和最後的實字一致;最多等 400ms
  const font = document.fonts?.load(`${FONT_WEIGHT} 48px Jost`) ?? Promise.resolve();
  Promise.race([font, new Promise(resolve => setTimeout(resolve, 400))])
    .catch(() => {})
    .then(() => {
      if (done) return;
      setup();
      startTime = performance.now();
      requestAnimationFrame(render);
    });
})();
