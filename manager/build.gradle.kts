import com.android.build.api.dsl.ApplicationExtension
import com.android.build.gradle.api.AndroidBasePlugin
import java.nio.charset.StandardCharsets

plugins {
    alias(libs.plugins.agp.app) apply false
    alias(libs.plugins.agp.lib) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.lsplugin.cmaker)
}

val arm64Abi = "arm64-v8a"
val requestedAbi = findProperty("ABI")?.toString()
require(requestedAbi == null || requestedAbi == arm64Abi) {
    "ZySU supports only $arm64Abi; requested ABI: $requestedAbi"
}
val buildAbiList = provider { listOf(arm64Abi) }

cmaker {
    default {
        cppFlags.removeAll { it.startsWith("-std=c++") }
        cppFlags += "-std=c++17"
        arguments.addAll(
            arrayOf(
                "-DANDROID_STL=none",
            )
        )
        abiFilters(*buildAbiList.get().toTypedArray())
    }
    buildTypes {
        if (it.name == "release") {
            arguments += "-DDEBUG_SYMBOLS_PATH=${layout.buildDirectory.asFile.get().absolutePath}/symbols"
        }
    }
}

val androidMinSdkVersion = 31
val androidTargetSdkVersion = 37
val androidCompileSdkVersion = 37
val androidBuildToolsVersion = "36.1.0"
val androidCompileNdkVersion = libs.versions.ndk.get()
val androidCmakeVersion = "3.22.1"
val androidSourceCompatibility = JavaVersion.VERSION_21
val androidTargetCompatibility = JavaVersion.VERSION_21
private val repositoryRoot = rootProject.projectDir.parentFile
val ksudLibraryName = providers.fileContents(
    layout.projectDirectory.file("ksud-library-name.txt")
).asText.get().trim().also { name ->
    require(Regex("lib[A-Za-z0-9_]+\\.so").matches(name)) {
        "ksud-library-name.txt must contain a native library filename"
    }
}
private val dirtyVersionPattern = Regex(
    "(?:v?[0-9]+\\.[0-9]+\\.[0-9]+(?:[-+][0-9A-Za-z]+(?:[.-][0-9A-Za-z]+)*)?|[0-9a-fA-F]{8})-nc(?:@ZySU)?(?:[^0-9A-Za-z]|$)"
)
val kernelHasNc = hasKernelNc()
val ksudHasNc = kernelHasNc || gitHasChanges("userspace/ksud") || hasBundledKsudNc()
val managerHasNc = ksudHasNc || gitHasChanges("manager")
val managerVersionCode = versionCodeOverride("ZYSU_MANAGER_VERSION_CODE")
    ?: (10000 - 3135 + getGitCommitCount())
val managerVersionName = versionNameOverride("ZYSU_MANAGER_VERSION_NAME")
    ?.let { appendDirtySuffix("v${it.removePrefix("v")}", managerHasNc) }
    ?: computeManagerVersionName(managerHasNc)
val ksudBundledVersion = versionNameOverride("ZYSU_KSUD_VERSION_NAME")
    ?.let { appendDirtySuffix(it.removePrefix("v"), ksudHasNc) }
    ?: computeKsudBundledVersion(ksudHasNc)

extra.set("androidCompileNdkVersion", androidCompileNdkVersion)
extra.set("androidCmakeVersion", androidCmakeVersion)
extra.set("managerVersionCode", managerVersionCode)
extra.set("managerVersionName", managerVersionName)
extra.set("ksudBundledVersion", ksudBundledVersion)
extra.set("ksudLibraryName", ksudLibraryName)

fun versionNameOverride(variable: String): String? {
    val value = providers.environmentVariable(variable).orNull?.takeIf { it.isNotEmpty() }
        ?: return null
    val pattern = Regex("v?[0-9]+\\.[0-9]+\\.[0-9]+(?:[-+][0-9A-Za-z]+(?:[.-][0-9A-Za-z]+)*)?")
    require(value.length <= 80 && pattern.matches(value)) {
        "$variable must be a version such as 1.8.0 or v1.8.0-rc.1, at most 80 characters"
    }
    return value
}

