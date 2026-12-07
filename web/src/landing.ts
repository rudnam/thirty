// The introduction page at /. Links meant for the app (/#/...) and the app
// installed to a home screen are sent on to /app/.
import './styles.css';
import './landing.css';
import { language, setLanguage } from './language';

const forApp = location.hash.startsWith('#/') || matchMedia('(display-mode: standalone)').matches;
if (forApp) location.replace('/app/' + location.search + location.hash);
else {
  translate();
  document.querySelector('#language-toggle')?.addEventListener('click', () => {
    setLanguage(language() === 'ja' ? 'en' : 'ja');
    translate();
  });
  revealOnScroll();
  offerDemo();
  drawMonth();
  tickStill();
}

// The still of a month in the thread: November of the sample days
// (internal/demo), one thin bar a day as tall as the time it took, a dot
// for a day missed, nothing before the first day.
function drawMonth() {
  const bars = document.querySelector<HTMLElement>('#still-bars');
  if (!bars) return;
  const minutes: Record<number, number> = {
    2: 18, 4: 30, 6: 31, 7: 30, 9: 38, 10: 30, 11: 30, 13: 30, 14: 48, 15: 30, 17: 30, 18: 36, 19: 30, 20: 30,
    22: 30, 23: 30, 24: 22, 25: 30, 26: 30, 27: 30, 29: 45, 30: 52,
  };
  for (let day = 1; day <= 30; day++) {
    const slot = document.createElement('span');
    slot.className = 'bar-slot';
    const mark = document.createElement('span');
    if (minutes[day]) {
      mark.className = 'bar-done';
      mark.style.setProperty('--i', String(day - 1));
      mark.style.height = `${Math.min(1, (0.5 * Math.min(60, Math.max(5, minutes[day]))) / 30) * 100}%`;
    } else if (day > 1) mark.className = 'bar-dot';
    slot.append(mark);
    bars.append(slot);
  }
}

// Quietly tick the hero's dark session still (24:10 counting down) so it feels alive.
function tickStill() {
  if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const timer = document.querySelector<HTMLElement>('.still-dark .timer');
  const fill = document.querySelector<HTMLElement>('.still-dark .still-fill');
  if (!timer) return;
  const startSec = 24 * 60 + 10;
  let sec = startSec;
  setInterval(() => {
    sec = sec > 22 * 60 ? sec - 1 : startSec;
    const m = String(Math.floor(sec / 60)).padStart(2, '0');
    const s = String(sec % 60).padStart(2, '0');
    timer.textContent = `${m}:${s}`;
    if (fill) fill.style.width = `${(sec / 1800) * 100}%`;
  }, 1000);
}

// "Try the demo" shows only when the server offers demos (DEMO).
function offerDemo() {
  fetch('/api/auth/options')
    .then((r) => (r.ok ? r.json() : null))
    .then((o: { demo?: boolean } | null) => {
      if (o?.demo) document.querySelectorAll<HTMLElement>('[data-demo-hidden]').forEach((el) => (el.hidden = false));
    })
    .catch(() => {}); // without it, the page simply has no demo button
}

// The page is written in English; each text's Japanese is in its data-ja
// (HTML, ours). The English is kept in data-en to switch back.
function translate() {
  const ja = language() === 'ja';
  document.querySelectorAll<HTMLElement>('[data-ja]').forEach((el) => {
    el.dataset.en ??= el.innerHTML;
    el.innerHTML = ja ? el.dataset.ja! : el.dataset.en;
  });
  const description = document.querySelector<HTMLMetaElement>('meta[data-ja-content]');
  if (description) {
    description.dataset.en ??= description.content;
    description.content = ja ? description.dataset.jaContent! : description.dataset.en;
  }
  // The switch names the other language, in that language.
  const toggle = document.querySelector<HTMLElement>('#language-toggle');
  if (toggle) toggle.lang = ja ? 'en' : 'ja';
}

// Sections fade up as they come into view, once each. With reduced motion
// (or no IntersectionObserver) nothing is hidden in the first place.
function revealOnScroll() {
  if (matchMedia('(prefers-reduced-motion: reduce)').matches || !('IntersectionObserver' in window)) return;
  document.documentElement.classList.add('motion');
  const seen = new IntersectionObserver(
    (entries) => {
      for (const e of entries) {
        if (!e.isIntersecting) continue;
        e.target.classList.add('in');
        seen.unobserve(e.target);
      }
    },
    { rootMargin: '0px 0px -12% 0px' },
  );
  document.querySelectorAll('.reveal').forEach((el) => seen.observe(el));
}
