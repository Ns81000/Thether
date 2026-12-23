'use strict';
const $ = (selector) => document.querySelector(selector);
const repo = 'https://github.com/Ns81000/Thether';
const latest = '3.0.0';
const icon = (id) => '<svg aria-hidden="true"><use href="#' + id + '"/></svg>';
const releases = [
  [
    '3.0.0',
    'One design across devices',
    'The new dashboard puts Lock PC first. Both apps follow the system theme, show encrypted device names and respond to connection activity. Camera access stays under local control.',
  ],
  [
    '2.1.0',
    'A tactile remote',
    'Hold dials and a camera shutter give each action a distinct feel. Windows separates phone and relay status and adds a pause switch, Settings and sharper high-DPI artwork.',
  ],
  [
    '2.0.0',
    'A clearer connection',
    'Day and night dashboards introduce live lock feedback, automatic reconnection and independent camera discovery. Windows adds a restart prompt, and forced power actions require fresh authentication.',
  ],
  [
    '1.0.0',
    'The first remote',
    'The original release pairs one phone with one PC over an encrypted channel. It includes status, lock, confirmed power actions and single photos with local consent.',
  ],
];
const screens = {
  light: 'Android · Light',
  dark: 'Android · Dark',
  pair: 'Android · Pairing',
  lock: 'Android · App lock',
  setup: 'Windows · Relay setup',
  manage: 'Windows · Pairing',
  connected: 'Windows · Connected',
  'connected-dark': 'Windows · Dark',
};
const paths = (version) =>
  Object.keys(screens).slice(0, version === latest ? 8 : version === '2.1.0' ? 7 : 6);
let version = latest;
let dark = false;
let slide = 0;
let zoomIndex = 0;
let zoomVersion = latest;
const dialog = $('dialog');
const gallery = (v, i) => {
  const key = paths(v)[i];
  return { src: 'assets/' + v + '/' + key + '.png', alt: 'Tether ' + v + ' · ' + screens[key] };
};
function showImage(el, v, i) {
  Object.assign(el, gallery(v, i));
}
function setTheme(night) {
  dark = night;
  document.documentElement.classList.toggle('dark', dark);
  $('meta[name=theme-color]').content = dark ? '#10141e' : '#fafbff';
  $('#theme').innerHTML = icon(dark ? 'sun' : 'moon');
  $('#theme').setAttribute('aria-label', 'Switch to ' + (dark ? 'light' : 'dark') + ' theme');
  showImage($('.pc img'), latest, dark ? 7 : 6);
  showImage($('.phone img'), latest, dark ? 1 : 0);
  if ($('#preview')) {
    if (slide < 2) slide = Number(dark);
    if (version === latest && slide >= 6) slide = dark ? 7 : 6;
    updateGallery();
  }
  updateStep();
}
const prefersDark = matchMedia('(prefers-color-scheme: dark)');
$('#theme').onclick = () => {
  setTheme(!dark);
  try {
    localStorage.setItem('tether-theme', dark ? 'dark' : 'light');
  } catch {}
};
prefersDark.onchange = (e) => setTheme(e.matches);
function closeMenu() {
  $('#nav').classList.remove('open');
  $('#menu').setAttribute('aria-expanded', 'false');
  $('#menu').innerHTML = icon('menu-icon');
}
$('#menu').onclick = () => {
  if ($('#nav').classList.contains('open')) return closeMenu();
  $('#nav').classList.add('open');
  $('#menu').setAttribute('aria-expanded', 'true');
  $('#menu').innerHTML = icon('x');
};
document.addEventListener('click', (e) => {
  if (!e.composedPath().includes($('#menu')) && $('#nav').classList.contains('open')) closeMenu();
});
function pager(node, step) {
  node.innerHTML =
    '<button aria-label="Previous screenshot">' +
    icon('arrow') +
    '</button><span aria-live="polite"></span><button aria-label="Next screenshot">' +
    icon('arrow') +
    '</button>';
  node.firstElementChild.onclick = () => step(-1);
  node.lastElementChild.onclick = () => step(1);
}
function updateGallery() {
  showImage($('#preview img'), version, slide);
  $('#pages span').textContent =
    screens[paths(version)[slide]] + ' · ' + (slide + 1) + '/' + paths(version).length;
}
function move(delta) {
  const count = paths(version).length;
  slide = (slide + delta + count) % count;
  updateGallery();
}
function lightStep(delta) {
  const count = paths(zoomVersion).length;
  zoomIndex = (zoomIndex + delta + count) % count;
  showImage($('#light-image'), zoomVersion, zoomIndex);
  $('#light-title').textContent = 'Tether ' + zoomVersion;
  $('#light-pages span').textContent =
    screens[paths(zoomVersion)[zoomIndex]] + ' · ' + (zoomIndex + 1) + '/' + count;
}
function enlarge(v, i) {
  zoomIndex = i;
  zoomVersion = v;
  lightStep(0);
  dialog.showModal();
}
pager($('#light-pages'), lightStep);
$('#close').onclick = () => dialog.close();
dialog.onclick = (e) => {
  const b = dialog.getBoundingClientRect();
  if (e.clientX < b.left || e.clientX > b.right || e.clientY < b.top || e.clientY > b.bottom) {
    if (e.target === dialog) dialog.close();
  }
};
$('.pc').onclick = () => enlarge(latest, dark ? 7 : 6);
$('.phone').onclick = () => enlarge(latest, Number(dark));
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') closeMenu();
  if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
  const step = e.key === 'ArrowRight' ? 1 : -1;
  if (dialog.open) lightStep(step);
  else if (e.target.closest('#gallery')) move(step);
  else return;
  e.preventDefault();
});
function swipe(el, step) {
  let start;
  el.addEventListener(
    'touchstart',
    (e) => {
      start = e.touches.length === 1 ? e.touches[0] : null;
    },
    { passive: true },
  );
  el.addEventListener(
    'touchend',
    (e) => {
      if (!start || e.touches.length) return;
      const dx = e.changedTouches[0].clientX - start.clientX;
      const dy = e.changedTouches[0].clientY - start.clientY;
      if (Math.abs(dx) > Math.max(45, Math.abs(dy) * 1.6)) step(dx > 0 ? -1 : 1);
      start = null;
    },
    { passive: true },
  );
}
swipe($('#light-image'), lightStep);
const steps = [...document.querySelectorAll('details')];
let currentStep = 0;
function updateStep() {
  const index = [4, 2, Number(dark)][currentStep];
  showImage($('#walkthrough img'), latest, index);
  $('#walkthrough').onclick = () => enlarge(latest, index);
}
steps.forEach((el, idx) => {
  el.querySelector('summary').onclick = (e) => {
    e.preventDefault();
    currentStep = idx;
    steps.forEach((item) => (item.open = item === el));
    updateStep();
  };
});
$('#versions').innerHTML = releases
  .map(
    ([v]) =>
      '<a href="#v' +
      v +
      '" data-version="' +
      v +
      '"><img loading="lazy" alt="" width="26" height="26" src="assets/' +
      v +
      '/icon.png">' +
      v +
      '</a>',
  )
  .join('');