fun versionCodeOverride(variable: String): Int? {
    val value = providers.environmentVariable(variable).orNull?.takeIf { it.isNotEmpty() }
        ?: return null
    val code = value.takeIf { Regex("[0-9]+").matches(it) }?.toIntOrNull()
    require(code != null && code in 1..2100000000) {
        "$variable must be an integer from 1 to 2100000000"
    }
    return code
}

fun getGitCommitCount(): Int {
    return providers.exec {
        commandLine("git", "rev-list", "--count", "HEAD")
    }.standardOutput.asText.get().trim().toInt()
}

fun gitHasChanges(vararg paths: String): Boolean {
    val output = providers.exec {
        commandLine(
            listOf(
                "git",
                "-C",
                repositoryRoot.absolutePath,
                "-c",
                "core.autocrlf=true",
                "status",
                "--porcelain",
                "--untracked-files=normal",
                "--",
            ) + paths.toList()
        )
    }.standardOutput.asText.get().trim()
    return output.isNotEmpty()
}

fun fileHasDirtyVersion(file: java.io.File): Boolean {
    if (!file.isFile) return false
    return dirtyVersionPattern.containsMatchIn(file.readBytes().toString(StandardCharsets.ISO_8859_1))
}

fun hasKernelNc(): Boolean {
    val kernelDirectories = listOf(
        repositoryRoot.resolve("userspace/ksud/assets"),
        repositoryRoot.resolve("out"),
    )
    val builtKernelNc = kernelDirectories.any { directory ->
        directory.listFiles { file ->
            file.isFile && file.name.endsWith("_kernelsu.ko")
        }.orEmpty().any(::fileHasDirtyVersion)
    }
    return builtKernelNc || gitHasChanges("kernel", "uapi")
}

fun hasBundledKsudNc(): Boolean {
    val jniDirectory = repositoryRoot.resolve("manager/app/src/main/jniLibs")
    return jniDirectory.walkTopDown().any { file ->
        file.isFile && file.name == ksudLibraryName && fileHasDirtyVersion(file)
    }
}

fun appendDirtySuffix(version: String, dirty: Boolean): String {
    return if (dirty && !version.endsWith("-nc")) "$version-nc" else version
}

/** Manager version from latest tag: v1.4.0 or v1.4.0-8char_hash (git describe --tags). */
fun computeManagerVersionName(dirty: Boolean): String {
    val describe = providers.exec {
        commandLine("git", "describe", "--tags", "--always", "--abbrev=8")
    }.standardOutput.asText.get().trim()
    // "v1.4.0" or "v1.4.0-1-g56b0efb0" -> "v1.4.0-56b0efb0"
    val version = if (describe.contains("-g")) {
        describe.replace(Regex("-\\d+-g"), "-")
    } else {
        describe
    }
    return appendDirtySuffix(version, dirty)
}

/**
 * Mirror userspace/ksud/scripts/generate_version.py so the manager-bundled
 * ksud version is known at build time and we don't need to exec the daemon
 * at runtime just to find it out.
 */
fun computeKsudBundledVersion(dirty: Boolean): String {
    val describe = providers.exec {
        commandLine("git", "describe", "--tags", "--always", "--abbrev=8")
    }.standardOutput.asText.get().trim()
    val normalized = if (describe.contains("-g")) {
        describe.replace(Regex("-\\d+-g"), "-")
    } else {
        describe
    }
    return appendDirtySuffix(normalized.removePrefix("v"), dirty)
}

subprojects {
    plugins.withType(AndroidBasePlugin::class.java) {
        extensions.configure(ApplicationExtension::class.java) {
            compileSdk {
                version = release(androidCompileSdkVersion) { minorApiLevel = 1 }
            }
            ndkVersion = androidCompileNdkVersion
            buildToolsVersion = androidBuildToolsVersion

            defaultConfig {
                minSdk = androidMinSdkVersion
                targetSdk = androidTargetSdkVersion
                versionCode = managerVersionCode
                versionName = managerVersionName
                ndk {
                    abiFilters += buildAbiList.get()
                }
            }

            lint {
                abortOnError = true
                checkReleaseBuilds = false
            }

            compileOptions {
                sourceCompatibility = androidSourceCompatibility
                targetCompatibility = androidTargetCompatibility
            }
        }
    }
}
