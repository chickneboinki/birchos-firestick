plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
val serviceUrl = providers.environmentVariable("BIRCHOS_BASE_URL").orElse("https://birchostvv.lovable.app").get().ifBlank { "https://birchostvv.lovable.app" }
require(serviceUrl.isEmpty() || Regex("https://[A-Za-z0-9.-]+(?::[0-9]+)?/?").matches(serviceUrl)) { "BIRCHOS_BASE_URL must be an HTTPS origin without a path" }
android {
    namespace = "app.birchos.tv"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.birchos.tv"
        minSdk = 23
        targetSdk = 35
        versionCode = 29
        versionName = "0.5.7"
        buildConfigField("String", "BASE_URL", "\"${serviceUrl.trimEnd('/')}\"")
        buildConfigField("String", "UPDATE_JSON_URL", "\"https://github.com/chickneboinki/birchos-firestick/releases/download/v1.0.0/version.json\"")
        buildConfigField("String", "APK_DOWNLOAD_URL", "\"https://github.com/chickneboinki/birchos-firestick/releases/download/v1.0.0/BirchOS-Firestick.apk\"")
    }
    signingConfigs {
        create("permanentRelease") {
            val path = providers.environmentVariable("BIRCHOS_KEYSTORE_PATH").orNull
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storeType = "PKCS12"
                storePassword = providers.environmentVariable("KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("KEY_PASSWORD").get()
            }
        }
    }
    buildTypes {
        getByName("release") { signingConfig = signingConfigs.getByName("permanentRelease") }
    }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.leanback:leanback:1.0.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}


tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst {
        val path = System.getenv("BIRCHOS_KEYSTORE_PATH")
        require(!path.isNullOrBlank() && file(path).isFile) { "Permanent release keystore is required" }
    }
}
