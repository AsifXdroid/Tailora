plugins { id("com.android.application") }

android {
    namespace = "dev.tailora"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "dev.tailora"
        minSdk = 29
        targetSdk = 37
        versionCode = 2
        versionName = "1.0.1"
    }

    buildTypes {
        debug {
            // The test build gets its own package name so it can sit beside the release build
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            // Optional test keystore kept outside the repo; its path comes from the environment.
            // Falls back to the default debug signing when the variable is not set.
            System.getenv("TEST_KEYSTORE")?.let { path ->
                signingConfig = signingConfigs.create("test") {
                    storeFile = file(path)
                    storePassword = "android"
                    keyAlias = "androiddebugkey"
                    keyPassword = "android"
                }
            }
        }
        // Signed with our own key when the environment provides one (CI decodes it from a
        // repository secret); without those variables the release build stays unsigned
        release {
            isMinifyEnabled = false
            val ksFile = System.getenv("TAILORA_KEYSTORE_FILE")
            val ksPass = System.getenv("TAILORA_KEYSTORE_PASSWORD")
            val ksAlias = System.getenv("TAILORA_KEYSTORE_ALIAS")
            if (ksFile != null && ksPass != null && ksAlias != null) {
                signingConfig = signingConfigs.create("release") {
                    storeFile = file(ksFile)
                    storePassword = ksPass
                    keyAlias = ksAlias
                    keyPassword = ksPass
                }
            }
        }
    }

    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Only for addDocumentStartJavaScript: inject inject.js before page scripts, on the given origins only
    implementation("androidx.webkit:webkit:1.18.0")
    // QR decoding, pure Java, runs offline on the phone. Google's scanning component was
    // avoided because it reports usage data
    implementation("com.google.zxing:core:3.6.0")
    testImplementation("junit:junit:4.13.2")
}
