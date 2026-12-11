pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

rootProject.name = "JSS BitChat"

include(
    ":app",
    ":core:protocol",
    ":core:mesh",
    ":core:bluetooth",
    ":core:database",
    ":core:domain",
    ":core:ui",
    ":feature:mesh",
    ":feature:chat",
    ":feature:announcements",
    ":feature:notes",
    ":feature:files"
)
