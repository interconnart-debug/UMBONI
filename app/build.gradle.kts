import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import groovy.json.JsonSlurper

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  val umboniVariant = (project.findProperty("umboniVariant") as String?)?.lowercase()
  val resolvedAppId = when (umboniVariant) {
    "initiator" -> "com.umboni.initiator"
    "receiver" -> "com.umboni.receiver"
    else -> "com.aistudio.umboni.kvrxqp"
  }
  val gsFile = file("google-services.json")
  val hasMatchingGsClient = gsFile.exists() && gsFile.readText().contains("\"$resolvedAppId\"")

  defaultConfig {
    applicationId = resolvedAppId
    manifestPlaceholders["appLabel"] = when (umboniVariant) {
      "initiator" -> "UMBONI Initiator"
      "receiver" -> "UMBONI Receiver"
      else -> "UMBONI"
    }
    buildConfigField(
      "String",
      "DEFAULT_ROLE",
      when (umboniVariant) {
        "receiver" -> "\"RECEIVER\""
        else -> "\"INITIATOR\""
      }
    )
    if (umboniVariant in listOf("initiator", "receiver") && gsFile.exists() && !hasMatchingGsClient) {
      @Suppress("UNCHECKED_CAST")
      val gs = JsonSlurper().parse(gsFile) as Map<String, Any>
      val projectInfo = gs["project_info"] as Map<String, Any>
      val clients = gs["client"] as List<Map<String, Any>>
      val baseClient = clients.firstOrNull {
        val ci = it["client_info"] as Map<String, Any>
        val aci = ci["android_client_info"] as Map<String, Any>
        aci["package_name"] == "com.aistudio.umboni.kvrxqp"
      } ?: clients.first()
      val clientInfo = baseClient["client_info"] as Map<String, Any>
      val apiKeys = baseClient["api_key"] as List<Map<String, Any>>
      val oauthClients = (baseClient["oauth_client"] as? List<Map<String, Any>>).orEmpty()
      val webClientId = oauthClients.firstOrNull { (it["client_type"] as Number).toInt() == 3 }?.get("client_id")?.toString().orEmpty()
      val apiKey = apiKeys.first()["current_key"].toString()
      val appId = clientInfo["mobilesdk_app_id"].toString()
      val projectId = projectInfo["project_id"].toString()
      val senderId = projectInfo["project_number"].toString()
      val storageBucket = projectInfo["storage_bucket"].toString()

      resValue("string", "google_app_id", appId)
      resValue("string", "google_api_key", apiKey)
      resValue("string", "google_crash_reporting_api_key", apiKey)
      resValue("string", "project_id", projectId)
      resValue("string", "gcm_defaultSenderId", senderId)
      resValue("string", "google_storage_bucket", storageBucket)
      if (webClientId.isNotEmpty()) {
        resValue("string", "default_web_client_id", webClientId)
      }
    }
    // Safe optional Supabase public config (NEVER embed sb_secret_* or service_role keys).
    val dotEnvFile = rootProject.file(".env")
    val dotEnvProps = mutableMapOf<String, String>()
    if (dotEnvFile.exists()) {
      dotEnvFile.readLines().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains("=")) {
          val idx = trimmed.indexOf('=')
          val k = trimmed.substring(0, idx).trim()
          val v = trimmed.substring(idx + 1).trim().trim('"')
          dotEnvProps[k] = v
        }
      }
    }
    fun resolveSafePublicEnv(key: String, defaultValue: String = ""): String {
      val raw = (
        System.getenv(key)?.ifBlank { null }
          ?: dotEnvProps[key]?.ifBlank { null }
          ?: defaultValue
      ).trim()
      val lower = raw.lowercase()
      if (lower.startsWith("sb_secret_") || lower.contains("service_role")) {
        throw GradleException("SECURITY ERROR: Refusing to embed secret/service_role key for $key in Android APK.")
      }
      return raw.replace("\\", "\\\\").replace("\"", "\\\"")
    }
    buildConfigField(
      "String",
      "SUPABASE_URL",
      "\"${resolveSafePublicEnv("SUPABASE_URL", "https://fskbodpyuismkuehnxfy.supabase.co")}\""
    )
    buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${resolveSafePublicEnv("SUPABASE_PUBLISHABLE_KEY")}\"")

    minSdk = 24
    targetSdk = 37
    versionCode = 7
    versionName = "2.3"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  if (umboniVariant in listOf("initiator", "receiver") && gsFile.exists() && !hasMatchingGsClient) {
    tasks.configureEach {
      if (name.endsWith("GoogleServices")) {
        enabled = false
      }
    }
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      val shrinkCompanion = umboniVariant in listOf("initiator", "receiver")
      isMinifyEnabled = shrinkCompanion
      isShrinkResources = shrinkCompanion
      if (shrinkCompanion) {
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      }
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
    resValues = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  // implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
