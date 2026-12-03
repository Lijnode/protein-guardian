import com.android.build.api.artifact.SingleArtifact
import java.util.Properties

plugins {
    id("com.android.application") version "8.11.2"
}

val releaseSigningFile = rootProject.layout.projectDirectory.file(".signing/release.properties")
val releaseSigningProperties = Properties().apply {
    providers.fileContents(releaseSigningFile).asBytes.orNull?.let { load(it.inputStream()) }
}
val releaseKeystore = releaseSigningProperties.getProperty("storeFile")?.let {
    releaseSigningFile.asFile.parentFile.resolve(it)
}
val releaseSigningReady = releaseKeystore?.isFile == true &&
    listOf("storePassword", "keyAlias", "keyPassword").all {
        !releaseSigningProperties.getProperty(it).isNullOrBlank()
    }

val xiaomiIslandBusiness = providers.gradleProperty("guardianXiaomiIslandBusiness").orElse("").get()
require(xiaomiIslandBusiness.matches(Regex("[A-Za-z0-9_-]*"))) {
    "guardianXiaomiIslandBusiness must be an approved Xiaomi scene identifier."
}

android {
    namespace = "com.lorrey.proteinguardian"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.lorrey.proteinguardian.v2"
        minSdk = 23
        targetSdk = 35
        versionCode = 4
        versionName = "2.0"
        buildConfigField("String", "XIAOMI_ISLAND_BUSINESS", "\"$xiaomiIslandBusiness\"")
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    if (releaseSigningReady) {
        val releaseSigning = signingConfigs.create("guardianRelease") {
            storeFile = releaseKeystore
            storePassword = releaseSigningProperties.getProperty("storePassword")
            keyAlias = releaseSigningProperties.getProperty("keyAlias")
            keyPassword = releaseSigningProperties.getProperty("keyPassword")
        }
        buildTypes.getByName("release").signingConfig = releaseSigning
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.navigation:navigation-fragment:2.8.5")
    implementation("androidx.room:room-runtime:2.6.1")
    annotationProcessor("androidx.room:room-compiler:2.6.1")
}

androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    val apkName = "protein-guardian-v${android.defaultConfig.versionName}.apk"
    tasks.register<Copy>("packageGuardianReleaseApk") {
        group = "build"
        description = "Builds the signed release APK and copies it to the project's apk directory."
        doFirst {
            check(releaseSigningReady) {
                "Release signing is missing. Configure .signing/release.properties and its keystore."
            }
        }
        from(variant.artifacts.get(SingleArtifact.APK)) {
            include("*.apk")
            rename { apkName }
        }
        into(rootProject.layout.projectDirectory.dir("apk"))
    }
}
