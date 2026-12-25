// 根构建脚本：声明 Android Gradle Plugin 与 Kotlin 插件版本（仅构建期使用）
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}
