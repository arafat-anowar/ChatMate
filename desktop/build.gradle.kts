import groovy.json.JsonSlurper
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun localProp(key: String, defaultValue: String = ""): String =
    localProps.getProperty(key, System.getenv(key) ?: defaultValue).trim()

// Read Firebase project_id and Android Web API key locally from gitignored app/google-services.json
var firebaseProjectId = localProp("FIREBASE_PROJECT_ID")
var firebaseApiKey = localProp("FIREBASE_API_KEY")
val googleServicesFile = rootProject.file("app/google-services.json")
if (googleServicesFile.exists()) {
    @Suppress("UNCHECKED_CAST")
    val parsed = JsonSlurper().parse(googleServicesFile) as? Map<String, Any>
    val projectInfo = parsed?.get("project_info") as? Map<String, Any>
    if (firebaseProjectId.isBlank()) {
        firebaseProjectId = (projectInfo?.get("project_id") as? String).orEmpty()
    }
    val clients = parsed?.get("client") as? List<Map<String, Any>>
    val firstClient = clients?.firstOrNull()
    val apiKeys = firstClient?.get("api_key") as? List<Map<String, Any>>
    if (firebaseApiKey.isBlank()) {
        firebaseApiKey = (apiKeys?.firstOrNull()?.get("current_key") as? String).orEmpty()
    }
}

fun kotlinString(v: String): String =
    "\"${v.replace("\\", "\\\\").replace("\"", "\\\"")}\""

val generatedConfigDir = layout.buildDirectory.dir("generated/chatmate-config")

val generateDesktopConfig = tasks.register("generateDesktopConfig") {
    val outDir = generatedConfigDir
    val projId = firebaseProjectId
    val apiKey = firebaseApiKey
    val supabaseUrl = localProp("SUPABASE_URL")
    val supabaseAnonKey = localProp("SUPABASE_ANON_KEY")
    val supabaseBucket = localProp("SUPABASE_MEDIA_BUCKET", "chatmate-media")
    val supabasePushUrl = localProp("SUPABASE_PUSH_FUNCTION_URL")
    val uidA = localProp("ALLOWED_UID_A")
    val uidB = localProp("ALLOWED_UID_B")
    val nameA = localProp("USER_NAME_A", "Partner")
    val nameB = localProp("USER_NAME_B", "Partner")

    outputs.dir(outDir)
    doLast {
        val pkgDir = outDir.get().asFile.resolve("com/veylco/chatmate/desktop/config")
        pkgDir.mkdirs()
        pkgDir.resolve("DesktopBuildConfig.kt").writeText(
            """
            package com.veylco.chatmate.desktop.config

            internal object DesktopBuildConfig {
                const val FIREBASE_PROJECT_ID: String = ${kotlinString(projId)}
                const val FIREBASE_API_KEY: String = ${kotlinString(apiKey)}
                const val SUPABASE_URL: String = ${kotlinString(supabaseUrl)}
                const val SUPABASE_ANON_KEY: String = ${kotlinString(supabaseAnonKey)}
                const val SUPABASE_MEDIA_BUCKET: String = ${kotlinString(supabaseBucket)}
                const val SUPABASE_PUSH_FUNCTION_URL: String = ${kotlinString(supabasePushUrl)}
                const val ALLOWED_UID_A: String = ${kotlinString(uidA)}
                const val ALLOWED_UID_B: String = ${kotlinString(uidB)}
                const val USER_NAME_A: String = ${kotlinString(nameA)}
                const val USER_NAME_B: String = ${kotlinString(nameB)}
            }
            """.trimIndent() + "\n"
        )
    }
}

sourceSets.named("main") {
    kotlin.srcDir(generateDesktopConfig.map { generatedConfigDir.get().asFile })
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)

    implementation(libs.tink.jvm)
    implementation(libs.sqlite.jdbc.crypt)
    implementation(libs.jna)
    implementation(libs.jna.platform)
    implementation(libs.okhttp)
    implementation(libs.org.json)
}

compose.desktop {
    application {
        mainClass = "com.veylco.chatmate.desktop.MainKt"

        jvmArgs(
            "--enable-native-access=ALL-UNNAMED"
        )

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "ChatMate"
            packageVersion = "0.1.0"
            description = "ChatMate private encrypted desktop chat"
            vendor = "Veylco"
            includeAllModules = false
            modules(
                "java.sql",
                "java.naming",
                "java.management",
                "java.instrument",
                "java.security.jgss",
                "jdk.unsupported",
                "jdk.crypto.ec",
                "jdk.charsets"
            )
            windows {
                menuGroup = "ChatMate"
                shortcut = true
                upgradeUuid = "9B7E4E5A-2C8B-4A9F-B1E2-8C5F3A7D4E91"
            }
        }
    }
}
