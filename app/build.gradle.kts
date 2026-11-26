plugins {
    id("com.android.application")
    id("com.google.gms.google-services") apply false
}

// The offline speech PoC also builds on machines without a Firebase project.
if (file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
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
    implementation(platform("com.google.firebase:firebase-bom:34.14.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    debugImplementation(files(rootProject.file("local-poc/sherpa-onnx-1.12.35.aar")))
}
