// The introduction page at /. Links meant for the app (/#/...) and the app
// installed to a home screen are sent on to /app/.
import './styles.css';
import './landing.css';
import { language, setLanguage } from './language';

interface HeroPick {
  en: string;
  ja: string;
  whenEn: string;
  whenJa: string;
  deltaEn: string;
  deltaJa: string;
}

interface DaySample {
  dowEn: string;
  dowJa: string;
  minutes?: number;
  en?: string;
  ja?: string;
  noteEn?: string;
  noteJa?: string;
}

const HERO_PICKS: HeroPick[] = [
  {
    en: 'Call Lola',
    ja: 'ロラに電話する',
    whenEn: 'After work · 6:00 pm',
    whenJa: '仕事のあと · 18:00',
    deltaEn: 'In 9 h 55 min',
    deltaJa: 'あと9時間55分',
  },
  {
    en: 'Sketch',
    ja: 'スケッチ',
    whenEn: 'Tonight · 8:30 pm',
    whenJa: '今夜 · 20:30',
    deltaEn: 'In 12 h 25 min',
    deltaJa: 'あと12時間25分',
  },
  {
    en: 'Walk, no phone',
    ja: 'スマホなしで散歩',
    whenEn: 'Any time today',
    whenJa: '今日のいつでも',
    deltaEn: '30 min',
    deltaJa: '30分',
  },
];

// November of the sample days (internal/demo): done days have minutes and a
// target; rest days have only the weekday.
const NOVEMBER_DAYS: Record<number, DaySample> = {
  2: { dowEn: 'Mon 2', dowJa: '2 月', minutes: 18, en: 'Guitar', ja: 'ギター', noteEn: 'Tuned it, and that was most of it.', noteJa: 'チューニングして、それだけで終わった日。' },
  3: { dowEn: 'Tue 3', dowJa: '3 火' },
  4: { dowEn: 'Wed 4', dowJa: '4 水', minutes: 30, en: 'Walk, no phone', ja: 'スマホなしで散歩' },
  5: { dowEn: 'Thu 5', dowJa: '5 木' },
  6: { dowEn: 'Fri 6', dowJa: '6 金', minutes: 31, en: 'Plant the bulbs', ja: '球根を植える', noteEn: 'Tulips, by the gate. See you in April.', noteJa: '門のそばにチューリップ。また4月に。' },
  7: { dowEn: 'Sat 7', dowJa: '7 土', minutes: 30, en: 'Read 30 pages', ja: '30ページ読む' },
  8: { dowEn: 'Sun 8', dowJa: '8 日' },
  9: { dowEn: 'Mon 9', dowJa: '9 月', minutes: 38, en: 'Cook something new', ja: '新しい料理を作る', noteEn: 'Miso soup from scratch.', noteJa: '出汁から味噌汁を作った。' },
  10: { dowEn: 'Tue 10', dowJa: '10 火', minutes: 30, en: 'Sketch', ja: 'スケッチ', noteEn: 'Hands are hard.', noteJa: '手を描くのは難しい。' },
  11: { dowEn: 'Wed 11', dowJa: '11 水', minutes: 30, en: 'Walk, no phone', ja: 'スマホなしで散歩', noteEn: 'Long way round, past the school.', noteJa: '学校の前を通って遠回りした。' },
  12: { dowEn: 'Thu 12', dowJa: '12 木' },
  13: { dowEn: 'Fri 13', dowJa: '13 金', minutes: 30, en: 'Stretch', ja: 'ストレッチ' },
  14: { dowEn: 'Sat 14', dowJa: '14 土', minutes: 48, en: 'Call Lola', ja: 'ロラに電話する', noteEn: 'She told the typhoon story again. I asked more this time.', noteJa: 'また台風の時の話を聞いた。今回はもう少し詳しく聞いてみた。' },
  15: { dowEn: 'Sun 15', dowJa: '15 日', minutes: 30, en: 'Guitar', ja: 'ギター', noteEn: 'Learned the bridge, finally.', noteJa: 'ようやくサビの展開を覚えた。' },
  16: { dowEn: 'Mon 16', dowJa: '16 月' },
  17: { dowEn: 'Tue 17', dowJa: '17 火', minutes: 30, en: 'Clear the desk', ja: '机を片付ける', noteEn: 'Found the old camera. It still works.', noteJa: '古いカメラが出てきた。まだ動く。' },
  18: { dowEn: 'Wed 18', dowJa: '18 水', minutes: 36, en: 'Read 30 pages', ja: '30ページ読む' },
  19: { dowEn: 'Thu 19', dowJa: '19 木', minutes: 30, en: 'Walk, no phone', ja: 'スマホなしで散歩', noteEn: 'First frost on the park benches.', noteJa: '公園のベンチに初霜が降りていた。' },
  20: { dowEn: 'Fri 20', dowJa: '20 金', minutes: 30, en: 'Sketch', ja: 'スケッチ', noteEn: 'The kettle, the mug, the window.', noteJa: 'やかん、マグカップ、窓辺。' },
  21: { dowEn: 'Sat 21', dowJa: '21 土' },
  22: { dowEn: 'Sun 22', dowJa: '22 日', minutes: 30, en: 'Guitar', ja: 'ギター' },
  23: { dowEn: 'Mon 23', dowJa: '23 月', minutes: 30, en: 'Write to Mika', ja: 'ミカに手紙を書く', noteEn: 'A real letter, on paper. Three pages.', noteJa: '紙に書く本当の手紙。3ページ。' },
  24: { dowEn: 'Tue 24', dowJa: '24 火', minutes: 22, en: 'Stretch', ja: 'ストレッチ' },
  25: { dowEn: 'Wed 25', dowJa: '25 水', minutes: 30, en: 'Call Lola', ja: 'ロラに電話する', noteEn: 'Called Lola.', noteJa: 'ロラに電話した。' },
  26: { dowEn: 'Thu 26', dowJa: '26 木', minutes: 30, en: 'Walk, no phone', ja: 'スマホなしで散歩', noteEn: 'Walked, no phone.', noteJa: 'スマホを持たずに歩いた。' },
  27: { dowEn: 'Fri 27', dowJa: '27 金', minutes: 30, en: 'Read 30 pages', ja: '30ページ読む', noteEn: 'Read 40 pages of Meditations.', noteJa: '『自省録』を40ページ読んだ。' },
  28: { dowEn: 'Sat 28', dowJa: '28 土' },
  29: { dowEn: 'Sun 29', dowJa: '29 日', minutes: 45, en: 'Cook something new', ja: '新しい料理を作る', noteEn: 'Cooked sinigang from memory. Too sour. Will try again.', noteJa: '記憶を頼りにシニガンを作った。酸っぱすぎた。また挑戦する。' },
  30: { dowEn: 'Mon 30', dowJa: '30 月', minutes: 52, en: 'Fix the bike chain', ja: '自転車のチェーンを直す', noteEn: 'Fixed the bike chain myself.', noteJa: '自分で自転車のチェーンを直した。' },
};

