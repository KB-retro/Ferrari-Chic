plugins { id("com.android.application") }

val repository = rootProject.projectDir
val sdl3Java = repository.resolve("third_party/rexglue-sdk/thirdparty/sdl3/android-project/app/src/main/java")

// SDL3's Java side must match the libSDL3.so built from the SDK's submodule.
val prepareSdlJava by tasks.registering(Copy::class) {
    from(sdl3Java)
    into(layout.buildDirectory.dir("generated/sdl-java"))
}

// Launcher art (arte/) and the PC port's settings template, packaged at build time.
val prepareArt by tasks.registering(Copy::class) {
    from(repository.resolve("arte")) {
        include("fondo_*.jpg", "iconos/icono_*.png")
        eachFile { path = name }
    }
    into(layout.buildDirectory.dir("generated/arte/drawable-nodpi"))
    includeEmptyDirs = false
}
val prepareAssets by tasks.registering(Copy::class) {
    from(repository.resolve("third_party/outrun/packaging/outrun.toml"))
    from(repository.resolve("arte")) { include("bso.*") }
    // Plume: the PC port's pipeline list and HD HUD art (only in builds with libdxcompiler.so).
    if (repository.resolve("android/app/src/main/jniLibs/arm64-v8a/libdxcompiler.so").isFile) {
        from(repository.resolve("third_party/outrun/native")) {
            include("native_pipelines.bin", "hud/*.png")
            into("nativo")
        }
    }
    // The game's own files (tools/preparar_juego.py): the APK always carries the game and
    // copies it to its folder on first start. Never versioned (build/ is ignored).
    if (repository.resolve("build/juego-lista.txt").isFile) {
        from(repository.resolve("build/juego")) { into("juego") }
        from(repository.resolve("build/juego-lista.txt")) { into("juego") }
    }
    // libadrenotools (drivers de GPU personalizados) y su liblinkernsbypass, BSD-2: su licencia va con el APK.
    from(repository.resolve("third_party/libadrenotools/LICENSE")) {
        into("licencias")
        rename { "libadrenotools.txt" }
    }
    from(repository.resolve("third_party/libadrenotools/lib/linkernsbypass/LICENSE")) {
        into("licencias")
        rename { "liblinkernsbypass.txt" }
    }
    into(layout.buildDirectory.dir("generated/assets"))
}

android {
    namespace = "es.kbretro.ferrari"
    compileSdk = 37
    defaultConfig {
        applicationId = "es.kbretro.ferrari"
        minSdk = 30
        targetSdk = 37
        // La versión la fija el workflow del APK (FERRARI_VERSION_NAME / _CODE), la misma que
        // lleva el nombre del archivo; fuera de Actions, 0.1.<ejecución> o 0.1.0.
        val runNumber = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toIntOrNull()
        versionCode = providers.environmentVariable("FERRARI_VERSION_CODE").orNull?.toIntOrNull() ?: runNumber ?: 1
        versionName = providers.environmentVariable("FERRARI_VERSION_NAME").orNull ?: "0.1.${runNumber ?: 0}"
        ndk { abiFilters += "arm64-v8a" }
    }
    // A fixed key keeps every build installable over the previous one.
    val keystore = providers.environmentVariable("FERRARI_KEYSTORE").orNull
    if (keystore != null) {
        signingConfigs {
            create("fija") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("FERRARI_SIGN_PASSWORD").get()
                keyAlias = "ferrari"
                keyPassword = providers.environmentVariable("FERRARI_SIGN_PASSWORD").get()
            }
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("fija")
    } else {
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("debug")
    }
    buildTypes.getByName("release") { isMinifyEnabled = false }
    // The GPU plugin is loaded from the folder of librexruntime.so: keep the libraries extracted.
    packaging { jniLibs { useLegacyPackaging = true } }
    sourceSets["main"].java.directories.add(layout.buildDirectory.dir("generated/sdl-java").get().asFile.path)
    sourceSets["main"].res.directories.add(layout.buildDirectory.dir("generated/arte").get().asFile.path)
    sourceSets["main"].assets.directories.add(layout.buildDirectory.dir("generated/assets").get().asFile.path)
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = false; textReport = true; textOutput = file("build/reports/lint-results-release.txt") }
}

tasks.named("preBuild") { dependsOn(prepareSdlJava, prepareArt, prepareAssets) }
