pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "wmusic"
include(":app")

gradle.buildFinished {
    var c: Throwable? = failure
    while (c != null) { println("error: " + c.javaClass.simpleName + ": " + c.message); c = c.cause }
}
gradle.beforeProject {
    logging.addStandardOutputListener { msg ->
        if (msg.contains("e: file") || msg.contains("Unresolved") || msg.contains("error:")) println("error: " + msg.trim())
    }
    logging.addStandardErrorListener { msg ->
        if (msg.contains("e: file")) println("error: " + msg.trim())
    }
}
try {
    val internal = gradle as org.gradle.api.internal.GradleInternal
    val loggingManager = internal.services.get(org.gradle.internal.logging.LoggingManagerInternal::class.java)
    loggingManager.addOutputEventListener { event ->
        val msg = event.toString()
        if (msg.contains("e: file")) println("error: CAPTURE " + msg.take(500))
    }
} catch (e: Exception) { println("error: listener setup " + e.message) }