let activePick = 0;
let activeDay = 23;
let sessionPaused = false;

const forApp = location.hash.startsWith('#/') || matchMedia('(display-mode: standalone)').matches;
if (forApp) location.replace('/app/' + location.search + location.hash);
else {
  wireHeroPicks();
  drawMonth();
  tickStill();
  translate();
  document.querySelector('#language-toggle')?.addEventListener('click', () => {
    setLanguage(language() === 'ja' ? 'en' : 'ja');
    translate();
  });
  revealOnScroll();
  offerDemo();
}

function wireHeroPicks() {
  const chips = document.querySelectorAll<HTMLButtonElement>('.sheet-picks .chip');
  if (!chips.length) return;
  chips.forEach((chip) => {
    chip.addEventListener('click', () => {
      const idx = Number(chip.dataset.pick ?? '0');
      if (Number.isNaN(idx) || !HERO_PICKS[idx]) return;
      activePick = idx;
      chips.forEach((c) => c.setAttribute('aria-pressed', String(c === chip)));
      renderActivePick();
    });
  });
}

function renderActivePick() {
  const pick = HERO_PICKS[activePick] ?? HERO_PICKS[0];
  const ja = language() === 'ja';
  const heroTarget = document.querySelector<HTMLElement>('#hero-target');
  const heroWhen = document.querySelector<HTMLElement>('#hero-when');
  const sessionTarget = document.querySelector<HTMLElement>('#session-target');
  const title = ja ? pick.ja : pick.en;

  if (heroTarget) heroTarget.textContent = title;
  if (sessionTarget) sessionTarget.textContent = title;
  if (heroWhen) {
    heroWhen.replaceChildren();
    const whenSpan = document.createElement('span');
    whenSpan.textContent = ja ? pick.whenJa : pick.whenEn;
    const sep = document.createElement('span');
    sep.className = 'faint';
    sep.textContent = '  ·  ';
    const deltaSpan = document.createElement('span');
    deltaSpan.className = 'ember-text';
    deltaSpan.textContent = ja ? pick.deltaJa : pick.deltaEn;
    heroWhen.append(whenSpan, sep, deltaSpan);
  }
}

// The still of a month in the thread: November of the sample days
// (internal/demo), one thin bar a day as tall as the time it took, a dot
// for a day missed, nothing before the first day.
function drawMonth() {
  const bars = document.querySelector<HTMLElement>('#still-bars');
  if (!bars) return;
  bars.replaceChildren();
  const canHover = matchMedia('(hover: hover)').matches;

  for (let day = 1; day <= 30; day++) {
    const sample = NOVEMBER_DAYS[day];
    if (!sample) {
      const spacer = document.createElement('span');
      spacer.className = 'bar-slot';
      spacer.setAttribute('aria-hidden', 'true');
      bars.append(spacer);
      continue;
    }

    const slot = document.createElement('button');
    slot.type = 'button';
    slot.className = 'bar-slot';
    slot.dataset.day = String(day);

    const mark = document.createElement('span');
    if (sample.minutes) {
      mark.className = 'bar-done';
      mark.style.setProperty('--i', String(day - 1));
      mark.style.height = `${Math.min(1, (0.5 * Math.min(60, Math.max(5, sample.minutes))) / 30) * 100}%`;
    } else {
      mark.className = 'bar-dot';
    }
    slot.append(mark);

    const select = () => selectDay(day);
    slot.addEventListener('click', select);
    slot.addEventListener('focus', select);
    if (canHover) slot.addEventListener('mouseenter', select);

    bars.append(slot);
  }

  selectDay(activeDay);
}

