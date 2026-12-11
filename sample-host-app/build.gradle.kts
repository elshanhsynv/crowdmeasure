plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.crowdmeasure.sample"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.crowdmeasure.sample"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    val useMavenLocal = providers.gradleProperty("crowdmeasure.useMavenLocal").orNull == "true"
    fun sdk(module: String) =
        if (useMavenLocal) "com.crowdmeasure:crowdmeasure-$module:0.2.0-exp" else project(":crowdmeasure-sdk-$module")

    implementation(sdk("core"))
    implementation(sdk("background"))
    implementation(sdk("calls"))
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
