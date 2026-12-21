import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.puzzlebox.android.application.compose)
    alias(libs.plugins.puzzlebox.android.roborazzi)
    alias(libs.plugins.kotlin.serialization)
    // Merges the root google-services.json into resources (FirebaseInitProvider
    // auto-initializes FirebaseApp; the type-3 web client surfaces as default_web_client_id).
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.ivandsky.puzzlebox.app"

    defaultConfig {
        applicationId = "com.ivandsky.puzzlebox"
        // Agent builds pass -PagentVersionCode/-PagentVersionName (deliver build_identity.py); the fallback is the committed release value.
        // CI builds the GitHub release with this committed code. The release commit raises it to a code from
        // build_identity.py allocate, so a release installs over every check build (#2136), and check builds,
        // which allocate above the committed code, install over the release.
        versionCode = providers.gradleProperty("agentVersionCode").orNull?.toInt() ?: 2611
        versionName = providers.gradleProperty("agentVersionName").orNull ?: "0.42.3"
        // Device tests run on a plain Application; each test starts its own E2eKoinGraph.
        testInstrumentationRunner = "com.ivandsky.puzzlebox.app.device.PuzzleBoxTestRunner"
    }

    // The fakes graph and play fixtures serve both the JVM shell tests and the device tests.
    sourceSets {
        getByName("test").kotlin.directories.add("src/sharedTest/kotlin")
        getByName("androidTest").kotlin.directories.add("src/sharedTest/kotlin")
        // LinkedInArchiveE2ETest reads each LinkedIn game's committed by-id fixtures in place:
        // the game module stays their one home, so the E2E and the unit tests never drift.
        listOf("zip", "queens", "tango", "sudoku").forEach { game ->
            getByName("test").resources.directories.add("../games/$game/src/test/resources")
        }
        // The LinkedIn account E2Es answer with core/network's sanitized account fixtures, read in place for the same reason.
        getByName("test").resources.directories.add("../core/network/src/test/resources")
    }

    // The release key lives outside the repo (owner: ~/.gradle/gradle.properties, CI: -P from
    // secrets). Absent properties leave release unsigned; it never falls back to the debug key.
    val releaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
        .associateWith { providers.gradleProperty("puzzlebox.signing.$it").orNull }
    if (releaseSigning.values.all { it != null }) {
        signingConfigs.create("release") {
            storeFile = file(releaseSigning.getValue("storeFile")!!)
            storePassword = releaseSigning.getValue("storePassword")
            keyAlias = releaseSigning.getValue("keyAlias")
            keyPassword = releaseSigning.getValue("keyPassword")
        }
    }

    buildTypes {
        debug {
            // Debug and release install side by side; the debug label is "PuzzleBox Dev".
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
        // Release-like and profileable, for :benchmark (Macrobenchmark). Installs beside the user's
        // release and debug apps as com.ivandsky.puzzlebox.benchmark ("PuzzleBox Bench"), signed
        // out, with its own Firebase client (src/benchmark/google-services.json). Never measure
        // the release package: it holds the real account.
        create("benchmark") {
            initWith(getByName("release"))
            applicationIdSuffix = ".benchmark"
            matchingFallbacks += "release"
            isDebuggable = false
            // Measurement-only install: the release key when the machine has it, else the debug key.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // Profile generation only (-Ppuzzlebox.baselineProfileGeneration, see benchmark/README.md):
            // an unminified build records the sources' own class and method names. A minified one
            // records R8's renamed, merged and inlined output, which no release build matches.
            if (providers.gradleProperty("puzzlebox.baselineProfileGeneration").orNull == "true") {
                isMinifyEnabled = false
                isShrinkResources = false
            }
        }
    }

    // The benchmark build is release-like: it ships release's game modules, flags and update
    // check, so a measured number is the number a release user gets. (The source set exists once
    // the build type above is declared.)
    sourceSets.getByName("benchmark").kotlin.directories.add("src/release/kotlin")

    testOptions {
        // The Robolectric screenshot and e2e suites need heap headroom.
        unitTests.all { test ->
            test.maxHeapSize = "2g"
            // One graphics mode for every class keeps one Robolectric sandbox per sdk, so the
            // native runtime (and its fonts copy through a JVM-global zip FileSystem) loads
            // once per JVM. Mixed LEGACY/NATIVE sandboxes collided there under load
            // (FileSystemAlreadyExistsException, then UnsatisfiedLinkError; robolectric#10116).
            test.systemProperty("robolectric.graphicsMode", "NATIVE")
        }
    }
}

