package com.example.khitomiviewer.repository

import com.example.khitomiviewer.api.HitomiApi
import com.example.khitomiviewer.json.GalleryInfo

class HitomiRepository(private val hitomiApi: HitomiApi) {
    suspend fun fetchGgjsInfo(): GgjsInfo {
        val ggjs = hitomiApi.getGgjs()
        val o1 = """(?<=var o = )\d""".toRegex().find(ggjs)?.value
        val o2 = """(?<=o = )\d(?=; break;)""".toRegex().find(ggjs)?.value
        return GgjsInfo(
            b = """(?<=b: ')[^']+""".toRegex().find(ggjs)?.value,
            o1 = o1,
            o2 = o2,
            thumbChar1 = if (o1 == "0") "a" else "b",
            thumbChar2 = if (o2 == "0") "a" else "b",
            mList = """(?<=case )\d+(?=:)""".toRegex().findAll(ggjs)
                .map { it.value }
                .toList()
        )
    }
}

data class GgjsInfo(
    val b: String?,
    val o1: String?,
    val o2: String?,
    val thumbChar1: String,
    val thumbChar2: String,
    val mList: List<String>
)

data class GalleryFullInfo(
    val galleryInfo: GalleryInfo,
    val thumb1: String,
    val thumb2: String,
    val thumb1Ratio: Float,
    val thumb2Ratio: Float
)
