// Robolectric runs each test on an Android SDK jar (android-all-instrumented). Left alone, it
// downloads that jar from Maven Central at test time into ~/.m2, which no CI cache keeps, and one
// failed download fails every Robolectric test in the module (#645). Here Gradle resolves the jars
// instead, so its cache keeps them, and Robolectric reads them from a file listing their paths.
// With that file set, Robolectric never downloads: a test on an SDK missing below fails with
// "no artifacts found for org.robolectric:android-all-instrumented:<version>".
//
// One jar per SDK a test runs on: 28 is the default in robolectric.properties; 33 and 34 come from
// @Config(sdk = ...). The versions belong to the Robolectric release (its DefaultSdkProvider), so a
// Robolectric bump that changes them fails the same way, naming the version to put here.
val androidAllInstrumented = listOf(
    "9-robolectric-4913185-2-i7", // SDK 28
    "13-robolectric-9030017-i7", // SDK 33
    "14-robolectric-10818077-i7", // SDK 34
)

// One configuration per jar: in a shared one, Gradle would resolve the versions to the newest.
val sdkJars = androidAllInstrumented.associateWith { version ->
    configurations.detachedConfiguration(
        dependencies.create("org.robolectric:android-all-instrumented:$version"),
    ).apply { isTransitive = false }
}
val robolectricDeps = tasks.register<WriteProperties>("robolectricDeps") {
    destinationFile = layout.buildDirectory.file("robolectric/deps.properties")
    sdkJars.forEach { (version, jar) ->
        property(
            "org.robolectric:android-all-instrumented:$version",
            jar.incoming.files.elements.map { it.single().asFile.absolutePath },
        )
    }
}

tasks.withType<Test>().configureEach {
    val deps = robolectricDeps.flatMap { it.destinationFile }
    inputs.file(deps).withPropertyName("robolectricDeps").withPathSensitivity(PathSensitivity.NONE)
    jvmArgumentProviders.add(
        CommandLineArgumentProvider {
            listOf(
                "-Drobolectric-deps.properties=${deps.get().asFile.absolutePath}",
                // Ignored while the line above is set; if a later Robolectric stops reading that
                // file, this makes a missing jar fail instead of downloading.
                "-Drobolectric.offline=true",
            )
        },
    )
}
