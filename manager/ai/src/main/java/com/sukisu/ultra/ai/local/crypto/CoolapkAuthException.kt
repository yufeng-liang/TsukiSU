package com.sukisu.ultra.ai.local.crypto

/**
 * 酷安鉴权链路上的统一异常。
 *
 * kind 用于上层分流，取值与含义：
 *
 * - device_missing：读不到设备码所需的 SHUZILM_DID，需要用户手动填设备码；
 * - apk_missing：找不到已安装的酷安 APK，提不出 libauth blob；
 * - blob_missing：APK 里没有 libauth.so，或里面没有可用 blob 候选；
 * - blob_cache：本地缓存的 blob 写不进去；
 * - blob_short：blob 长度不够切出一段 128 字节；
 * - blob_index：时间戳算出的下标越界；
 * - token：bcrypt 或其他计算环节报错；
 * - salt_exhausted：往后试满 15 秒都没有可用盐。
 */
internal class CoolapkAuthException(message: String, val kind: String) : Exception(message)