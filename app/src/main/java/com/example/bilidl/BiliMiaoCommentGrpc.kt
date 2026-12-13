package com.example.bilidl

import android.os.Build
import bilibili.grpc.GRPCMethod
import bilibili.main.community.reply.v1.CursorReq
import bilibili.main.community.reply.v1.MainListReq
import bilibili.main.community.reply.v1.Mode
import bilibili.main.community.reply.v1.ReplyGRPC
import bilibili.main.community.reply.v1.ReplyInfo
import bilibili.main.community.reply.v1.DetailListReq
import bilibili.metadata.Metadata
import bilibili.metadata.device.Device
import bilibili.metadata.fawkes.FawkesReq
import bilibili.metadata.locale.Locale as BiliLocale
import bilibili.metadata.locale.LocaleIds
import bilibili.metadata.network.Network
import bilibili.metadata.network.NetworkType
import bilibili.metadata.restriction.Restriction
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import pbandk.Message
import pbandk.decodeFromStream
import pbandk.encodeToByteArray
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * BiliMiao's original ReplyGRPC protocol and request framing, adapted only to
 * this app's existing cookie provider and Android device metadata.
 */
internal object BiliMiaoCommentGrpc {
    private const val GRPC_BASE = "https://app.bilibili.com/"
    private const val BUILD = 1450000
    private const val APP = "android_hd"
    private const val CHANNEL = "bilibili140"
    private const val UA_PREFIX = "Mozilla/5.0 BiliDroid/1.45.0 (bbcallen@gmail.com)"
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    fun main(
        aid: Long,
        sort: Int,
        cursor: String?,
        rawCookie: String?,
        buvid: String
    ): BiliCommentPage {
        val req = MainListReq(
            oid = aid,
            type = 1,
            cursor = CursorReq(
                mode = Mode.fromValue(if (sort == 2) 3 else 2),
                next = cursor?.toLongOrNull() ?: 0L
            )
        )
        val response = call(ReplyGRPC.mainList(req), rawCookie, buvid)
        val items = buildList {
            response.upTop?.let(::add)
            response.adminTop?.let(::add)
            response.voteTop?.let(::add)
            addAll(response.replies)
        }.distinctBy { it.id }.mapIndexedNotNull(::toComment)
        val next = response.cursor?.next?.takeIf { it > 0L }?.toString()
        val isEnd = response.cursor?.isEnd ?: items.isEmpty()
        return BiliCommentPage(
            comments = items,
            totalCount = response.subjectControl?.count?.takeIf { it >= 0L } ?: -1L,
            nextPage = 1,
            hasMore = !isEnd && next != null && items.isNotEmpty(),
            nextCursor = next
        )
    }

    fun replies(
        aid: Long,
        rootId: Long,
        page: Int,
        cursor: String?,
        rawCookie: String?,
        buvid: String
    ): BiliCommentPage {
        val req = DetailListReq(
            oid = aid,
            type = 1,
            root = rootId,
            rpid = 0,
            cursor = CursorReq(next = cursor?.toLongOrNull() ?: 0L)
        )
        val response = call(ReplyGRPC.detailList(req), rawCookie, buvid)
        val root = response.root
        val items = root?.replies.orEmpty().mapIndexedNotNull(::toComment)
        val next = response.cursor?.next?.takeIf { it > 0L }?.toString()
        val isEnd = response.cursor?.isEnd ?: items.isEmpty()
        return BiliCommentPage(
            comments = items,
            totalCount = root?.count?.takeIf { it >= 0L } ?: items.size.toLong(),
            nextPage = page + 1,
            hasMore = !isEnd && next != null && items.isNotEmpty(),
            nextCursor = next
        )
    }

    private fun toComment(index: Int, item: ReplyInfo): BiliComment? {
        val message = item.content?.message?.trim().orEmpty()
        if (item.id <= 0L || message.isBlank()) return null
        val member = item.member
        // gRPC 的 Content.emote 直接给出占位文本到图片地址的映射，评论正文才能渲染表情图。
        val emotes = item.content?.emote.orEmpty().entries.mapNotNull { (name, emote) ->
            val url = emote?.url?.trim().orEmpty()
            if (url.isBlank()) null else name to url
        }.toMap()
        return BiliComment(
            id = item.id,
            userName = member?.name?.ifBlank { "B站用户" } ?: "B站用户",
            avatarUrl = member?.face?.takeIf { it.startsWith("http") },
            message = message,
            likeCount = item.like,
            replyCount = item.count,
            createTime = item.ctime,
            likedByMe = item.replyControl?.action == 1L,
            userMid = item.mid,
            floor = 0L,
            location = item.replyControl?.location.orEmpty(),
            emotes = emotes
        )
    }

