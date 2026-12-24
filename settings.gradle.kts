pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
    // CodeQL 2.27.7 cannot extract Kotlin 2.5 yet. Only its manual analysis build opts in.
    val codeqlBuild = providers.gradleProperty("codeqlBuild").orNull == "true"
    resolutionStrategy.eachPlugin {
        if (codeqlBuild && requested.id.id in setOf("org.jetbrains.kotlin.android", "org.jetbrains.kotlin.plugin.compose")) {
            useVersion("2.4.21")
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "MyFirstFitnessProgram"
include(":app")
