plugins {
    kotlin("multiplatform")
    id("com.android.application")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.sqldelight")
    id("com.google.devtools.ksp")
}

kotlin {
    androidTarget()
    jvm("desktop")
    sourceSets {
        val commonMain by getting
        val commonTest by getting
        val androidMain by getting
        val androidUnitTest by getting
        val desktopMain by getting
        val desktopTest by getting

        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.2")
            implementation("app.cash.sqldelight:runtime:2.0.2")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
        }
        desktopTest.dependencies {
            implementation(kotlin("test"))
            implementation("app.cash.sqldelight:sqlite-driver:2.0.2")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
        }
        androidUnitTest.dependencies {
            implementation(kotlin("test"))
        }
        androidMain.dependencies {
            implementation("androidx.activity:activity-compose:1.10.1")
            implementation("androidx.biometric:biometric:1.1.0")
            implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
            implementation("com.google.mlkit:text-recognition:16.0.1")
            implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
            implementation("com.google.mlkit:text-recognition-devanagari:16.0.1")
            implementation("com.google.mlkit:text-recognition-japanese:16.0.1")
            implementation("com.google.mlkit:text-recognition-korean:16.0.1")
            implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
            implementation("com.google.zxing:core:3.5.3")
            implementation("org.bouncycastle:bcprov-jdk18on:1.87")
            implementation("androidx.room:room-runtime:2.8.5")
            implementation("androidx.room:room-ktx:2.8.5")
        }
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation("org.apache.pdfbox:pdfbox:3.0.5")
            implementation("app.cash.sqldelight:sqlite-driver:2.0.2")
            implementation("org.bouncycastle:bcprov-jdk18on:1.87")
        }
    }
}

dependencies {
    add("kspAndroid", "androidx.room:room-compiler:2.8.5")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

sqldelight {
    databases {
        create("DiaryDatabase") {
            packageName.set("app.lifelog.db")
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
            verifyMigrations.set(true)
        }
    }
}

android {
    namespace = "app.lifelog"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.lifelog"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
}

compose.desktop {
    application { mainClass = "app.lifelog.DesktopMainKt" }
}
