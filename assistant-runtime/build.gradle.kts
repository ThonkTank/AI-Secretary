plugins { id("com.android.library") }

// Emulator lanes reuse the libraries extracted from the verified APK in their workflow run.
val verifiedLibraries = providers.gradleProperty("assistantRuntimeDirectory").orNull

android {
    namespace = "de.thonktank.autosecretary.inference"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    ndkVersion = "28.2.13676358"
    if (verifiedLibraries == null) externalNativeBuild.cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
    }
}

androidComponents {
    // Every application variant uses the optimized production CPU kernels.
    beforeVariants(selector().withBuildType("debug")) { it.enable = false }
    if (verifiedLibraries != null) onVariants { variant ->
        val directory = file(verifiedLibraries)
        require(directory.resolve("x86_64/libautosecretary_assistant.so").isFile)
        variant.sources.jniLibs?.addStaticSourceDirectory(directory.absolutePath)
    }
}
