plugins {
    base
}

tasks.register("checkNoWildcardImports") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Fails when Java sources contain wildcard imports."

    doLast {
        val violations = fileTree(rootDir) {
            include("**/src/**/*.java")
            exclude("**/build/**")
        }.files.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (Regex("""^\s*import\s+[^;]*\.\*;""").containsMatchIn(line)) {
                    "${file.relativeTo(rootDir)}:${index + 1}"
                } else {
                    null
                }
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException("Wildcard imports are not allowed:\n${violations.joinToString("\n")}")
        }
    }
}

tasks.named("check") {
    dependsOn("checkNoWildcardImports")
}
