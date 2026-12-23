plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.wmusic.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.wmusic.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("io.github.taoweiji.quickjs:quickjs-android:1.4.6")
    implementation("io.github.abdallahmehiz:mpv-android-lib:0.1.12")
}

// 定稿图标：icon.b64 是文本，构建时解码成 PNG 资源（二进制无法走文本推送）
val decodeIcon = tasks.register("decodeIcon") {
    val src = file("icon.b64"); val out = file("src/main/res/drawable-nodpi/app_icon_png.png")
    inputs.file(src); outputs.file(out)
    doLast { out.parentFile.mkdirs(); out.writeBytes(java.util.Base64.getDecoder().decode(src.readText().trim())) }
}
tasks.named("preBuild") { dependsOn(decodeIcon) }
