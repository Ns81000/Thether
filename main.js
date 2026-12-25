'use strict';
const $ = (selector) => document.querySelector(selector);
const repo = 'https://github.com/Ns81000/Thether';
const latest = '4.0.1';
const icon = (id) => '<svg aria-hidden="true"><use href="#' + id + '"/></svg>';
const releases = [
  [
    latest,
    'Files and performance, from your phone',
    'Transfer files with Drop, check resource use with Pulse and keep your PC awake from Home. Enable optional pages on Windows. This stable release replaces the 4.0.0 preview.',
  ],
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
// A slide represents one screen. A theme change keeps that screen selected.
const screens = [
  ['dashboard', 'Android · Dashboard'],
  ['pair', 'Android · Pairing'],
  ['lock', 'Android · App lock'],
  ['setup', 'Windows · Relay setup'],
  ['manage', 'Windows · Pairing'],
  ['connected', 'Windows · Connected'],
  ['files', 'Android · Tether Drop'],
  ['browse', 'Android · Files'],
  ['pulse', 'Android · Pulse'],
];
const countFor = (v) => v === latest ? screens.length : ['3.0.0', '2.1.0'].includes(v) ? 6 : 5;
let version = latest;
let dark = initialTheme === 'dark';
let slide = 0;
let zoomIndex = 0;
let zoomVersion = latest;
const dialog = $('dialog');
const adapted = (v, i) => dark && v !== latest && v !== '3.0.0' && i >= 3;
const caption = (v, i) => screens[i][1] + ' · ' + (i + 1) + '/' + countFor(v);
function url(v, index, small = true) {
  const needsSmall = small && (index < 3 || index >= 6) && v !== '1.0.0';
  const suffix = needsSmall ? (index === 0 && v === latest ? heroSize : '-small') : '';
  return `assets/${v}/${screens[index][0]}-${dark ? 'dark' : 'light'}${suffix}.webp`;
}
function describe(v, i) {
  return `Tether ${v} · ${screens[i][1]} · ${dark ? 'Dark' : 'Light'}${adapted(v, i) ? ' (site-only adaptation)' : ''}`;
}
// Hold the dashboard nodes and a few adjacent previews. A reusable node
// can be attached synchronously even on phones with a slow disk cache.
const previews = new Map();
function prepared(v, i, priority = 'auto') {
  const path = url(v, i);
  let img = previews.get(path);
  if (!img || (img.complete && !img.naturalWidth)) {
    img = new Image();
    img.alt = describe(v, i);
    img.fetchPriority = priority;
    img.src = path;
    img.decode().catch(() => {
      if (previews.get(path) === img) previews.delete(path);
    });
  }
  previews.delete(path);
  previews.set(path, img);
  if (priority === 'auto') img.fetchPriority = 'auto';
  if (previews.size > 10) {
    for (const [key, entry] of previews) {
      if (!entry.isConnected && !key.includes('/dashboard-')) {
        previews.delete(key);
        break;
      }
    }
  }
  return img;
}
let galleryNear = !('IntersectionObserver' in window);
if (!galleryNear) {
  const observer = new IntersectionObserver(
    ([entry]) => {
      galleryNear = entry.isIntersecting;
      if (galleryNear) warmNeighbors(version, slide);
    },
    { rootMargin: '450px' },
  );
  observer.observe($('#gallery'));
}
function warmNeighbors(v, i) {
  if (!galleryNear || navigator.connection?.saveData) return;
  const count = countFor(v);
  prepared(v, (i + 1) % count, 'low');
  prepared(v, (i + count - 1) % count, 'low');
}
function showImage(el, v, i) {
  // Replace the old theme's pixels immediately, even on a cold connection.
  const next = new Image();
  for (const attr of ['id', 'width', 'height']) {
    if (el.hasAttribute(attr)) next.setAttribute(attr, el.getAttribute(attr));
  }
  if (el.closest('.devices')) next.fetchPriority = 'high';
  next.alt = describe(v, i);
  if (el.closest('#walkthrough') && !el.hasAttribute('src')) next.fetchPriority = 'low';
  next.src = url(v, i);
  el.replaceWith(next);
  return next;
}
function setTheme(night) {
  dark = night;
  document.documentElement.classList.toggle('dark', dark);
  $('meta[name=theme-color]').content = dark ? '#10141e' : '#fafbff';
  $('link[rel="icon"]').href = dark ? 'assets/app-dark.svg' : 'assets/app.svg';
  $('#theme').innerHTML = icon(dark ? 'sun' : 'moon');
  $('#theme').setAttribute('aria-label', 'Switch to ' + (dark ? 'light' : 'dark') + ' theme');
  previews.clear();
  showImage($('.pc img'), latest, 5);
  showImage($('.phone img'), latest, 0);
  updateStep();
  paintFeature();
  if ($('#preview img').hasAttribute('src')) updateGallery();
  if (dialog.open) lightStep(0);
  else $('#light-image').removeAttribute('src');
  for (const [v] of releases) prepared(v, 0, 'low');
}
$('#theme').onclick = () => {
  setTheme(!dark);
  themeChoice = dark ? 'dark' : 'light';
  try {
    localStorage.setItem('tether-theme', themeChoice);
  } catch {}
};
prefersDark.onchange = (e) => {
  if (!themeChoice) setTheme(e.matches);
};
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
  const el = $('#preview img');
  const img = prepared(version, slide);
  if (el !== img) el.replaceWith(img);
  $('#pages span').textContent = caption(version, slide);
  $('#gallery .adapted').hidden = !adapted(version, slide);
  warmNeighbors(version, slide);
}
function move(delta) {
  const count = countFor(version);
  slide = (slide + delta + count) % count;
  updateGallery();
}
function lightStep(delta) {
  const count = countFor(zoomVersion);
  zoomIndex = (zoomIndex + delta + count) % count;
  const image = showImage($('#light-image'), zoomVersion, zoomIndex);
  const full = url(zoomVersion, zoomIndex, false);
  // Keep the fast preview visible while the full-size, lossless copy decodes.
  if (image.getAttribute('src') !== full) {
    const detail = new Image();
    detail.src = full;
    detail
      .decode()
      .then(() => {
        if (image.isConnected && dialog.open) image.src = full;
      })
      .catch(() => {
        /* Keep the preview if the network is interrupted. */
      });
  }
  $('#light-title').textContent = 'Tether ' + zoomVersion;
  $('#light-pages span').textContent = caption(zoomVersion, zoomIndex);
  $('dialog .adapted').hidden = !adapted(zoomVersion, zoomIndex);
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
$('.pc').onclick = () => enlarge(latest, 5);
$('.phone').onclick = () => enlarge(latest, 0);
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
swipe(dialog, lightStep);
const steps = [...document.querySelectorAll('details')];
let currentStep = 0;
function updateStep() {
  const index = [3, 1, 0][currentStep];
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
  .map(([v]) => {
    const mark = v === latest || v === '3.0.0' ? 'current' : v === '1.0.0' ? 'classic' : 'wave';
    return `<a href="#v${v}" data-version="${v}"><svg class="version-icon" aria-hidden="true"><use href="#app-${mark}"/></svg>${v}</a>`;
  })
  .join('');
pager($('#pages'), move);
$('#preview').onclick = () => enlarge(version, slide);
swipe($('#preview'), move);
function release(selected) {
  const [v, title, changes] = selected;
  version = v;
  slide = 0;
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
  $('#release-info').innerHTML = `
    <div class="eyebrow">${v === latest ? 'Latest stable · ' : ''}Tether ${v}</div>
     <h3>${title}</h3><p>${changes}</p>
     <div class="files">${files
       .map(([id, name, file]) => '<a href="' + base + file + '">' + icon(id) + name + '</a>')
       .join('')}</div>
     <a class="link" href="${repo}/releases/tag/v${v}">View release ${icon('ext')}</a>
     <a class="link" href="${repo}/tree/v${v}">Browse source ${icon('ext')}</a>
`;
  updateGallery();
}
function route() {
  const selected = releases.find(([v]) => location.hash === '#v' + v);
  if (selected) {
    release(selected);
    $('#versions').scrollIntoView({ block: 'start' });
  } else if (location.hash === '#releases' || !$('#preview img').hasAttribute('src'))
    release(releases[0]);
}
// Version tabs update during the click, without a deferred hashchange or scroll animation.
$('#versions').addEventListener('click', (e) => {
  const link = e.target.closest('a[data-version]');
  if (!link || e.button || e.ctrlKey || e.metaKey || e.altKey || e.shiftKey) return;
  e.preventDefault();
  if (location.hash !== link.hash) history.pushState(null, '', link.hash);
  release(releases.find(([v]) => v === link.dataset.version));
});
window.addEventListener('hashchange', route);
document.addEventListener('click', (e) => {
  if (
    !e.defaultPrevented &&
    location.hash.startsWith('#v') &&
    e.target.closest('a')?.hash === location.hash
  )
    route();
});
// Keep the preview independent of the release gallery and reuse its image cache.
const featureButtons = [...document.querySelectorAll('.switcher button')];
const featureScreens = [7, 8, 0];
const featureCopy = [
  [$('#feature-title').textContent, $('#feature-copy p').textContent],
  ['What’s using your PC?', 'See CPU and GPU activity, memory, storage and network speeds. Pulse samples while you’re looking and stops when you leave the page.'],
  ['Keep your PC awake.', 'Start a long download, then turn on Never sleep from your phone. You can switch the display off separately or lock the PC with one tap.'],
];
let feature = 0;
const signalLines = Array.from({ length: 26 }, () => {
  const path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  $('.signal g').append(path);
  return path;
});
function paintFeature() {
  showImage($('#feature-preview img'), latest, featureScreens[feature]);
  if (!navigator.connection?.saveData) {
    for (const index of featureScreens) prepared(latest, index, 'low');
  }
}
function chooseFeature(index) {
  feature = (index + featureButtons.length) % featureButtons.length;
  featureButtons.forEach((b, i) => b.setAttribute('aria-pressed', String(i === feature)));
  $('#feature-title').textContent = featureCopy[feature][0];
  $('#feature-copy p').textContent = featureCopy[feature][1];
  signalLines.forEach((path, n) => {
    const t = n / (signalLines.length - 1);
    const y = 160 * t;
    const shapes = [
      `M-2 ${390 + y} C135 ${430 - y} 156 ${90 + y} 300 316 S485 ${110 + y} 602 ${120 - y}`,
      `M-2 ${280 + y / 2} Q45 ${285 + y / 3} 64 ${175 + y / 2} T132 ${325 + y} L295 270 L430 330 Q454 ${330 + y / 3} 495 ${145 + y / 2} T602 ${270 + y / 2}`,
      `M-2 ${185 + y} C125 ${40 + y} 114 ${375 + y} 332 294 S492 ${490 - y} 602 ${330 + y}`,
    ];
    path.setAttribute('d', shapes[feature]);
  });
  paintFeature();
}
featureButtons.forEach((b, i) => {
  b.onclick = () => chooseFeature(i);
  b.onkeydown = (e) => {
    if (!['ArrowLeft', 'ArrowRight'].includes(e.key)) return;
    e.preventDefault();
    chooseFeature(i + (e.key === 'ArrowRight' ? 1 : -1));
    featureButtons[feature].focus();
  };
});
$('#feature-preview').onclick = () => enlarge(latest, featureScreens[feature]);
swipe($('.feature-stage'), (delta) => chooseFeature(feature + delta));
chooseFeature(0);
setTheme(initialTheme === 'dark');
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
