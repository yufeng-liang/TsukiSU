@file:Suppress("UnstableApiUsage")

plugins {
    alias(libs.plugins.agp.library)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

val androidCompileSdkVersion = rootProject.extra["androidCompileSdkVersion"] as Int
val androidCompileSdkVersionMinor = rootProject.extra["androidCompileSdkVersionMinor"] as Int
val androidBuildToolsVersion = rootProject.extra["androidBuildToolsVersion"] as String
val androidMinSdkVersion = rootProject.extra["androidMinSdkVersion"] as Int
val androidSourceCompatibility = rootProject.extra["androidSourceCompatibility"] as JavaVersion
val androidTargetCompatibility = rootProject.extra["androidTargetCompatibility"] as JavaVersion

android {
    namespace = "com.sukisu.ultra.ai"

    compileSdk {
        version =
            release(androidCompileSdkVersion) {
                minorApiLevel = androidCompileSdkVersionMinor
            }
    }
    buildToolsVersion = androidBuildToolsVersion

    defaultConfig {
        minSdk = androidMinSdkVersion
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = androidSourceCompatibility
        targetCompatibility = androidTargetCompatibility
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    inputs.file("src/main/assets/ai/assistant-guide.json")
    inputs.file("src/test/resources/guide-questions.json")
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
        )
    }
}

dependencies {
    implementation(project(":ai-api"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    // 系统返回统一走 NavigationEvent，和 app 壳层的 NavigationBackHandler 同一套分发。
    implementation(libs.androidx.navigationevent.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    // 编译期用 extended 全集；运行期不流入 :app（其精简 jar + icons-core 已覆盖
    // 本模块用到的全部图标），否则 release 打包 checkReleaseDuplicateClasses 撞类
    compileOnly(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)

    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform("com.github.re-ovo.bettertext:bom:0.1.7"))
    implementation("com.github.re-ovo.bettertext:text")
    implementation("com.github.re-ovo.bettertext:latex")
    implementation("com.github.re-ovo.bettertext:markdown")
    implementation("com.github.re-ovo.bettertext:highlight")

    implementation(libs.commonmark)
    implementation(libs.commonmark.ext.gfm.tables)
    implementation(libs.commonmark.ext.gfm.strikethrough)
    implementation(libs.commonmark.ext.autolink)
    implementation(libs.commonmark.ext.task.list.items)

    implementation(libs.miuix.ui)

    implementation(libs.miuix.icons.symbol)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.glass)
    // 搜索服务与模块列表共用同一套拖拽排序（带位移与让位动画）。
    implementation(libs.reorderable)

    implementation(platform(libs.okhttp.bom))
    implementation(libs.okhttp)

    implementation(libs.coil.compose)

    testImplementation(libs.junit)
}
