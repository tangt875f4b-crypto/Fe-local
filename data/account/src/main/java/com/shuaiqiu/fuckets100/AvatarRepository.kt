package com.shuaiqiu.fuckets100

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap

/**
 * 账号头像的加载与本地缓存。
 *
 * 本地版：不再从 LastStudio 拉取头像（原 host 白名单只允许 api.lastudio.cc，
 * 该服务已停用）。load() 只读本地磁盘缓存，缓存未命中直接返回 null，
 * 不发起任何网络请求。
 */
class AvatarRepository(
    private val context: Context,
) {
    suspend fun load(avatarUrl: String?, userId: Long?): ImageBitmap? {
        val version = AvatarCache.versionFrom(avatarUrl)
        return AvatarCache.load(context, userId ?: -1L, version)
    }
}
