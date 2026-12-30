import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use(::load)
    }
}

fun buildConfigString(key: String, defaultValue: String = ""): String {
    val raw = localProps.getProperty(key) ?: System.getenv(key) ?: defaultValue
    val escaped = raw.replace("\\", "\\\\").replace("\"", "\\\"")
    return "\"$escaped\""
}

android {
    namespace = "com.mybikeservicebook.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mybikeservicebook.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "2.1.1"

        buildConfigField("String", "NEON_SQL_URL", buildConfigString("NEON_SQL_URL"))
        buildConfigField("String", "NEON_CONNECTION_STRING", buildConfigString("NEON_CONNECTION_STRING"))
        buildConfigField(
            "String",
            "NEON_AUTH_URL",
            buildConfigString(
                "NEON_AUTH_URL",
                "https://ep-plain-brook-bnttjzvm.neonauth.c-10.us-east-2.aws.neon.tech/neondb/auth"
            )
        )
        buildConfigField(
            "String",
            "NEON_JWKS_URL",
            buildConfigString(
                "NEON_JWKS_URL",
                "https://ep-plain-brook-bnttjzvm.neonauth.c-10.us-east-2.aws.neon.tech/neondb/auth/.well-known/jwks.json"
            )
        )
        buildConfigField(
            "String",
            "NEON_AUTH_ORIGIN",
            buildConfigString("NEON_AUTH_ORIGIN", "http://localhost:3000")
        )

        vectorDrawables {
            useSupportLibrary = true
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
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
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

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    debugImplementation(libs.androidx.ui.tooling)

    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.exifinterface)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.gson)
    implementation(libs.okhttp)
}
