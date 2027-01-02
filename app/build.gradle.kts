import java.util.Properties
import java.util.concurrent.atomic.AtomicBoolean
import org.gradle.api.GradleException
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.testing.Test

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val localSettings = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val signingDir = localSettings.getProperty("releaseSigningDir")?.let { rootProject.file(it) }
val keystorePropsFile = (signingDir ?: rootProject.projectDir).resolve("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.liquidglass.timer"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.liquidglass.timer"
        minSdk = 31
        targetSdk = 36
        versionCode = 17
        versionName = "2.0.1"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                val configuredStore = keystoreProps.getProperty("storeFile")
                // A shared signing directory can contain a path from a different OS.
                storeFile = signingDir?.resolve(configuredStore.replace('\\', '/').substringAfterLast('/'))
                    ?: file(configuredStore)
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    testImplementation(libs.junit)
}

val alarmReliabilityTestClasses = listOf(
    "com.liquidglass.timer.alarm.NfcReaderSessionTest",
    "com.liquidglass.timer.alarm.AlarmPausesTest",
    "com.liquidglass.timer.alarm.AlarmScheduleCalculatorTest",
    "com.liquidglass.timer.alarm.AlarmSchedulePolicyTest",
    "com.liquidglass.timer.alarm.AlarmWakeDeadlineTest",
    "com.liquidglass.timer.alarm.AlarmReschedulePlannerTest",
    "com.liquidglass.timer.alarm.AlarmRingingCoordinatorTest",
    "com.liquidglass.timer.alarm.AlarmReliabilityRulesTest",
    "com.liquidglass.timer.alarm.AlarmCodecGroupTest"
)

val alarmReliabilityGatePassed = AtomicBoolean(false)

val alarmReliabilityCheck = tasks.register<JavaExec>("alarmReliabilityCheck") {
    group = "verification"
    description = "Mandatory deterministic JVM verification of alarm scheduling and deadline reliability rules"
    dependsOn(
        "compileDebugUnitTestKotlin",
        "compileDebugUnitTestJavaWithJavac",
        "processDebugUnitTestJavaRes"
    )
    mainClass.set("com.liquidglass.timer.alarm.AlarmReliabilityRunner")
    setArgs(alarmReliabilityTestClasses)
    // Never cache/up-to-date-skip a mandatory gate.
    outputs.upToDateWhen { false }
    doLast {
        // In-memory marker only for this Gradle invocation; never persisted to disk.
        alarmReliabilityGatePassed.set(true)
    }
}

afterEvaluate {
    val unitTest = tasks.named<Test>("testDebugUnitTest").get()
    alarmReliabilityCheck.configure {
        classpath = unitTest.classpath + unitTest.testClassesDirs
        workingDir = unitTest.workingDir
    }
}

val verifyAlarmReliabilityGate = tasks.register("verifyAlarmReliabilityGate") {
    group = "verification"
    description = "Fails when :app:alarmReliabilityCheck did not execute and pass in this build invocation"
    dependsOn(alarmReliabilityCheck)
    outputs.upToDateWhen { false }
    doLast {
        if (!alarmReliabilityGatePassed.get()) {
            throw GradleException(
                ":app:alarmReliabilityCheck did not execute and pass in this build invocation. " +
                    "Skipping it with -x, onlyIf, or disabled tasks is not allowed."
            )
        }
    }
}

val alarmReliabilityGatedTasks = setOf(
    "check",
    "assembleDebug",
    "assembleRelease",
    "bundleRelease",
    "packageDebug",
    "packageRelease",
    "packageReleaseBundle",
    "signReleaseBundle"
)

tasks.configureEach {
    if (name in alarmReliabilityGatedTasks) {
        dependsOn(verifyAlarmReliabilityGate)
        val gatedTaskPath = path
        // If the gate did not pass, force action execution so doFirst throws even when
        // an output-producing packaging task would otherwise be UP-TO-DATE.
        outputs.upToDateWhen { alarmReliabilityGatePassed.get() }
        doFirst {
            if (!alarmReliabilityGatePassed.get()) {
                throw GradleException(
                    ":app:alarmReliabilityCheck must execute and pass in this same build before " +
                        "$gatedTaskPath. Do not skip it with -x, onlyIf, or disabled tasks."
                )
            }
        }
    }
}
