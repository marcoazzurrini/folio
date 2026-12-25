plugins { id("com.android.application") }

android {
    namespace = "folio.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "it.marcoazzurrini.folio"

        minSdk = 31
        targetSdk = 36
        versionCode = 9
        versionName = "0.6.0"
    }
    buildTypes { getByName("debug") { applicationIdSuffix = ".debug" } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation(project(":reading"))
    implementation("com.tom-roush:pdfbox-android:2.0.27.0") {
        // Only page annotations are used. No signing or encryption providers.
        isTransitive = false
    }
}
