// Sample days for the browser tests: the same as internal/demo (and the
// Android screenshots), counted back from a given today, so tests that pin
// the clock get the same thread every time.

/** [days before today, target, line, minutes (30 if 0)] */
const sample = {
  en: [
    [1, "Sketch", "Sketched the balcony plants. First drawing in two years. Bad, but mine.", 34],
    [3, "Walk, no phone", "Walked to the river. The water was louder than I remembered.", 41],
    [4, "Read 30 pages", "Meditations, book four. Underlined more than I meant to.", 0],
    [5, "Guitar", "The slow song again. My fingers remember more than I do.", 30],
    [6, "Fix the bike chain", "Fixed the bike chain myself.", 52],
    [7, "Cook something new", "Cooked sinigang from memory. Too sour. Will try again.", 45],
    [9, "Read 30 pages", "Read 40 pages of Meditations.", 0],
    [10, "Walk, no phone", "Walked, no phone.", 30],
    [11, "Call Lola", "Called Lola.", 0],
    [12, "Stretch", "", 22],
    [13, "Write to Mika", "A real letter, on paper. Three pages.", 0],
    [14, "Guitar", "", 0],
    [16, "Sketch", "The kettle, the mug, the window.", 0],
    [17, "Walk, no phone", "First frost on the park benches.", 0],
    [18, "Read 30 pages", "", 36],
    [19, "Clear the desk", "Found the old camera. It still works.", 0],
    [21, "Guitar", "Learned the bridge, finally.", 0],
    [22, "Call Lola", "She told the typhoon story again. I asked more this time.", 48],
    [23, "Stretch", "", 0],
    [25, "Walk, no phone", "Long way round, past the school.", 0],
    [26, "Sketch", "Hands are hard.", 0],
    [27, "Cook something new", "Miso soup from scratch.", 38],
    [29, "Read 30 pages", "", 0],
    [30, "Plant the bulbs", "Tulips, by the gate. See you in April.", 31],
    [32, "Walk, no phone", "", 0],
    [34, "Guitar", "Tuned it, and that was most of it.", 18],
  ],
  ja: [
    [1, "スケッチ", "ベランダの植物を描いた。2年ぶりの絵。下手だけど、自分のもの。", 34],
    [3, "スマホなしで散歩", "川まで歩いた。水の音が思っていたより大きかった。", 41],
    [4, "30ページ読む", "『自省録』第四巻。思ったより線を引いた。", 0],
    [5, "ギター", "またあのゆっくりした曲。指のほうが覚えている。", 30],
    [6, "自転車のチェーンを直す", "自分でチェーンを直せた。", 52],
    [7, "新しい料理を作る", "記憶だけでシニガンを作った。酸っぱすぎた。また今度。", 45],
    [9, "30ページ読む", "『自省録』を40ページ。", 0],
    [10, "スマホなしで散歩", "スマホを置いて歩いた。", 30],
    [11, "ロラに電話する", "ロラに電話した。", 0],
    [12, "ストレッチ", "", 22],
    [13, "ミカに手紙を書く", "紙の手紙。3枚になった。", 0],
    [14, "ギター", "", 0],
    [16, "スケッチ", "やかん、マグカップ、窓。", 0],
    [17, "スマホなしで散歩", "公園のベンチに初霜。", 0],
    [18, "30ページ読む", "", 36],
    [19, "机を片づける", "古いカメラが出てきた。まだ動く。", 0],
    [21, "ギター", "やっとブリッジを覚えた。", 0],
    [22, "ロラに電話する", "また台風の話。今回はもっと質問した。", 48],
    [23, "ストレッチ", "", 0],
    [25, "スマホなしで散歩", "学校の前を通って遠回り。", 0],
    [26, "スケッチ", "手は難しい。", 0],
    [27, "新しい料理を作る", "一から味噌汁を作った。", 38],
    [29, "30ページ読む", "", 0],
    [30, "球根を植える", "門のそばにチューリップ。4月にまた。", 31],
    [32, "スマホなしで散歩", "", 0],
    [34, "ギター", "チューニングだけで終わった。", 18],
  ],
};

/** YYYY-MM-DD n days from date. */
function addDays(date, n) {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

/** The sample's days in lang, before today (YYYY-MM-DD), as the API takes them. */
function sampleDays(today, lang = 'en') {
  return sample[lang].map(([ago, target, line, minutes]) => {
    const date = addDays(today, -ago);
    const done = `${date}T20:00:00.000Z`;
    return {
      date, target, at: '', status: 'done', elapsed_ms: (minutes || 30) * 60_000, run_started_at: null,
      rolled_from: null, completed_at: done, line, updated_at: done,
    };
  });
}

module.exports = { sampleDays, addDays };
