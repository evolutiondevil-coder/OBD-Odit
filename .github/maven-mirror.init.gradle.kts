// For the builds on GitHub only. Maven Central often refuses the shared runners with 429 "Too Many
// Requests", which fails the build before a single test has run. Google keeps an official copy of it:
// that one is asked first, and Maven Central itself only for what the copy does not have.
val mirror = "https://maven-central.storage-download.googleapis.com/maven2/"

fun RepositoryHandler.mirrorFirst() {
    val central = withType<MavenArtifactRepository>().filter { it.url.host == "repo.maven.apache.org" }
    if (central.isEmpty()) return
    central.forEach { it.setUrl(mirror) }
    maven {
        name = "MavenCentralItself"
        setUrl("https://repo1.maven.org/maven2/")
    }
}

settingsEvaluated {
    pluginManagement.repositories.mirrorFirst()
    dependencyResolutionManagement.repositories.mirrorFirst()
}

// Robolectric downloads its Android images by itself, outside Gradle.
allprojects {
    tasks.withType<Test>().configureEach { systemProperty("robolectric.dependency.repo.url", mirror) }
}
