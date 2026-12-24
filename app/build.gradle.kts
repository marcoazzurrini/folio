plugins { id("com.android.application") }

android {
    namespace = "folio.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "it.marcoazzurrini.folio"

        minSdk = 31
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
    }
    buildTypes { getByName("debug") { applicationIdSuffix = ".debug" } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies { implementation(project(":reading")) }
