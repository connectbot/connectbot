import org.connectbot.buildlogic.AndroidVersions
import org.connectbot.buildlogic.MoshArtifactsExtension
import org.connectbot.buildlogic.PrepareMoshArtifacts
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.util.UUID


plugins {
    id("org.connectbot.mosh-artifacts")
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.app.versioning)
    alias(libs.plugins.easylauncher)
    alias(libs.plugins.spotless)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.kover)
    alias(libs.plugins.sonarqube)
}

val moshReleaseTag = extensions.getByType<MoshArtifactsExtension>().releaseTag.get()
val prepareOssMoshArtifacts = tasks.named<PrepareMoshArtifacts>("prepareOssMoshArtifacts")

appVersioning {
    tagFilter.set("v1.12.*")
    overrideVersionCode { gitTag, _, _ ->
        AndroidVersions.code(gitTag.rawTagName, gitTag.commitsSinceLatestTag)
    }
    overrideVersionName { gitTag, _, _ ->
        if (gitTag.commitsSinceLatestTag != 0) {
            "git-${gitTag.rawTagName}-${gitTag.commitsSinceLatestTag}"
        } else {
            gitTag.rawTagName
        }
    }
}

val checkAppVersioning = tasks.register("checkAppVersioning") {
    group = "verification"
    description = "Verify Android release and prerelease version allocation boundaries."
    doLast {
        val examples = listOf(
            Triple("v1.11.1", 0, 11_101_000),
            Triple("v1.11.2", 0, 11_102_000),
            Triple("v1.11.49", 0, 11_149_000),
            Triple("v1.11.49", 999, 11_149_999),
            Triple("v1.12.0-alpha", 0, 11_150_000),
            Triple("v1.12.0-alpha", 125, 11_150_125),
            Triple("v1.12.0-alpha", 49_999, 11_199_999),
            Triple("v1.12.0", 0, 11_200_000),
            Triple("v1.12.0", 999, 11_200_999),
            Triple("v1.12.1", 0, 11_201_000),
        )
        examples.forEach { (tag, commits, expected) ->
            check(AndroidVersions.code(tag, commits) == expected) { "$tag + $commits must be $expected" }
        }
        val invalid = listOf(
            "v1.11.50" to 0,
            "v1.11.2" to 1_000,
            "v1.12.0-alpha" to 50_000,
            "v1.12.0-alpha" to -1,
            "v1.12.0-alpha.2" to 0,
            "v1.12.0-beta" to 0,
            "v1.12.0-rc.1" to 0,
            "v1.12.1-alpha" to 0,
            "v1.0.0-alpha" to 0,
            "v1.100.0" to 0,
            "v210.0.0" to 0,
        )
        invalid.forEach { (tag, commits) ->
            check(runCatching { AndroidVersions.code(tag, commits) }.isFailure) { "$tag + $commits must fail" }
        }
    }
}
tasks.named("check") { dependsOn(checkAppVersioning) }

