// Package demo fills a visitor's throwaway demo account with sample data,
// so they can see the app as it looks in use without making an account
// (DEMO, README.md). The account itself (no password, deleted after a day)
// is internal/account's; see its demo.go.
//
// The sample is a month and a bit of someone's thread, with gaps, up to
// yesterday, in English and Japanese: the same days the Android app's
// screenshots show (android/core/testing, Samples.kt). Today is left for
// the visitor to choose. The preview's seed (e2e/seed) adds the same days.
package demo

import (
	"context"
	"time"

	"github.com/rudnam/thirty/internal/days"
)

// lived is a day done: how many days before today, what, the line, and
// how many minutes it took (thirty when zero).
type lived struct {
	ago     int
	target  string
	line    string
	minutes int
}

var sample = map[string][]lived{
	"en": {
		{1, "Sketch", "Sketched the balcony plants. First drawing in two years. Bad, but mine.", 34},
		{3, "Walk, no phone", "Walked to the river. The water was louder than I remembered.", 41},
		{4, "Read 30 pages", "Meditations, book four. Underlined more than I meant to.", 0},
		{5, "Guitar", "The slow song again. My fingers remember more than I do.", 30},
		{6, "Fix the bike chain", "Fixed the bike chain myself.", 52},
		{7, "Cook something new", "Cooked sinigang from memory. Too sour. Will try again.", 45},
		{9, "Read 30 pages", "Read 40 pages of Meditations.", 0},
		{10, "Walk, no phone", "Walked, no phone.", 30},
		{11, "Call Lola", "Called Lola.", 0},
		{12, "Stretch", "", 22},
		{13, "Write to Mika", "A real letter, on paper. Three pages.", 0},
		{14, "Guitar", "", 0},
		{16, "Sketch", "The kettle, the mug, the window.", 0},
		{17, "Walk, no phone", "First frost on the park benches.", 0},
		{18, "Read 30 pages", "", 36},
		{19, "Clear the desk", "Found the old camera. It still works.", 0},
		{21, "Guitar", "Learned the bridge, finally.", 0},
		{22, "Call Lola", "She told the typhoon story again. I asked more this time.", 48},
		{23, "Stretch", "", 0},
		{25, "Walk, no phone", "Long way round, past the school.", 0},
		{26, "Sketch", "Hands are hard.", 0},
		{27, "Cook something new", "Miso soup from scratch.", 38},
		{29, "Read 30 pages", "", 0},
		{30, "Plant the bulbs", "Tulips, by the gate. See you in April.", 31},
		{32, "Walk, no phone", "", 0},
		{34, "Guitar", "Tuned it, and that was most of it.", 18},
	},
	"ja": {
		{1, "スケッチ", "ベランダの植物を描いた。2年ぶりの絵。下手だけど、自分のもの。", 34},
		{3, "スマホなしで散歩", "川まで歩いた。水の音が思っていたより大きかった。", 41},
		{4, "30ページ読む", "『自省録』第四巻。思ったより線を引いた。", 0},
		{5, "ギター", "またあのゆっくりした曲。指のほうが覚えている。", 30},
		{6, "自転車のチェーンを直す", "自分でチェーンを直せた。", 52},
		{7, "新しい料理を作る", "記憶だけでシニガンを作った。酸っぱすぎた。また今度。", 45},
		{9, "30ページ読む", "『自省録』を40ページ。", 0},
		{10, "スマホなしで散歩", "スマホを置いて歩いた。", 30},
		{11, "ロラに電話する", "ロラに電話した。", 0},
		{12, "ストレッチ", "", 22},
		{13, "ミカに手紙を書く", "紙の手紙。3枚になった。", 0},
		{14, "ギター", "", 0},
		{16, "スケッチ", "やかん、マグカップ、窓。", 0},
		{17, "スマホなしで散歩", "公園のベンチに初霜。", 0},
		{18, "30ページ読む", "", 36},
		{19, "机を片づける", "古いカメラが出てきた。まだ動く。", 0},
		{21, "ギター", "やっとブリッジを覚えた。", 0},
		{22, "ロラに電話する", "また台風の話。今回はもっと質問した。", 48},
		{23, "ストレッチ", "", 0},
		{25, "スマホなしで散歩", "学校の前を通って遠回り。", 0},
		{26, "スケッチ", "手は難しい。", 0},
		{27, "新しい料理を作る", "一から味噌汁を作った。", 38},
		{29, "30ページ読む", "", 0},
		{30, "球根を植える", "門のそばにチューリップ。4月にまた。", 31},
		{32, "スマホなしで散歩", "", 0},
		{34, "ギター", "チューニングだけで終わった。", 18},
	},
}

// Days returns the sample days in lang ("en" or "ja"; English otherwise),
// dated before now's date in zone, each done at 8 pm.
func Days(lang string, now time.Time, zone *time.Location) []days.Day {
	list, ok := sample[lang]
	if !ok {
		list = sample["en"]
	}
	local := now.In(zone)
	today := time.Date(local.Year(), local.Month(), local.Day(), 0, 0, 0, 0, zone)
	out := make([]days.Day, 0, len(list))
	for _, l := range list {
		date := today.AddDate(0, 0, -l.ago)
		minutes := l.minutes
		if minutes == 0 {
			minutes = 30
		}
		done := date.Add(20 * time.Hour).UTC()
		out = append(out, days.Day{
			Date:        date.Format(time.DateOnly),
			Target:      l.target,
			Status:      "done",
			ElapsedMs:   int64(minutes) * 60_000,
			CompletedAt: &done,
			Line:        l.line,
			UpdatedAt:   done,
		})
	}
	return out
}

// Filler returns the function that fills a new demo account, in lang ("en"
// or "ja"), dated in the visitor's time zone.
func Filler(store *days.Store) func(ctx context.Context, userID int64, lang string, zone *time.Location) error {
	return func(ctx context.Context, userID int64, lang string, zone *time.Location) error {
		for _, d := range Days(lang, time.Now(), zone) {
			if _, err := store.Put(ctx, userID, d); err != nil {
				return err
			}
		}
		return nil
	}
}
