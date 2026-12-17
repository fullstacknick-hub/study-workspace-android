package app.studyworkspace.data

import app.studyworkspace.core.model.Anchor
import app.studyworkspace.core.model.Course
import app.studyworkspace.core.model.GlossaryEntry
import app.studyworkspace.core.model.Passage
import app.studyworkspace.core.model.Source
import app.studyworkspace.core.model.SourceType

/**
 * Sample material bundled with the thin slice so the whole loop runs before import is
 * built. Written for this prototype; replace with a real chapter once the course and the
 * language pair are confirmed.
 */
object SampleCourse {
    val course = Course("econ101", "Microeconomics", "Spring 2027", "en")

    val chapter = Source(
        id = "ch4", title = "Ch. 4 Elasticity", courseId = course.id, language = "en",
        type = SourceType.PDF, importedAtEpochMs = 1_765_900_000_000,
    )

    const val PAGE = 12
    const val HEADING = "4.3 What makes demand elastic"
    const val HEADING_ZH = "4.3 什么使需求富有弹性"

    private val paragraphs = listOf(
        "Price elasticity of demand measures how strongly the quantity demanded responds to a change in price: " +
            "the percentage change in quantity divided by the percentage change in price.",
        "Demand tends to be more elastic over longer time horizons. When the price of petrol rises, drivers can do " +
            "little in the first week, but within a few years many have bought smaller cars, moved closer to work or " +
            "switched to public transport.",
        "Goods with close substitutes, such as one brand of breakfast cereal, have more elastic demand than goods " +
            "with few substitutes, such as insulin.",
        "The share of income spent on a good matters as well. A 10% rise in the price of salt goes almost " +
            "unnoticed; a 10% rise in rent does not.",
    )

    /** Translations shown in demo mode, as a model would return them. */
    val demoTranslations = listOf(
        "需求价格弹性衡量需求量对价格变化的反应程度：需求量变化的百分比除以价格变化的百分比。",
        "需求在较长的时间范围内往往更具弹性。汽油价格上涨时，司机在第一周几乎无能为力，但几年之内，许多人已经换了更小的车、搬到离工作地点更近的地方，或改乘公共交通。",
        "有相近替代品的商品（例如某一品牌的早餐麦片）比几乎没有替代品的商品（例如胰岛素）需求弹性更大。",
        "在某种商品上的支出占收入的比例也很重要。盐价上涨10%几乎无人察觉；房租上涨10%则不然。",
    )

    val passages: List<Passage> = run {
        var offset = 0
        paragraphs.mapIndexed { i, text ->
            val p = Passage(
                id = "ch4:p$PAGE:${i + 1}", sourceId = chapter.id,
                anchor = Anchor(chapter.id, PAGE, offset, offset + text.length), text = text, language = "en",
            )
            offset += text.length + 2
            p
        }
    }

    val glossary = listOf(
        GlossaryEntry("elasticity", "弹性", "How strongly one quantity responds to a change in another.", "economics", locked = true),
        GlossaryEntry("substitute", "替代品", "A good that can be used in place of another.", "economics", locked = true),
    )

    /** Other sources listed in the Library. Only the chapter opens in the slice. */
    val otherSources = listOf(
        "Lecture 6 slides: Elasticity" to "Slides PDF · 24 pages · version 2",
        "Tutorial notes, 10 December" to "Photo · read from image, verify",
    )
}