android {
    namespace = "org.connectbot"

    dynamicFeatures += setOf(":mosh")

    defaultConfig {
        applicationId = "org.connectbot"

        vectorDrawables.useSupportLibrary = true

        ndk {
            abiFilters.addAll(listOf("x86", "x86_64", "armeabi-v7a", "arm64-v8a"))
            debugSymbolLevel = "full"
        }

        testApplicationId = "org.connectbot.tests"
        testInstrumentationRunner = "org.connectbot.HiltTestRunner"

        // The following argument makes the Android Test Orchestrator run its
        // "pm clear" command after each test invocation. This command ensures
        // that the app's state is completely cleared between tests.
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        testInstrumentationRunnerArguments["useTestStorageService"] = "true"
    }

    androidResources {
        generateLocaleConfig = true
    }

    bundle {
        language {
            enableSplit = true
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    signingConfigs {
        if (project.hasProperty("keystorePassword")) {
            create("release") {
                storeFile = file(property("keystoreFile") as String)
                storePassword = property("keystorePassword") as String
                keyAlias = property("keystoreAlias") as String
                keyPassword = property("keystorePassword") as String
            }
        }
    }

    buildTypes {
        release {
            manifestPlaceholders["memtagMode"] = "async"
            isShrinkResources = true
            isMinifyEnabled = true

            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard.cfg")
            testProguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard.cfg", "proguard-tests.cfg")

            if (project.hasProperty("keystorePassword")) {
                signingConfig = signingConfigs.getByName("release")
            }
        }

        debug {
            manifestPlaceholders["memtagMode"] = "sync"
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard.cfg", "proguard-debug.cfg")
            testProguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard.cfg", "proguard-tests.cfg")

            applicationIdSuffix = ".debug"
            enableAndroidTestCoverage = true
        }
    }

    flavorDimensions.add("license")

    productFlavors {
        // This product flavor uses the Conscrypt library which is open
        // source and licensed under Apache 2.
        create("oss") {
            dimension = "license"
            versionNameSuffix = "-oss"
            // No Google Play Services available for downloadable fonts
            buildConfigField("Boolean", "HAS_DOWNLOADABLE_FONTS", "false")
            buildConfigField("String", "MOSH_RELEASE_TAG", "\"$moshReleaseTag\"")
        }

        // This product flavor uses the Google Play Services library for
        // ProviderInstaller. It uses Conscrypt under-the-hood, but the
        // Google Play Services SDK itself is not open source.
        create("google") {
            dimension = "license"
            versionNameSuffix = ""
            // Google Play Services available for downloadable fonts
            buildConfigField("Boolean", "HAS_DOWNLOADABLE_FONTS", "true")
            buildConfigField("String", "MOSH_RELEASE_TAG", "\"$moshReleaseTag\"")
        }
    }

    testOptions {
        execution = "ANDROID_TEST_ORCHESTRATOR"
        animationsDisabled = true
        unitTests.isIncludeAndroidResources = true
    }

    sourceSets {
        getByName("main") {
            assets.directories.add("build/generated/exportSchema")
        }
        getByName("test") {
            kotlin.directories.add("src/sharedTest/kotlin")
        }
        getByName("testOss") {
            kotlin.directories.add("src/sharedTest/kotlin")
        }
        getByName("testGoogle") {
            kotlin.directories.add("src/sharedTest/kotlin")
        }
        getByName("androidTest") {
            kotlin.directories.add("src/sharedTest/kotlin")
            assets.directories.add("schemas")
        }
    }

    lint {
        abortOnError = true
        lintConfig = file("lint.xml")
        checkTestSources = true
    }

    packaging {
        resources.excludes.add("META-INF/LICENSE.txt")
        resources.excludes.add("LICENSE.txt")
        resources.excludes.add("**/*.gwt.xml")
    }

    externalNativeBuild {
        cmake {
            path = file("CMakeLists.txt")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Use compiler outputs rather than AGP's optional instrumentation intermediates.
tasks.register<Sync>("stageSonarClasses") {
    group = "verification"
    description = "Stages compiled classes for isolated SonarCloud analysis"
    into(layout.buildDirectory.dir("sonar-classes"))
    for (variant in listOf("OssDebug", "GoogleDebug")) {
        for ((kind, suffix) in listOf("main" to "", "test" to "UnitTest")) {
            val variantPath = variant.replaceFirstChar { it.lowercaseChar() }
            from(tasks.named<KotlinCompile>("compile${variant}${suffix}Kotlin").flatMap { it.destinationDirectory }) {
                include("**/*.class")
                into("$kind/$variantPath/kotlin")
            }
            from(tasks.named<JavaCompile>("compile${variant}${suffix}JavaWithJavac").flatMap { it.destinationDirectory }) {
                include("**/*.class")
                into("$kind/$variantPath/java")
            }
        }
    }
}

// Export dependency data without sharing Gradle caches with the authenticated scanner.
tasks.register<Sync>("stageSonarLibraries") {
    group = "verification"
    description = "Stages dependency JARs for isolated SonarCloud analysis"
    into(layout.buildDirectory.dir("sonar-libraries"))
    for (variant in listOf("OssDebug", "GoogleDebug")) {
        from(tasks.named<JavaCompile>("compile${variant}JavaWithJavac").map { it.classpath }) {
            include("*.jar")
            // Android dependencies can share the filename classes.jar.
            eachFile {
                name = "${UUID.nameUUIDFromBytes(file.absolutePath.toByteArray())}-$name"
            }
            into(variant)
        }
    }
    from(androidComponents.sdkComponents.bootClasspath) {
        into("android")
    }
}

val sonarJavaBinaries = mutableListOf<Provider<String>>()
val sonarJavaTestBinaries = mutableListOf<Provider<String>>()
val sonarAndroidLintReportPaths = mutableListOf<Provider<String>>()

// AGP's bundle-to-APK cache does not track the signing keystore contents.
// Reusing APKs from another CI runner can give the app a different certificate
// from the freshly signed test APK, making Orchestrator discover zero tests.
tasks.matching { it.name.startsWith("makeApkFromBundleFor") }.configureEach {
    outputs.cacheIf("APK signatures must use this build's signing key") { false }
    outputs.upToDateWhen { false }
}

androidComponents {
    onVariants(selector().withFlavor("license" to "oss")) { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(prepareOssMoshArtifacts) { it.jniLibsDirectory }
        variant.sources.assets?.addGeneratedSourceDirectory(prepareOssMoshArtifacts) { it.assetsDirectory }
        variant.packaging.jniLibs.useLegacyPackaging.set(true)
        variant.packaging.jniLibs.useLegacyPackagingFromBundle.set(true)
    }

    onVariants(selector().withFlavor("license" to "google")) { variant ->
        // The Play-delivered mosh-client needs an executable path in nativeLibraryDir.
        variant.packaging.jniLibs.useLegacyPackaging.set(true)
        variant.packaging.jniLibs.useLegacyPackagingFromBundle.set(true)
    }

    onVariants(selector().withBuildType("debug")) { variant ->
        val variantName = variant.name
        val variantTaskName = variantName.replaceFirstChar { it.uppercaseChar() }

        sonarJavaBinaries +=
            layout.buildDirectory
                .dir("intermediates/classes/$variantName/jacoco$variantTaskName/dirs")
                .map { it.asFile.path }
        sonarJavaBinaries +=
            layout.buildDirectory
                .dir("intermediates/javac/$variantName/compile${variantTaskName}JavaWithJavac/classes")
                .map { it.asFile.path }
        sonarJavaTestBinaries +=
            layout.buildDirectory
                .dir("intermediates/classes/${variantName}UnitTest/transform${variantTaskName}UnitTestClassesWithAsm/dirs")
                .map { it.asFile.path }
        sonarJavaTestBinaries +=
            layout.buildDirectory
                .dir("intermediates/javac/${variantName}AndroidTest/compile${variantTaskName}AndroidTestJavaWithJavac/classes")
                .map { it.asFile.path }
        sonarAndroidLintReportPaths +=
            layout.buildDirectory
                .file("reports/lint-results-$variantName.xml")
                .map { it.asFile.path }
    }
}

kover {
    // Filter compiler-generated Compose branches while retaining application logic coverage.
    useJacoco(libs.versions.jacoco.get())
    reports {
        filters {
            excludes {
                // Third-party code vendored in the source tree
                packages(
                    "de.mud.*",
                    "com.google.ase",
                    "org.apache.*",
                    "org.keyczar.*",
                    "org.openintents.*",
                )
                // Hilt/Dagger generated code
                packages("dagger.*", "hilt_aggregated_deps")
                classes(
                    "*_MembersInjector",
                    "*_MembersInjector\$*",
                    "*_Factory",
                    "*_Factory\$*",
                    "*Hilt_*",
                    "*_GeneratedInjector",
                    "*_HiltModules*",
                    "*_HiltComponents*",
                    "*Module_Provide*",
                    "*Module_Bind*",
                )
                // Room generated implementations
                classes(
                    "*_Impl",
                    "*_Impl\$*",
                    "*_AutoMigration_*",
                    "*_AutoMigration_*\$*",
                )
                // Build config
                classes("*.BuildConfig")
            }
        }
    }
}

sonar {
    properties {
        property("sonar.projectKey", "connectbot_connectbot")
        property("sonar.organization", "connectbot")
        property("sonar.host.url", "https://sonarcloud.io")
        property(
            "sonar.exclusions",
            """
            |src/main/java/com/google/ase/**,
            |src/main/java/de/mud/**,
            |src/main/java/org/apache/**,
            |src/main/java/org/keyczar/**,
            |src/main/java/org/openintents/**
            """.trimMargin(),
        )
        property(
            "sonar.coverage.jacoco.xmlReportPaths",
            """
            |build/reports/kover/reportOssDebug.xml,
            |build/reports/kover/reportGoogleDebug.xml,
            |build/reports/coverage/androidTest/oss/debug/connected/report.xml,
            |build/reports/coverage/androidTest/google/debug/connected/report.xml,
            """.trimMargin(),
        )
    }
}

afterEvaluate {
    sonar {
        properties {
            property("sonar.java.binaries", sonarJavaBinaries.joinToString(",") { it.get() })
            property("sonar.java.test.binaries", sonarJavaTestBinaries.joinToString(",") { it.get() })
            property("sonar.androidLint.reportPaths", sonarAndroidLintReportPaths.joinToString(",") { it.get() })
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Resolve each SDK separately so Gradle retains every required version of android-all-instrumented.
val robolectricSdks = libs.bundles.robolectric.sdks.get().map { sdk ->
    configurations.detachedConfiguration(dependencies.create(sdk)).apply {
        isTransitive = false
    }
}
val robolectricSdkDirectory = layout.buildDirectory.dir("robolectric-sdks")
val stageRobolectricSdks = tasks.register<Sync>("stageRobolectricSdks") {
    from(robolectricSdks)
    into(robolectricSdkDirectory)
}

tasks.withType<Test>().configureEach {
    dependsOn(stageRobolectricSdks)
    inputs.dir(robolectricSdkDirectory).withPropertyName("robolectricSdks").withPathSensitivity(PathSensitivity.RELATIVE)
    // Load the SDKs staged from Gradle's dependency cache.
    systemProperty("robolectric.dependency.dir", robolectricSdkDirectory.get().asFile.absolutePath)
    // Mockito's inline mock maker appends to the bootstrap classpath.
    jvmArgs("--add-opens", "java.base/java.lang=ALL-UNNAMED", "-Xshare:off")
    // Robolectric's cached Android resources use a heap separate from the Gradle daemon.
    maxHeapSize = "2g"
    maxParallelForks = 1
}

// Generate filtered export schema from Room schema
// Includes keyboard configuration and host/profile tables in the export schema
val generateExportSchema = tasks.register("generateExportSchema") {
    val exportTables = setOf("profiles", "hosts", "port_forwards", "automation_actions", "keyboard_layouts", "keyboard_macros", "keyboard_items")
    val excludedFields = setOf("last_connect", "host_key_algo")

    // Read schema version from Room's @Database annotation.
    val databaseFile = file("src/main/java/org/connectbot/data/ConnectBotDatabase.kt")
    val schemaVersion =
        databaseFile
            .readText()
            .let { Regex("""@Database\s*\([\s\S]*?version\s*=\s*(\d+)""").find(it) }
            ?.groupValues
            ?.get(1)
            ?.toInt()
            ?: error("Could not find @Database version in $databaseFile")
    val inputFile = file("schemas/org.connectbot.data.ConnectBotDatabase/$schemaVersion.json")
    val outputDir = file("build/generated/exportSchema")
    val outputFile = file("$outputDir/export_schema.json")

    inputs.file(databaseFile)
    inputs.file(inputFile)
    outputs.file(outputFile)

    doLast {
        val inputJson = groovy.json.JsonSlurper().parseText(inputFile.readText()) as Map<*, *>
        val database = inputJson["database"] as Map<*, *>
        val entities = database["entities"] as List<*>

        // Filter entities to only include export tables
        val filteredEntities =
            entities
                .filter { entity ->
                    val entityMap = entity as Map<*, *>
                    entityMap["tableName"] in exportTables
                }.map { entity ->
                    val entityMap = (entity as Map<*, *>).toMutableMap()
                    // Mark excluded fields instead of removing them (needed for NOT NULL defaults)
                    val fields = entityMap["fields"] as List<*>
                    entityMap["fields"] =
                        fields.map { field ->
                            val fieldMap = (field as Map<*, *>).toMutableMap()
                            if (fieldMap["columnName"] in excludedFields) {
                                fieldMap["excluded"] = true
                            }
                            fieldMap
                        }
                    entityMap
                }

        val filteredSchema =
            mapOf(
                "formatVersion" to inputJson["formatVersion"],
                "database" to
                    mapOf(
                        "version" to database["version"],
                        "entities" to filteredEntities,
                    ),
            )

        outputDir.mkdirs()
        outputFile.writeText(groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(filteredSchema)))
    }
}

// Ensure export schema is generated before tasks that read from the assets directory
tasks
    .matching {
        (it.name.contains("merge") && it.name.contains("Assets")) ||
            it.name.contains("Lint", ignoreCase = true)
    }.configureEach {
        dependsOn(generateExportSchema)
    }

// Keep KSP's generated Hilt test application on javac's source path even when
// the generated directory does not exist yet in a clean build.
tasks.withType<JavaCompile>().matching {
    it.name.startsWith("compile") && it.name.endsWith("UnitTestJavaWithJavac")
}.configureEach {
    val componentName = name.removePrefix("compile").removeSuffix("JavaWithJavac")
    val componentDirectory = componentName.replaceFirstChar { it.lowercaseChar() }
    val generatedJava = layout.buildDirectory.dir("generated/ksp/$componentDirectory/java")
    source(files(generatedJava).builtBy("ksp${componentName}Kotlin"))
}

// Lint analyzes Hilt-generated test sources, but AGP does not automatically make its
// test-analysis tasks depend on the corresponding KSP tasks.
tasks
    .matching {
        it.name.startsWith("lintAnalyze") &&
            (it.name.endsWith("UnitTest") || it.name.endsWith("AndroidTest"))
    }.configureEach {
        val componentName = name.removePrefix("lintAnalyze")
        dependsOn("ksp${componentName}Kotlin")
    }

// Keep Hilt's Kotlin metadata reader in sync with the compiler.
configurations.configureEach {
    resolutionStrategy.force("org.jetbrains.kotlin:kotlin-metadata-jvm:${libs.versions.kotlin.get()}")
}

dependencies {
    implementation(libs.zmodemlib)
    coreLibraryDesugaring(libs.desugar)
    implementation(libs.json5)
    implementation(libs.sshlib)
    implementation(libs.yubikit.android)
    implementation(libs.yubikit.piv)
    implementation(libs.sshlib.legacy)
    implementation(libs.termlib)
    implementation(libs.telnetlib)
    implementation(libs.telnetlib.ktor)
    implementation(libs.androidx.media3.common.ktx)
    implementation(libs.androidx.navigation.testing)
    implementation(libs.androidx.ui)
    implementation(libs.reorderable)
    "googleImplementation"(libs.play.services.basement)
    "googleImplementation"(libs.play.feature.delivery)
    testImplementation(libs.play.feature.delivery)
    "ossImplementation"(libs.conscrypt.android)

    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.appcompat.resources)
    implementation(libs.androidx.preference)
    implementation(libs.material)
    implementation(libs.timber)
    implementation(libs.slf4j.api)
    implementation(libs.re2j)
    implementation(libs.reorderable)

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.navigationevent.core)
    implementation(libs.androidx.navigationevent.compose)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.navigation.compose)
    ksp(libs.hilt.android.compiler)

    androidTestImplementation(libs.hilt.android.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    kspAndroidTest(libs.hilt.android.compiler)

    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.android.compiler)
    testImplementation(libs.androidx.compose.ui.test)
    testImplementation(libs.androidx.compose.ui.test.junit4)

    implementation(libs.androidx.biometric)
    implementation(libs.androidx.core)

    implementation(project(":ctap2-android"))
    implementation(project(":ctap2"))
    kover(project(":ctap2"))
    kover(project(":ctap2-android"))

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.espresso.intents)
    androidTestImplementation(libs.androidx.espresso.contrib) {
        exclude(group = "com.google.android.apps.common.testing.accessibility.framework", module = "accessibility-test-framework")
    }
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.assertj.core)

    androidTestUtil(libs.androidx.test.orchestrator)

    testImplementation(libs.junit)
    testImplementation(libs.asm)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.test.runner)
    testImplementation(libs.yubikit.android)
    testImplementation(libs.yubikit.fido) {
        // YubiKit 3.0.0 declares Moshi but does not reference it; Okio is transitive.
        exclude(group = "com.squareup.moshi", module = "moshi")
    }
    testImplementation(libs.mockito.core)
    testImplementation(libs.mockito.kotlin)
    // Older Objenesis JARs have an index that becomes invalid when AGP splits Java resources.
    testRuntimeOnly(libs.objenesis)
    testImplementation(libs.assertj.core)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)

    testCompileOnly(libs.conscrypt.openjdk.uber)
    testRuntimeOnly(libs.conscrypt.android)
    testImplementation(libs.conscrypt.openjdk.uber)
}
