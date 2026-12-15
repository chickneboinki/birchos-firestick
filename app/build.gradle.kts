plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
val serviceUrl = providers.environmentVariable("BIRCHOS_BASE_URL").getOrElse("").ifBlank { "https://birchostvv.lovable.app" }
require(Regex("https://[A-Za-z0-9.-]+(?::[0-9]+)?/?").matches(serviceUrl)) { "BIRCHOS_BASE_URL must be an HTTPS origin without a path" }
android {
    namespace = "app.birchos.tv"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.birchos.tv"
        minSdk = 23
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"
        buildConfigField("String", "BASE_URL", "\"${serviceUrl.trimEnd('/')}\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    testImplementation("junit:junit:4.13.2")
}
