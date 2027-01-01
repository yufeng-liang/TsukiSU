package com.github.sisong;

/**
 * ApkDiffPatch（https://github.com/sisong/ApkDiffPatch，MIT License）的 Android JNI 入口。
 *
 * 对应的 native 符号是 Java_com_github_sisong_ApkPatch_patch，所以包名、类名、方法签名
 * 都不能改；混淆配置见 proguard-rules.pro 的 keep 规则。native 库 libapkpatch.so 放在
 * app/src/main/jniLibs/<abi>/ 下（so_static 版本，不依赖 libc++_shared）。
 */
public class ApkPatch {
    /**
     * @return TPatchResult，0 表示成功；具体错误码见 ApkDiffPatch 的 Patcher.h
     */
    public static native int patch(String oldApkPath, String patchFilePath, String outNewApkPath,
                                   long maxUncompressMemory, String tempUncompressFilePath, int threadNum);
}
