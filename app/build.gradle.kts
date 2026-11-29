plugins { alias(libs.plugins.android.application) }

android {
    namespace = "com.aya.launcher"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aya.launcher"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "1.4.0"
        resourceConfigurations += listOf("en", "tr")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Kişisel kullanım: debug anahtarıyla imzalanır, böylece APK doğrudan kurulabilir.
            // Yayınlayacaksan kendi keystore'unu tanımla.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    packaging { resources { excludes += setOf("META-INF/**", "kotlin/**", "**.properties") } }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    buildFeatures { buildConfig = false; resValues = false }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

// Üretim sınıf yoluna Kotlin sızmasın (APK küçük kalsın).
configurations.configureEach { exclude(group = "org.jetbrains.kotlin") }

dependencies { /* bilerek boş: yalnızca Android SDK */ }

// Her derlemeden/kurulumdan sonra APK'yı proje klasöründeki sabit "APK" klasörüne kopyalar ve yolunu yazar
// (Run ile kurulumda da çalışır; Build penceresinde "APK: ..." satırına bak).
tasks.configureEach {
    if (name == "packageDebug" || name == "packageRelease") {
        val variant = name.removePrefix("package").lowercase()
        val src = layout.buildDirectory.file("outputs/apk/$variant/app-$variant.apk")
        val dstDir = rootProject.layout.projectDirectory.dir("APK")
        doLast {
            val f = src.get().asFile
            if (f.exists()) {
                dstDir.asFile.mkdirs()
                val d = File(dstDir.asFile, "AYALauncher-$variant.apk")
                f.copyTo(d, overwrite = true)
                println("APK: ${d.absolutePath}")
            }
        }
    }
}