// AGP host-tests only the debug build type by default; ReleaseGameModulesTest needs the
// release source set to prove debug-only games stay out of the release graph (ADR-0015).
androidComponents {
    beforeVariants(selector().withBuildType("release")) { variant ->
        variant.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
    // AGP creates a Compose Preview task for every build type and refuses one without host tests,
    // which breaks `./gradlew :app:tasks --all`. The benchmark variant gets the host-test variant
    // for that and nothing more: it has no tests, and its test task is switched off below.
    beforeVariants(selector().withBuildType("benchmark")) { variant ->
        variant.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
    onVariants(selector().withBuildType("release")) { variant ->
        tasks.register<CheckBaselineProfile>("checkReleaseBaselineProfile") {
            group = "verification"
            description = "Fails when the committed Baseline Profile is missing or has no app rule, or the release APK has no baseline.prof."
            apkDirectory.set(variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.APK))
            profileSource.from(layout.projectDirectory.file("src/main/baseline-prof.txt"))
        }
    }
}

// The release APK must ship our app/src/main/baseline-prof.txt as assets/dexopt/baseline.prof. The APK
// alone proves nothing: AGP also merges the profiles that Compose and other libraries bundle, so
// dropping ours still leaves a baseline.prof behind. The check therefore needs both the committed
// source (with rules for our own package) and a profile in the APK. A missing profile otherwise
// only shows up as slower first launches. It depends on the APK, so this also builds it:
// ./gradlew :app:checkReleaseBaselineProfile
abstract class CheckBaselineProfile : DefaultTask() {
    @get:InputDirectory
    abstract val apkDirectory: DirectoryProperty

    @get:InputFiles
    abstract val profileSource: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val source = profileSource.singleFile
        check(source.isFile) { "Baseline Profile source ${source.name} is missing; regenerate it (benchmark/README.md)." }
        check(source.useLines { lines -> lines.any { "com/ivandsky/puzzlebox" in it } }) {
            "${source.name} has no rule for com.ivandsky.puzzlebox; regenerate it (benchmark/README.md)."
        }
        val apks = apkDirectory.get().asFile.walkTopDown().filter { it.extension == "apk" }.toList()
        check(apks.isNotEmpty()) { "No release APK under ${apkDirectory.get().asFile}; run :app:assembleRelease." }
        apks.forEach { apk ->
            ZipFile(apk).use { zip ->
                val entry = zip.getEntry("assets/dexopt/baseline.prof")
                check(entry != null && entry.size > 0) { "${apk.name} has no assets/dexopt/baseline.prof." }
            }
        }
    }
}

tasks.withType<Test>().matching { it.name == "testBenchmarkUnitTest" }.configureEach { enabled = false }

// The release host-test task exists for the src/testRelease tests alone: the src/test suite needs
// debug-only dependencies (ui-test-manifest) and runs under testDebugUnitTest.
tasks.withType<Test>().matching { it.name == "testReleaseUnitTest" }.configureEach {
    filter.includeTestsMatching("com.ivandsky.puzzlebox.app.ReleaseGameModulesTest")
    filter.includeTestsMatching("com.ivandsky.puzzlebox.app.ReleaseUpdateChecksTest")
    filter.includeTestsMatching("com.ivandsky.puzzlebox.app.ReleaseFlagsBindingTest")
    filter.includeTestsMatching("com.ivandsky.puzzlebox.app.ReleaseShareLinksTest")
}

// The e2e tier (ADR-0035): the classes under com.ivandsky.puzzlebox.app.e2e run in e2eTest, not in
// testDebugUnitTest, so `test` (the merge gate) skips them. The merge lane adds e2eTest to a batch's
// suite when the batch touches :app, :core:navigation, a :feature:*:api module or the shared build
// setup (PROFILE `e2e:`), and main's CI runs it after every merge. It reuses the debug unit-test
// classes, classpath, inputs and test JVM settings.
val e2eClasses = "com/ivandsky/puzzlebox/app/e2e/**"
tasks.withType<Test>().matching { it.name == "testDebugUnitTest" }.configureEach { exclude(e2eClasses) }
tasks.register<Test>("e2eTest") {
    group = "verification"
    description = "Runs :app's e2e tests (com.ivandsky.puzzlebox.app.e2e) on the debug unit-test classpath."
    val unitTest = tasks.named<Test>("testDebugUnitTest").get()
    testClassesDirs = unitTest.testClassesDirs
    classpath = unitTest.classpath
    // AGP's test config (test_config.properties on the classpath) holds only paths: the resource APK,
    // merged manifest and assets it names are inputs of testDebugUnitTest, so a resource- or
    // manifest-only change must rerun e2eTest too.
    inputs.files(unitTest.inputs.files).withPropertyName("debugUnitTestInputs")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    jvmArgs(unitTest.jvmArgs.orEmpty())
    jvmArgumentProviders.addAll(unitTest.jvmArgumentProviders)
    systemProperties(unitTest.systemProperties)
    maxHeapSize = unitTest.maxHeapSize
    // The warm-up runs in this JVM too: the e2e classes are the ones that reach the native runtime.
    include(e2eClasses, "com/ivandsky/puzzlebox/app/NativeGraphicsWarmUpTest*")
    // Never beside :app's other tests, nor (root build file) any other module's: the e2e classes
    // time out when starved of CPU.
    mustRunAfter(tasks.withType<Test>().matching { it.name != name })
}

