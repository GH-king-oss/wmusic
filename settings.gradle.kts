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
