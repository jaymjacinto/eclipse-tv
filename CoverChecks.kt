import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale

fun main() {
    val sources = listOf(Size(440f,660f),Size(600f,600f),Size(1280f,720f),Size(600f,900f),Size(480f,960f))
    val cards = listOf(.54f, .68f).map { fraction -> Size(1080f * fraction * .525f, 1080f * fraction * .76f) }
    for (card in cards) for (src in sources) {
        val scale = ContentScale.Crop.computeScaleFactor(src,card)
        check(scale.scaleX == scale.scaleY)
        check(scale.scaleX * src.width >= card.width - 0.01f)
        check(scale.scaleY * src.height >= card.height - 0.01f)
    }
    val fit = ContentScale.Fit.computeScaleFactor(sources.first(),cards.first())
    println("Fit mode side gap per edge at 1080p = " + (cards.first().width - fit.scaleX * sources.first().width)/2)
    println("10 full coverage and aspect ratio checks passed")
}
