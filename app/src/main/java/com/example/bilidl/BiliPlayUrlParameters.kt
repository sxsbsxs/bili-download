package com.example.bilidl

/**
 * Parameters for Bilibili's WBI playurl endpoint.
 *
 * Anonymous requests include try_look=1 so the API can return 720p/1080p
 * preview quality where the video and account policy allow it. The flag is
 * part of the parameter set before WBI signing.
 */
internal object BiliPlayUrlParameters {
    fun build(
        bvid: String?,
        aid: Long,
        cid: Long,
        quality: Int,
        hasCookie: Boolean
    ): LinkedHashMap<String, String> {
        val parameters = linkedMapOf<String, String>()
        if (!bvid.isNullOrBlank()) {
            parameters["bvid"] = bvid
        } else {
            parameters["avid"] = aid.toString()
        }
        parameters["cid"] = cid.toString()
        parameters["qn"] = quality.toString()
        parameters["fnval"] = "4048"
        parameters["fourk"] = "1"
        parameters["web_location"] = "1315873"
        if (!hasCookie) {
            parameters["try_look"] = "1"
        }
        return parameters
    }
}