function selectDay(day: number) {
  if (!NOVEMBER_DAYS[day]) return;
  activeDay = day;
  document.querySelectorAll<HTMLButtonElement>('#still-bars button.bar-slot').forEach((slot) => {
    const isSelected = Number(slot.dataset.day) === day;
    slot.classList.toggle('active', isSelected);
    slot.setAttribute('aria-pressed', String(isSelected));
  });
  renderLedgerEntry();
}

function renderLedgerEntry() {
  const ja = language() === 'ja';
  document.querySelectorAll<HTMLButtonElement>('#still-bars button.bar-slot').forEach((slot) => {
    const day = Number(slot.dataset.day);
    const sample = NOVEMBER_DAYS[day];
    if (!sample) return;
    if (sample.minutes) {
      slot.setAttribute(
        'aria-label',
        ja ? `11月${day}日 · ${sample.ja} (${sample.minutes}分)` : `Nov ${day} · ${sample.en} (${sample.minutes} min)`,
      );
    } else {
      slot.setAttribute('aria-label', ja ? `11月${day}日 · お休み` : `Nov ${day} · Off day`);
    }
  });

  const entry = document.querySelector<HTMLElement>('#ledger-entry');
  const sample = NOVEMBER_DAYS[activeDay];
  if (!entry || !sample) return;

  entry.replaceChildren();
  const dateEl = document.createElement('span');
  dateEl.className = 'row-date';
  dateEl.textContent = ja ? sample.dowJa : sample.dowEn;

  const body = document.createElement('div');
  body.className = 'row-body';

  if (sample.minutes && sample.en && sample.ja) {
    const target = document.createElement('span');
    target.className = 'row-target';
    target.textContent = ja ? `${sample.ja} · ${sample.minutes}分` : `${sample.en} · ${sample.minutes} min`;
    body.append(target);

    if (sample.noteEn && sample.noteJa) {
      const words = document.createElement('p');
      words.className = 'words';
      words.textContent = ja ? sample.noteJa : sample.noteEn;
      body.append(words);
    }
  } else {
    const rest = document.createElement('span');
    rest.className = 'row-target muted';
    rest.textContent = ja ? 'お休みの日' : 'Off day';
    body.append(rest);
  }

  entry.append(dateEl, body);
}

// Quietly tick the half-hour session (24:10 counting down) so it feels alive,
// and let visitors pause or resume it.
function tickStill() {
  const timer = document.querySelector<HTMLElement>('#session-timer');
  const fill = document.querySelector<HTMLElement>('.session-fill');
  const hairline = document.querySelector<HTMLElement>('.landing-session .hairline');
  const toggle = document.querySelector<HTMLButtonElement>('#session-toggle');
  if (!timer) return;

  if (toggle) {
    toggle.addEventListener('click', () => {
      sessionPaused = !sessionPaused;
      timer.classList.toggle('dim', sessionPaused);
      hairline?.classList.toggle('paused', sessionPaused);
      toggle.setAttribute('aria-pressed', String(sessionPaused));
      renderSessionToggle();
    });
  }

  if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const startSec = 24 * 60 + 10;
  let sec = startSec;
  setInterval(() => {
    if (sessionPaused) return;
    sec = sec > 22 * 60 ? sec - 1 : startSec;
    const m = String(Math.floor(sec / 60)).padStart(2, '0');
    const s = String(sec % 60).padStart(2, '0');
    timer.textContent = `${m}:${s}`;
    if (fill) fill.style.width = `${(sec / 1800) * 100}%`;
  }, 1000);
}

function renderSessionToggle() {
  const toggle = document.querySelector<HTMLButtonElement>('#session-toggle');
  if (!toggle) return;
  const ja = language() === 'ja';
  if (sessionPaused) {
    toggle.textContent = ja ? '再開' : 'Resume';
  } else {
    toggle.textContent = ja ? '一時停止' : 'Pause';
  }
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
  document.querySelectorAll<HTMLElement>('[data-ja-aria]').forEach((el) => {
    el.dataset.enAria ??= el.getAttribute('aria-label') ?? '';
    el.setAttribute('aria-label', ja ? el.dataset.jaAria! : el.dataset.enAria);
  });
  const description = document.querySelector<HTMLMetaElement>('meta[data-ja-content]');
  if (description) {
    description.dataset.en ??= description.content;
    description.content = ja ? description.dataset.jaContent! : description.dataset.en;
  }
  // The switch names the other language, in that language.
  const toggle = document.querySelector<HTMLElement>('#language-toggle');
  if (toggle) toggle.lang = ja ? 'en' : 'ja';

  renderActivePick();
  renderLedgerEntry();
  renderSessionToggle();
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
