plugins { id("com.android.library") }

android {
    namespace = "de.thonktank.autosecretary.inference"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    ndkVersion = "28.2.13676358"
    // Emulator lanes reuse the libraries extracted from this run's verified product APK.
    val verifiedLibraries = providers.gradleProperty("assistantRuntimeDirectory").orNull
    if (verifiedLibraries != null) {
        val directory = file(verifiedLibraries)
        require(directory.resolve("x86_64/libautosecretary_assistant.so").isFile)
        sourceSets["main"].jniLibs.srcDir(directory)
    } else externalNativeBuild.cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
    }
}

// Every application variant uses the optimized production CPU kernels.
androidComponents.beforeVariants(androidComponents.selector().withBuildType("debug")) { it.enable = false }
