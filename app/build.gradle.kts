plugins {
    id("com.android.application") version "9.5.3"
    // AGP supplies built-in Kotlin. Pin the compiler without applying the legacy plugin.
    id("org.jetbrains.kotlin.android") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0"
    id("com.google.devtools.ksp") version "2.3.16"
}

android {
    namespace = "de.myfirstfitness.training"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "de.myfirstfitness.training"
        minSdk = 30
        targetSdk = 36
        val buildNumber = providers.gradleProperty("trainingBuild").orNull?.toInt()
        versionCode = buildNumber ?: 1
        versionName = if (buildNumber == null) "0.2.0-dev" else "0.2.$buildNumber"
    }
    if (providers.gradleProperty("trainingUiTest").orNull == "true") {
        buildTypes.getByName("debug").applicationIdSuffix = ".uitest"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isReturnDefaultValues = true
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation("com.garmin:fit:21.223.0")
    implementation("com.google.android.gms:play-services-auth:22.0.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
}