function release(selected) {
  const [v, title, changes] = selected;
  version = v;
  slide = Number(dark);
  const base = repo + '/releases/download/v' + v + '/';
  const files = [
    ['win', 'Windows installer', 'Tether-Setup.exe'],
    ['droid', 'Android APK', 'Tether.apk'],
    ['down', 'Installers + guide', 'Tether-' + v + '-Installers.zip'],
    ['down', 'Source ZIP', 'Tether-' + v + '-Source.zip'],
    ['check', 'Checksums', 'SHA256SUMS'],
    ['check', 'APK signer', 'SIGNER.txt'],
    ['down', 'Release notes', 'RELEASE-NOTES.md'],
  ];
  for (const a of $('#versions').children) {
    if (a.dataset.version === v) a.setAttribute('aria-current', 'true');
    else a.removeAttribute('aria-current');
  }
  $('#release').innerHTML = `
    <div><div class="eyebrow">${v === latest ? 'Latest · ' : ''}Tether ${v}</div>
     <h3>${title}</h3><p>${changes}</p>
     <div class="files">${files
       .map(([id, name, file]) => '<a href="' + base + file + '">' + icon(id) + name + '</a>')
       .join('')}</div>
     <a class="link" href="${repo}/releases/tag/v${v}">View release ${icon('ext')}</a>
     <a class="link" href="${repo}/tree/v${v}">Browse source ${icon('ext')}</a>
    </div>
    <div id="gallery"><button class="viewer" id="preview" aria-label="Enlarge release screenshot"><img loading="lazy" alt="">${icon('expand')}</button><div class="pager" id="pages"></div></div>`;
  pager($('#pages'), move);
  updateGallery();
  $('#preview').onclick = () => enlarge(version, slide);
  swipe($('#preview'), move);
}
function route() {
  const selected = releases.find(([v]) => location.hash === '#v' + v);
  if (selected) {
    release(selected);
    $('#versions').scrollIntoView({ block: 'start' });
  } else if (location.hash === '#releases' || !$('#preview')) release(releases[0]);
}
window.addEventListener('hashchange', route);
document.addEventListener('click', (e) => {
  if (location.hash.startsWith('#v') && e.target.closest('a')?.hash === location.hash) route();
});
let initial = prefersDark.matches;
try {
  const stored = localStorage.getItem('tether-theme');
  if (stored) initial = stored === 'dark';
} catch {}
setTheme(initial);
route();

// Draw the line family once. A short response to pointer movement has no idle timer.
const lines = Array.from({ length: 30 }, () => {
  const path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  $('#threads').append(path);
  return path;
});
function draw(offset) {
  lines.forEach((path, i) => {
    const t = i / (lines.length - 1);
    path.setAttribute(
      'd',
      `M-40 ${555 + 114 * t} C280 ${725 - 123 * t} 486 ${606 + 125 * t + offset} 815 ${380 + 40 * t} S1140 ${-65 + 380 * t - offset} 1490 ${170 - 195 * t}`,
    );
  });
}
draw(0);
if (!matchMedia('(prefers-reduced-motion: reduce)').matches) {
  let raf,
    current = 0,
    target = 0;
  function flow() {
    current += (target - current) * 0.12;
    draw(current);
    raf = Math.abs(target - current) > 0.15 ? requestAnimationFrame(flow) : 0;
  }
  function change(value) {
    target = value;
    if (!raf) raf = requestAnimationFrame(flow);
  }
  $('.hero').onpointermove = (e) => {
    const r = $('.hero').getBoundingClientRect();
    change(((e.clientY - r.top) / r.height - 0.5) * 128);
  };
  $('.hero').onpointerleave = () => change(0);
}