    private fun <Req : Message, Resp : Message> call(
        method: GRPCMethod<Req, Resp>,
        rawCookie: String?,
        buvid: String
    ): Resp {
        val cookie = normalizeBiliCookieHeader(rawCookie).orEmpty()
        val token = cookieValue(cookie, "access_key")
        val buvid3 = cookieValue(cookie, "buvid3").ifBlank { buvid }
        val model = Build.MODEL.orEmpty()
        val osVersion = Build.VERSION.RELEASE.orEmpty()
        val device = Device(
            appId = 5,
            mobiApp = APP,
            build = BUILD,
            channel = "bili",
            buvid = buvid3,
            platform = "android",
            brand = Build.BRAND.orEmpty(),
            model = model,
            osver = osVersion
        )
        val locale = LocaleIds(language = "zh", region = "CN")
        val headers = linkedMapOf(
            "User-Agent" to "$UA_PREFIX os/android model/$model mobi_app/$APP build/$BUILD channel/bili innerVer/$BUILD osVer/$osVersion network/2",
            "APP-KEY" to APP,
            "x-bili-device-bin" to b64(device.encodeToByteArray()),
            "x-bili-fawkes-req-bin" to b64(FawkesReq(appkey = APP, env = "prod").encodeToByteArray()),
            "x-bili-locale-bin" to b64(BiliLocale(cLocale = locale, sLocale = locale).encodeToByteArray()),
            "x-bili-metadata-bin" to b64(Metadata(
                accessKey = token,
                mobiApp = APP,
                build = BUILD,
                channel = CHANNEL,
                buvid = buvid3,
                platform = "android"
            ).encodeToByteArray()),
            "x-bili-network-bin" to b64(Network(type = NetworkType.WIFI, oid = "46007").encodeToByteArray()),
            "x-bili-restriction-bin" to b64(Restriction().encodeToByteArray()),
            "grpc-accept-encoding" to "identity,deflate,gzip",
            "grpc-timeout" to "20100m",
            "env" to "prod",
            "TE" to "trailers",
            "buvid" to buvid3
        )
        if (token.isNotBlank()) {
            headers["authorization"] = "identify_v1 $token"
            cookieValue(cookie, "DedeUserID").toLongOrNull()?.let { headers["x-bili-mid"] = it.toString() }
        }
        val payload = method.reqMessage.encodeToByteArray()
        val frame = ByteArray(payload.size + 5)
        frame[0] = 0
        frame[1] = 0
        frame[2] = 0
        frame[3] = 0
        frame[4] = payload.size.toByte()
        System.arraycopy(payload, 0, frame, 5, payload.size)
        val builder = Request.Builder()
            .url(GRPC_BASE + method.name)
            .post(frame.toRequestBody("application/grpc".toMediaType()))
        headers.forEach { (name, value) -> builder.addHeader(name, value) }
        if (cookie.isNotBlank()) builder.addHeader("Cookie", cookie)
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("B站 gRPC 评论请求失败：HTTP ${response.code}")
            val body = response.body ?: throw IOException("B站 gRPC 评论响应为空")
            val stream = body.byteStream()
            var skipped = 0L
            while (skipped < 5L) {
                val n = stream.skip(5L - skipped)
                if (n <= 0L) throw IOException("B站 gRPC 响应帧不完整")
                skipped += n
            }
            val decoded = if (response.header("grpc-encoding") == "gzip") GZIPInputStream(stream) else stream
            return method.respMessageCompanion.decodeFromStream(decoded)
        }
    }

    private fun cookieValue(cookie: String, key: String): String =
        cookie.split(';').asSequence().map { it.trim() }
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter('=').orEmpty()

    private fun b64(bytes: ByteArray): String =
        android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
}
