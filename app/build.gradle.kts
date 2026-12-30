import java.util.Base64
import java.nio.file.Files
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
        versionCode = 602
        versionName = "0.3.302"
        ndk { abiFilters += "arm64-v8a" }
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
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-datasource:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1") // 电台直播m3u8
    // seven332 库带 executePendingJob：旧 taoweiji 库不推进 Promise 微任务，async handler 永远不返回
    implementation("com.github.seven332:quickjs-android:20a00380ed")
    // 0.3.6 隔离闪退：暂时不打包/不加载 mpv .so，先保证能播；后续带 Surface 再接回
}

// 定稿图标：配置期解码 icon.b64 成 PNG 资源
val iconOut = file("src/main/res/drawable-nodpi/app_icon_png.png")
iconOut.parentFile.mkdirs()
Files.write(iconOut.toPath(), Base64.getMimeDecoder().decode(file("icon.b64").readText()))

// 生图素材（主页横幅/模式卡/分类卡/排行榜500）：配置期解码 assets-b64 成 JPG 资源
file("assets-b64").listFiles()?.filter{it.name.endsWith(".b64")}?.forEach{f->
 // 按文件头识别格式:PNG(透明图标素材)出.png,其余JPG出.jpg
 val bytes=Base64.getMimeDecoder().decode(f.readText())
 val ext=when{bytes.size>4&&bytes[0]==0x89.toByte()&&bytes[1]==0x50.toByte()->".png"
  bytes.size>12&&bytes[0]==0x52.toByte()&&bytes[8]==0x57.toByte()->".webp" // RIFF/WEBP:导航视频原帧(带透明羽化)
  else->".jpg"}
 val out=file("src/main/res/drawable-nodpi/"+f.name.removeSuffix(".b64")+ext)
 out.parentFile.mkdirs()
 Files.write(out.toPath(),bytes)}

// 字体：配置期解码 font-b64 成 res/font 资源（原样字节，不改字体）
file("font-b64").listFiles()?.filter{it.name.endsWith(".b64")}?.forEach{f->
 val out=file("src/main/res/font/"+f.name.removeSuffix(".b64"))
 out.parentFile.mkdirs()
 Files.write(out.toPath(),Base64.getMimeDecoder().decode(f.readText()))}
