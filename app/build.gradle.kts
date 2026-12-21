plugins { id("com.android.application") version "8.7.3" }
android {
    namespace = "org.terra.study"
    compileSdk = 35
    defaultConfig {
        applicationId = "org.terra.study"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
        val key = System.getenv("ANYMODEL_API_KEY").orEmpty()
        buildConfigField("String", "ANYMODEL_API_KEY", "\"" + key.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
    }
    buildFeatures { buildConfig = true }
}