dependencies {
    implementation(projects.backend.firebase)
    implementation(projects.core.auth)
    implementation(projects.core.common)
    implementation(projects.core.designsystem)
    implementation(projects.core.data)
    // domainModule's use cases (Home, History and Profile observe through them).
    implementation(projects.core.domain)
    // The records contract (CompletionRepository) speaks core:game types (CompletionRecord).
    implementation(projects.core.game)
    implementation(projects.core.gameUi)
    implementation(projects.core.model)
    // PlayerAvatar in the shell chrome. FullReplayE2ETest finds the replay player by its
    // ReplayTags and ReplayCopy.
    implementation(projects.core.resultUi)
    implementation(projects.games.zip)
    implementation(projects.games.zipUi)
    implementation(projects.games.queens)
    implementation(projects.games.queensUi)
    implementation(projects.games.tango)
    implementation(projects.games.tangoUi)
    implementation(projects.games.sudoku)
    implementation(projects.games.sudokuUi)
    implementation(projects.games.strands)
    implementation(projects.games.strandsUi)
    implementation(projects.core.navigation)
    // The shell composes every feature's entries and registers every feature's keys.
    implementation(projects.feature.home.api)
    implementation(projects.feature.home.impl)
    implementation(projects.feature.play.api)
    implementation(projects.feature.play.impl)
    implementation(projects.feature.create.api)
    implementation(projects.feature.create.impl)
    implementation(projects.feature.history.api)
    implementation(projects.feature.history.impl)
    implementation(projects.feature.profile.api)
    implementation(projects.feature.profile.impl)
    implementation(projects.feature.compete.api)
    implementation(projects.feature.compete.impl)
    implementation(projects.feature.insights.api)
    implementation(projects.feature.insights.impl)
    // The Train tab's pane and its Koin module; the Games tab hosts the pane through a slot the app builds.
    implementation(projects.feature.train.impl)

    implementation(libs.androidx.activity.compose)
    // Ticket 08: the system splash hold (installSplashScreen) that MainActivity keeps on screen.
    implementation(libs.androidx.core.splashscreen)
    // Installs the committed Baseline Profile (assets/dexopt/baseline.prof) at first launch.
    implementation(libs.androidx.profileinstaller)
    // The home-screen widget (Glance, stable). Pulls WorkManager in transitively; the app calls it nowhere.
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.compose.material3.windowsizeclass)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    // Ticket design-previews-08: the debug-only custom Showkase browser compiles
    // against Showkase models; the debug source set never enters release builds.
    debugImplementation(libs.showkase)
    // Robolectric's resources mode reads the app's (binary) debug manifest, and only
    // app-classpath manifest entries land in it, so testImplementation alone would leave
    // createComposeRule's ComponentActivity unresolvable. Debug APK only.
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // DiGraphTest asserts the Room database resolves from the composed graph.
    testImplementation(projects.core.database)
    // CloudSyncWorld: a device's own sync-state file, so two devices on one cloud share no bookkeeping.
    testImplementation(projects.core.datastore)
    testImplementation(projects.core.testing)
    testImplementation(libs.koin.test)
    testImplementation(libs.koin.test.junit4)
    // LinkedInArchiveE2ETest: the production LinkedIn transport (linkedInFeedTransport, which
    // takes the app's Json) over a local HTTP server that answers as LinkedIn does (the
    // handshake, the cooldown).
    testImplementation(projects.core.network)
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.okhttp.mockwebserver)

    // Device tests: the real MainActivity over the shared fakes graph.
    androidTestImplementation(projects.core.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}
