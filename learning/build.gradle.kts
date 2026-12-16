import com.android.build.api.variant.AndroidComponentsExtension

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

// The JMdict release the dictionary is built from (ADR-0028). Refresh it before each release: EDRDG asks that
// a bundled copy be kept up to date. A new release needs its SHA-256 here too, or the build fails.
val jmdictRelease = "3.6.2+20261208010459"
val jmdictSha256 = "7588faf8783b5b99f3b8da6c0e2a6219038e38369081c36a25c81b1a58bbfa32"
val jmdictUrl = "https://github.com/scriptin/jmdict-simplified/releases/download/" +
    "${jmdictRelease.replace("+", "%2B")}/jmdict-eng-$jmdictRelease.json.zip"

android {
    namespace = "com.yomu.learning"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
        buildConfigField("String", "JMDICT_RELEASE", "\"$jmdictRelease\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    api(project(":core"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // IPADIC tokenizer at a pinned master commit: the 0.9.0 jar fails to load its dictionary on Android.
    implementation("com.github.atilika.kuromoji:kuromoji-ipadic:e18ff911fd")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.5.0")
}

val dictionaryBuilder: Configuration by configurations.creating {
    isCanBeConsumed = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}
dependencies { dictionaryBuilder(project(":dictionary-builder")) }

/** Runs `:dictionary-builder` to turn [source], a jmdict-simplified release, into [fileName] in [outputDir]. */
abstract class BuildDictionary : JavaExec() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val source: RegularFileProperty
    @get:Input abstract val fileName: Property<String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    init {
        mainClass.set("com.yomu.dictionarybuilder.MainKt")
        argumentProviders.add { listOf("convert", source.get().asFile.path, outputDir.file(fileName).get().asFile.path) }
    }
}

// Kept in the build directory, so only a clean build fetches the release again.
val jmdictZip = layout.buildDirectory.file("jmdict/jmdict-eng-$jmdictRelease.json.zip")
val downloadJmdict by tasks.registering(JavaExec::class) {
    description = "Downloads the pinned JMdict release and checks its SHA-256."
    classpath = dictionaryBuilder
    mainClass.set("com.yomu.dictionarybuilder.MainKt")
    inputs.property("url", jmdictUrl)
    inputs.property("sha256", jmdictSha256)
    outputs.file(jmdictZip)
    args("download", jmdictUrl, jmdictSha256, jmdictZip.get().asFile.path)
}

val buildJmdict by tasks.registering(BuildDictionary::class) {
    description = "Builds the bundled JMdict database."
    classpath = dictionaryBuilder
    source.set(layout.file(downloadJmdict.map { jmdictZip.get().asFile }))
    fileName.set("jmdict.db")
}
extensions.getByType(AndroidComponentsExtension::class.java).onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(buildJmdict, BuildDictionary::outputDir)
}

// The tests read a database the same converter builds from a handful of real entries.
val buildJmdictFixture by tasks.registering(BuildDictionary::class) {
    classpath = dictionaryBuilder
    source.set(layout.projectDirectory.file("src/test/fixtures/jmdict-fixture.json"))
    fileName.set("jmdict-fixture.db")
    outputDir.set(layout.buildDirectory.dir("generated/jmdictFixture"))
}
tasks.withType<Test>().configureEach {
    val fixture = buildJmdictFixture.flatMap { it.outputDir.file("jmdict-fixture.db") }
    inputs.file(fixture).withPropertyName("jmdictFixture").withPathSensitivity(PathSensitivity.NONE)
    jvmArgumentProviders.add { listOf("-Djmdict.fixture=${fixture.get().asFile.absolutePath}") }
}

// Robolectric reads its SDK jars through Gradle, never downloading them at test time (#645).
apply(from = rootProject.file("gradle/robolectric.gradle.kts"))
