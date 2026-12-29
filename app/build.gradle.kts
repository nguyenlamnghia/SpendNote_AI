import java.util.Properties

plugins {
    id("com.android.application")
    id("com.google.gms.google-services") apply false
}

val localAuthTest = providers.gradleProperty("localAuthTest").orNull == "true"

// The offline speech PoC also builds on machines without a Firebase project.
if (!localAuthTest && file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "vn.edu.hust.spendnote"
    compileSdk = 37

    defaultConfig {
        applicationId = "vn.edu.hust.spendnote"
        minSdk = 26
        targetSdk = 34
        val browserKey = if (localAuthTest) "" else providers.environmentVariable("FIREBASE_BROWSER_API_KEY")
            .orElse(providers.provider {
                val local = rootProject.file("local.properties")
                val properties = Properties()
                if (local.isFile) local.inputStream().use { properties.load(it) }
                properties.getProperty("firebase.browserApiKey", "")
            }).get()
        resValue("string", "firebase_browser_api_key", browserKey)
        versionCode = 4
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    sourceSets["androidTest"].assets.srcDir(rootProject.file("datasets"))
    buildFeatures.resValues = true
    buildFeatures.viewBinding = true
    if (localAuthTest) {
        buildTypes.getByName("debug").applicationIdSuffix = ".authtest"
        sourceSets["debug"].setRoot("src/localAuthTest")
        sourceSets["debug"].kotlin.setSrcDirs(listOf("src/localAuthTest/java"))
    }
    sourceSets["main"].assets.srcDirs(rootProject.file("local-poc/assets"), rootProject.file("datasets/audio_samples"))
    packaging.jniLibs.useLegacyPackaging = true
    packaging.jniLibs.excludes += setOf("lib/x86/**", "lib/armeabi-v7a/**")
}

androidComponents.beforeVariants(androidComponents.selector().withBuildType("release")) {
    if (localAuthTest) it.enable = false
}

dependencies {
    implementation("org.tensorflow:tensorflow-lite:2.16.1")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.fragment:fragment:1.8.6")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.datastore:datastore-preferences:1.1.4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.work:work-testing:2.10.0")
    implementation(platform("com.google.firebase:firebase-bom:34.14.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation(files(rootProject.file("local-poc/sherpa-onnx-1.12.35.aar")))
}

val verifySpeechModel by tasks.registering {
    val directory = rootProject.file("local-poc/assets/zipformer-vi")
    val required = listOf("encoder.int8.onnx", "decoder.onnx", "joiner.int8.onnx", "tokens.txt")
    doLast {
        check(required.all { directory.resolve(it).length() > 0 }) {
            "Missing offline Zipformer assets. Run python tools/prepare_stt.py (see docs/AI_REPORT.md)."
        }
    }
}
tasks.named("preBuild") { dependsOn(verifySpeechModel) }
