package com.shuaiqiu.fuckets100

/**
 * 云更新清单（仓库根目录 update.json）解析结果。
 *
 * 清单由 Muse 每版重签上传谷歌云端硬盘后更新并推送仓库，
 * App 拉 raw.githubusercontent.com 上的 update.json 与当前 versionCode 比较。
 */
data class CloudUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    /** 多镜像下载地址（优先于 apkUrl 依次尝试）；旧清单无此字段时为空。 */
    val apkUrls: List<String> = emptyList(),
    /** 重签包 SHA-256（小写 hex），下载后必须校验一致才允许安装。 */
    val sha256: String,
    val changelog: String,
    val force: Boolean = false,
)
