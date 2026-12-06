import groovy.json.JsonSlurper
import javax.inject.Inject
import org.gradle.api.tasks.testing.Test
import org.gradle.process.ExecOperations

/** Shared by the Android test task and the small executable integration fixture. */
abstract class GoldenReviewCommands {
    @get:Inject abstract val execOperations: ExecOperations

    fun run(arguments: List<String>) {
        execOperations.exec { commandLine(arguments) }.assertNormalExitValue()
    }
}

val reviewCommands = objects.newInstance<GoldenReviewCommands>()
val reviewRepository = rootProject.layout.projectDirectory.asFile
val reviewScript = rootProject.file("scripts/ci/golden_review.py")
val reviewDirectory = layout.buildDirectory.dir("reports/goldens")
var reviewRunId: String? = null

val reportInstrumentationGoldens = tasks.register("reportInstrumentationGoldens") {
    group = "verification"
    description = "Collect golden diagnostics without changing the test outcome or reference images."
    doLast {
        val tests = tasks.named<Test>("testInstrumentationUnitTest").get()
        val outcome = when {
            reviewRunId == null && tests.state.failure != null -> "incomplete"
            reviewRunId == null -> "skipped"
            tests.state.failure != null -> "failed"
            tests.state.executed && !tests.state.skipped -> "passed"
            else -> "incomplete"
        }
        val arguments = mutableListOf(
            "python3", reviewScript.absolutePath, "report",
            "--repo-root", reviewRepository.absolutePath,
            "--reports", reviewDirectory.get().asFile.absolutePath,
            "--junit", tests.reports.junitXml.outputLocation.get().asFile.absolutePath,
            "--test-outcome", outcome,
        )
        reviewRunId?.let { arguments.addAll(listOf("--run-id", it)) }
        reviewCommands.run(arguments)
    }
}

tasks.withType<Test>().configureEach {
    if (name == "testInstrumentationUnitTest") {
        inputs.files(reviewScript, rootProject.file("scripts/ci/golden-review.gradle.kts"))
            .withPropertyName("goldenReviewTools")
            .withPathSensitivity(PathSensitivity.RELATIVE)
        finalizedBy(reportInstrumentationGoldens)
        doFirst {
            val directory = reviewDirectory.get().asFile
            reviewCommands.run(listOf(
                "python3", reviewScript.absolutePath, "begin",
                "--repo-root", reviewRepository.absolutePath,
                "--reports", directory.absolutePath,
            ))
            val run = JsonSlurper().parse(directory.resolve("review/run.json")) as Map<*, *>
            reviewRunId = run["run_id"] as? String
            require(!reviewRunId.isNullOrBlank()) { "Golden review run identity is missing" }
            systemProperty("golden.review.root", directory.absolutePath)
            systemProperty("golden.review.runId", reviewRunId!!)
        }
    }
}
