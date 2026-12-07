package com.rudnam.thirty.core.testing

import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Sample days for tests and screenshots: a month and a bit of someone's
 * thread, with gaps, up to Sunday 6 December 2026, in English and Japanese.
 */
object Samples {
    val today: LocalDate = LocalDate.parse("2026-12-06")

    /** 08:05 on the sample day (UTC, which the screenshots use as the phone's zone). */
    val morning: Instant = Instant.parse("2026-12-06T08:05:00Z")

    private class Lived(val day: Int, val target: String, val line: String = "", val minutes: Int = 30)

    // Day of the month counted back from 6 December: 0 is today, 5 is 1 December, 6 is 30 November.
    private val en = listOf(
        Lived(1, "Sketch", "Sketched the balcony plants. First drawing in two years. Bad, but mine.", 34),
        Lived(3, "Walk, no phone", "Walked to the river. The water was louder than I remembered.", 41),
        Lived(4, "Read 30 pages", "Meditations, book four. Underlined more than I meant to."),
        Lived(5, "Guitar", "The slow song again. My fingers remember more than I do.", 30),
        Lived(6, "Fix the bike chain", "Fixed the bike chain myself.", 52),
        Lived(7, "Cook something new", "Cooked sinigang from memory. Too sour. Will try again.", 45),
        Lived(9, "Read 30 pages", "Read 40 pages of Meditations."),
        Lived(10, "Walk, no phone", "Walked, no phone.", 30),
        Lived(11, "Call Lola", "Called Lola."),
        Lived(12, "Stretch", "", 22),
        Lived(13, "Write to Mika", "A real letter, on paper. Three pages."),
        Lived(14, "Guitar"),
        Lived(16, "Sketch", "The kettle, the mug, the window."),
        Lived(17, "Walk, no phone", "First frost on the park benches."),
        Lived(18, "Read 30 pages", "", 36),
        Lived(19, "Clear the desk", "Found the old camera. It still works."),
        Lived(21, "Guitar", "Learned the bridge, finally."),
        Lived(22, "Call Lola", "She told the typhoon story again. I asked more this time.", 48),
        Lived(23, "Stretch"),
        Lived(25, "Walk, no phone", "Long way round, past the school."),
        Lived(26, "Sketch", "Hands are hard."),
        Lived(27, "Cook something new", "Miso soup from scratch.", 38),
        Lived(29, "Read 30 pages"),
        Lived(30, "Plant the bulbs", "Tulips, by the gate. See you in April.", 31),
        Lived(32, "Walk, no phone"),
        Lived(34, "Guitar", "Tuned it, and that was most of it.", 18),
    )

    private val ja = listOf(
        Lived(1, "スケッチ", "ベランダの植物を描いた。2年ぶりの絵。下手だけど、自分のもの。", 34),
        Lived(3, "スマホなしで散歩", "川まで歩いた。水の音が思っていたより大きかった。", 41),
        Lived(4, "30ページ読む", "『自省録』第四巻。思ったより線を引いた。"),
        Lived(5, "ギター", "またあのゆっくりした曲。指のほうが覚えている。", 30),
        Lived(6, "自転車のチェーンを直す", "自分でチェーンを直せた。", 52),
        Lived(7, "新しい料理を作る", "記憶だけでシニガンを作った。酸っぱすぎた。また今度。", 45),
        Lived(9, "30ページ読む", "『自省録』を40ページ。"),
        Lived(10, "スマホなしで散歩", "スマホを置いて歩いた。", 30),
        Lived(11, "ロラに電話する", "ロラに電話した。"),
        Lived(12, "ストレッチ", "", 22),
        Lived(13, "ミカに手紙を書く", "紙の手紙。3枚になった。"),
        Lived(14, "ギター"),
        Lived(16, "スケッチ", "やかん、マグカップ、窓。"),
        Lived(17, "スマホなしで散歩", "公園のベンチに初霜。"),
        Lived(18, "30ページ読む", "", 36),
        Lived(19, "机を片づける", "古いカメラが出てきた。まだ動く。"),
        Lived(21, "ギター", "やっとブリッジを覚えた。"),
        Lived(22, "ロラに電話する", "また台風の話。今回はもっと質問した。", 48),
        Lived(23, "ストレッチ"),
        Lived(25, "スマホなしで散歩", "学校の前を通って遠回り。"),
        Lived(26, "スケッチ", "手は難しい。"),
        Lived(27, "新しい料理を作る", "一から味噌汁を作った。", 38),
        Lived(29, "30ページ読む"),
        Lived(30, "球根を植える", "門のそばにチューリップ。4月にまた。", 31),
        Lived(32, "スマホなしで散歩"),
        Lived(34, "ギター", "チューニングだけで終わった。", 18),
    )

    private fun days(list: List<Lived>): List<Day> = list.map {
        val date = today.minusDays(it.day.toLong())
        val end = date.atTime(20, 0).toInstant(ZoneOffset.UTC)
        Day(date, it.target, status = Status.Done, elapsedMs = it.minutes * 60_000L, completedAt = end, line = it.line, updatedAt = end)
    }

    /** The days before today, newest first. */
    val past: List<Day> = days(en)
    val pastJa: List<Day> = days(ja)

    /** Today, chosen for after work. */
    val chosen = Day(today, "Call Lola", When.At(Moment.AfterWork), updatedAt = morning)
    val chosenJa = chosen.copy(target = "ロラに電話する")

    /** The line written after today's half hour. */
    const val LINE = "Lola told the story about the typhoon again. I asked more this time."
    const val LINE_JA = "ロラがまた台風の話をした。今回はもっと質問してみた。"
}
