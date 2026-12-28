@file:Suppress("UnstableApiUsage")

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

// Miuix 0.9.5-rc07 因 Maven Central 月度配额暂缓发布，官方先通过 GitHub Packages
// 提供同提交构建的快照版（0.9.5-b461048b-SNAPSHOT）。GitHub Packages 的 Maven 仓库
// 必须带 read:packages 权限的凭据才能读取：
//   - 本地构建：在 ~/.gradle/gradle.properties 配置 gpr.user / gpr.key，或设置环境变量 GITHUB_ACTOR / GITHUB_TOKEN
//   - GitHub Actions：使用工作流里的 GITHUB_TOKEN（需要 packages: read 权限）
val githubPackagesUser: String? = providers.gradleProperty("gpr.user").orNull
    ?: System.getenv("GITHUB_ACTOR")
val githubPackagesKey: String? = providers.gradleProperty("gpr.key").orNull
    ?: System.getenv("GITHUB_TOKEN")

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
        if (!githubPackagesUser.isNullOrBlank() && !githubPackagesKey.isNullOrBlank()) {
            maven("https://maven.pkg.github.com/compose-miuix-ui/miuix") {
                name = "GitHubPackagesMiuix"
                content {
                    includeGroup("top.yukonga.miuix.kmp")
                }
                credentials {
                    username = githubPackagesUser
                    password = githubPackagesKey
                }
            }
        }
    }
}

rootProject.name = "KernelSU"
include(":app")
// 真机基线 profile 的生成模块（只在打包/生成 profile 时用，不进 APK）
include(":baselineprofile")
