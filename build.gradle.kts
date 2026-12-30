plugins {
    // Subprojects share the Kotlin plugins and their build services.
    id("com.eignex.kmp") apply false
    id("com.eignex.publish.github") apply false
}

// Lab preparation and execution can run on different workers. Build both binaries before staging.
tasks.addRule("nativeBigIntAgainst_<baseline commit>") {
    val baseline = removePrefix("nativeBigIntAgainst_")
    if (baseline != this && baseline.matches(Regex("[0-9a-f]{40}"))) {
        tasks.register<Exec>(this) {
            dependsOn(":util:compileKotlinLinuxX64")
            environment("BASE", baseline)
            environment("CANDIDATE", "HEAD")
            environment("OUT", layout.buildDirectory.dir("native-bigint").get().asFile)
            commandLine("benchmarks/native-bigint/build.sh")
        }
    }
}

allprojects {
    repositories {
        ivy {
            url = uri("https://github.com/Eignex/kbuild/releases/download")
            patternLayout { artifact("v[revision]/[artifact]-[revision](-[classifier]).[ext]") }
            metadataSources { gradleMetadata() }
            content { includeModule("com.eignex", "kbuild-platform") }
        }
        mavenCentral()
    }
}
