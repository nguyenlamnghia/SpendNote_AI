plugins {
    id("com.android.application")
}

android {
    namespace = "vn.edu.hust.spendnote"
    compileSdk = 37

    defaultConfig {
        applicationId = "vn.edu.hust.spendnote"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1-dev"
    }

    sourceSets["debug"].assets.srcDirs(rootProject.file("local-poc/assets"), rootProject.file("datasets/audio_samples"))
    packaging.jniLibs.excludes += setOf("lib/x86/**", "lib/armeabi-v7a/**")
}

dependencies {
    debugImplementation(files(rootProject.file("local-poc/sherpa-onnx-1.12.35.aar")))
}
