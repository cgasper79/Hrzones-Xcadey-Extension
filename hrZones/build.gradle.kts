import java.util.Properties

plugins {
    id("com.android.application")
}

val versionPropsFile = file("version.properties")
val versionProps = Properties().apply {
    if (versionPropsFile.exists()) {
        versionPropsFile.inputStream().use { load(it) }
    }
}

val isApkBuild = gradle.startParameter.taskNames.any {
    it.contains("assemble", ignoreCase = true) || it.contains("bundle", ignoreCase = true)
}

val currentVersionCode = (versionProps.getProperty("VERSION_CODE")?.toIntOrNull() ?: 1).let { code ->
    if (isApkBuild) {
        val next = code + 1
        versionProps.setProperty("VERSION_CODE", next.toString())
        versionPropsFile.outputStream().use { versionProps.store(it, null) }
        next
    } else {
        code
    }
}

val releaseStoreFile = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orElse("").get()
val releaseStorePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orElse("").get()
val releaseKeyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").orElse("").get()
val releaseKeyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orElse("").get()
val hasReleaseSigning = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword
).all(String::isNotBlank)

android {
    namespace = "com.cgasper79.xcadey.hrzones"
    compileSdk = 36

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "com.cgasper79.xcadey.hrzones"
        minSdk = 27
        targetSdk = 36
        versionCode = currentVersionCode
        versionName = "1.0.0"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        getByName("release") {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    flavorDimensions += "host"
    productFlavors {
        create("alpha800") {
            dimension = "host"
            manifestPlaceholders["hostPackage"] = "com.xcadey.bike_computer"
            buildConfigField("String", "HOST_PACKAGE", "\"com.xcadey.bike_computer\"")
        }
    }
}

dependencies {
    val sdkProject = findProject(":sdk")
    if (sdkProject != null) {
        implementation(sdkProject)
    } else {
        implementation("com.xcadey:xcadey-sdk:${providers.gradleProperty("xcadeySdkVersion").get()}")
    }
}
