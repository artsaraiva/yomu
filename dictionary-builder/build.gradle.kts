// Turns a jmdict-simplified release into the SQLite database :learning bundles as an asset. It runs at build
// time only, through a JavaExec task in :learning, so none of it ships in the app.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

dependencies {
    implementation(project(":core"))
    implementation("com.google.code.gson:gson:2.15.0")
    implementation("org.xerial:sqlite-jdbc:3.55.0.0")
    testImplementation("junit:junit:4.13.2")
}
