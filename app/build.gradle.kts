import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Apply Google Services only when the user supplies app/google-services.json locally.
// google-services.json is gitignored so real Firebase IDs are never pushed to GitHub.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun localProp(key: String, defaultValue: String = ""): String =
    localProps.getProperty(key, System.getenv(key) ?: defaultValue).trim()

fun quoted(value: String): String =
    "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

android {
    namespace = "com.veylco.chatmate"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.veylco.chatmate"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "R2_WORKER_URL", quoted(localProp("R2_WORKER_URL")))
        buildConfigField("String", "SUPABASE_URL", quoted(localProp("SUPABASE_URL")))
        buildConfigField("String", "SUPABASE_ANON_KEY", quoted(localProp("SUPABASE_ANON_KEY")))
        buildConfigField(
            "String",
            "SUPABASE_MEDIA_BUCKET",
            quoted(localProp("SUPABASE_MEDIA_BUCKET", "chatmate-media"))
        )
        buildConfigField(
            "String",
            "SUPABASE_PUSH_FUNCTION_URL",
            quoted(localProp("SUPABASE_PUSH_FUNCTION_URL"))
        )
        buildConfigField("String", "ALLOWED_UID_A", quoted(localProp("ALLOWED_UID_A")))
        buildConfigField("String", "ALLOWED_UID_B", quoted(localProp("ALLOWED_UID_B")))
        buildConfigField("String", "USER_NAME_A", quoted(localProp("USER_NAME_A", "Partner")))
        buildConfigField("String", "USER_NAME_B", quoted(localProp("USER_NAME_B", "Partner")))
    }

    val keystorePath = localProp("KEYSTORE_FILE")
    val hasReleaseSigning = keystorePath.isNotBlank() && file(keystorePath).exists()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = localProp("KEYSTORE_PASSWORD")
                keyAlias = localProp("KEY_ALIAS")
                keyPassword = localProp("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                // Local installable release APK signed with the existing debug key so chats aren't wiped on update
                signingConfig = signingConfigs.getByName("debug")
            }
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation("androidx.fragment:fragment-ktx:1.8.6")
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.sqlite)
    implementation(libs.sqlcipher.android)

    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)

    implementation(libs.tink.android)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.okhttp)
    implementation(libs.zxing.android.embedded)

    implementation(libs.coil.compose)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)

    testImplementation(libs.junit)
}
