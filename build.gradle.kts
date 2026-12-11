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
    dependsOn("checkPaymentBoundaries")
}

tasks.register("checkPaymentBoundaries") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Rejects provider, SQL and adapter dependencies in the payment contract/use cases."
    doLast {
        val forbidden = Regex("""\b(?:com\.stripe|java\.sql|javax\.sql|com\.sequel\.payments\.infrastructure|com\.sequel\.demo\.cash\.infrastructure)\.""")
        val sources = listOf(
            fileTree("payments/src/main/java/com/sequel/payments") {
                include("domain/**/*.java", "application/**/*.java")
            },
            fileTree("app/src/main/java/com/sequel/demo/cash") {
                include("domain/**/*.java", "application/**/*.java")
            }
        ).flatMap { it.files }
        val violations = sources.filter { file ->
            val text = file.readText()
            forbidden.containsMatchIn(text) ||
                (file.invariantSeparatorsPath.contains("/domain/") &&
                    Regex("""\borg\.springframework\.""").containsMatchIn(text))
        }
        if (violations.isNotEmpty()) {
            throw GradleException("Payment boundary violations: ${violations.joinToString { it.name }}")
        }
        val book = file("app/src/main/java/com/sequel/demo/cash/infrastructure/persistence/PostgresCashBook.java")
        if (Regex("""\b(?:CreditPayment|CashAllocations|demo_cash_debt|demo_cash_allocation)\b""")
                .containsMatchIn(book.readText())) {
            throw GradleException("The cash book must not depend on product credit allocation.")
        }
    }
}
