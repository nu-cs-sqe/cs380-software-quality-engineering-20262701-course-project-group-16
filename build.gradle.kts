import java.math.BigDecimal
import com.github.spotbugs.snom.Confidence
import com.github.spotbugs.snom.Effort
import com.github.spotbugs.snom.SpotBugsTask
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    id("java")
    id("application")
    checkstyle
    jacoco
    id("com.github.spotbugs") version "6.5.13"
    id("info.solidsoft.pitest") version "1.19.0"
}

group = "nu.csse.sqe"
version = "1.0"

repositories {
    mavenCentral()
}

dependencies {
    implementation("com.google.code.gson:gson:2.14.0")
    runtimeOnly("org.xerial:sqlite-jdbc:3.54.1.0")
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(11)
    }
}

tasks.compileJava {
    options.release = 11
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.test {
    useJUnitPlatform()
}

for (scope in listOf("unit", "integration")) {
    tasks.register<Test>("${scope}Test") {
        group = "verification"
        description = "Runs Java tests tagged $scope."
        testClassesDirs = sourceSets.test.get().output.classesDirs
        classpath = sourceSets.test.get().runtimeClasspath
        useJUnitPlatform { includeTags(scope) }
    }
}

application {
    mainClass.set("desktop.DesktopMain")
}

tasks.named<JavaExec>("run") {
    standardInput = System.`in`
}

// Cyclomatic coverage uses the course inventory. PIT also measures views, enums and the launcher.
val measuredClasses = listOf(
    "domain.model.Card",
    "domain.model.PlayerProfile",
    "domain.model.CompletedStatistics",
    "application.AuthenticatedProfile",
    "persistence.StatisticsProperties",
    "persistence.SqlSource",
    "desktop.DesktopAccounts",
    "desktop.DesktopBridge",
    "desktop.DesktopLobby",
    "desktop.DesktopRecovery",
    "desktop.DesktopRequest",
    "desktop.DesktopSnapshot",
    "desktop.DesktopTable",
    "domain.model.PasswordHash",
    "domain.model.StoredProfile",
    "security.Pbkdf2PasswordHasher",
    "application.ProfileService",
    "application.ProfileRepository",
    "persistence.FileProfileRepository",
    "persistence.SqliteProfileRepository",
    "persistence.SqliteChipLedger",
    "persistence.SqliteRecoveryLedger",
    "application.RecoveryQuestion",
    "application.RecoveryChallenge",
    "application.RecoveryService",
    "persistence.HandReceipt",
    "application.ChipHistoryEntry",
    "application.ProfileOverview",
    "domain.model.Deck",
    "domain.model.PokerHandEvaluator",
    "domain.model.Rank",
    "domain.model.RiverOutcomeEvaluator",
    "domain.model.ShowdownResolver",
    "domain.model.ShowdownResult",
    "application.GameInitializer",
    "application.InitialDeal",
    "application.HandStatistics",
    "application.MatchStatistics",
    "application.NextHand",
    "application.StatisticsView",
    "domain.model.PotSettlement",
    "domain.model.Settlement",
    "domain.model.PlayStats",
    "domain.model.HandTally",
    "domain.model.HandParticipation",
    "domain.model.BettingEngine",
    "domain.model.BettingDecision",
    "domain.model.ActionType",
    "domain.model.BettingRound",
    "domain.model.BettingHistory",
    "domain.model.BettingProgress",
    "domain.model.GameConfig",
    "domain.model.GameState",
    "domain.model.HandContext",
    "domain.model.BoardState",
    "domain.model.RoundState",
    "domain.model.GamePhase",
    "domain.model.Player",
    "domain.model.PlayerState",
    "domain.model.HandPositions",
    "domain.model.SeatOrder",
    "domain.model.ActionRequest",
    "domain.model.AcceptedAction",
    "domain.model.BettingResult",
    "domain.model.LegalActions",
    "domain.model.StatsContext",
    "domain.model.StatsAction",
    "domain.model.ResolvedAction",
    "application.SetupSession",
    "application.FundedTable",
    "application.SessionHand",
    "application.AuthenticatedSeats",
    "application.SettlementCycle",
    "application.HandPayment",
    "application.PrivateCardHandoff",
    "application.SetupView",
    "application.ReviewedHand",
    "application.ShowdownChoices",
    "application.ShowdownClaims",
    "application.ReviewCards",
    "application.HandHistory",
    "bot.EquityPot",
    "bot.EquityRequest",
    "bot.EquityEstimate",
    "bot.UniformDealSampler",
    "bot.MonteCarloEquityEstimator",
    "bot.learning.DecisionContext",
    "bot.learning.TendencyEstimate",
    "bot.learning.PublicDecision",
    "bot.learning.ActionPrediction",
    "bot.learning.OpponentBeliefs",
    "bot.learning.OpponentModel",
    "domain.model.GameSetup",
    "bot.policy.CallValue",
    "bot.policy.PolicyRequest",
    "bot.policy.ActionDistribution",
    "bot.policy.BotPolicy",
    "domain.model.PotLayout",
    "application.BotTurn",
    "application.BotTable",
    "application.BotTurnCapture",
    "application.BotCallProjection",
    "application.BotComputer",
    "application.BotRiverDecision",
    "application.BotWorker",
    "application.DecisionBudget",
    "application.BotController",
    "application.AccountTable",
    "application.TableBalances",
    "application.RecoveryClaim",
    "application.PreparedSettlement",
    "application.BuyInLimits", "application.FundingCapacity",
    "application.TableRoster",
    "application.TableFunds",
    "application.HandCompletion"
)
val measuredClassFiles = measuredClasses.flatMap {
    val path = it.replace('.', '/')
    listOf("$path.class", "$path\$*.class")
}

jacoco {
    toolVersion = "0.8.15"
}

tasks.named<JacocoReport>("jacocoTestReport") {
    dependsOn(tasks.test)
    classDirectories.setFrom(sourceSets.main.get().output.classesDirs.asFileTree.matching {
        include(measuredClassFiles)
        exclude("domain/model/ShowdownResult\$Status.class")
    })
    reports {
        html.required = true
        xml.required = true
        csv.required = false
    }
}

tasks.test {
    finalizedBy(tasks.jacocoTestReport)
}

checkstyle {
    // The 10.x release line runs on the Java 11 project toolchain.
    toolVersion = "10.26.1"
    maxWarnings = 0
}

tasks.withType<Checkstyle>().configureEach {
    reports {
        html.required = true
        xml.required = true
    }
}

// Initially enforce named rule constants in the shared table/configuration boundary.
val checkstyleSeatRules = tasks.register<Checkstyle>("checkstyleSeatRules") {
    configFile = file("config/checkstyle/checkstyle-seat-rules.xml")
    source(fileTree("src/main/java") {
        include("domain/model/HandPositions.java", "domain/model/GameConfig.java",
                "domain/model/SeatOrder.java", "domain/model/Player.java",
                "domain/model/PotSettlement.java")
    })
    classpath = files()
    reports {
        html.outputLocation.set(layout.buildDirectory.file("reports/checkstyle/seat-rules.html"))
        xml.outputLocation.set(layout.buildDirectory.file("reports/checkstyle/seat-rules.xml"))
    }
}

tasks.named<Checkstyle>("checkstyleTest") {
    configFile = file("config/checkstyle/checkstyle-test.xml")
}

spotbugs {
    toolVersion = "4.10.2"
    effort = Effort.MAX
    reportLevel = Confidence.LOW
    excludeFilter.set(file("config/spotbugs/exclude.xml"))
}

tasks.withType<SpotBugsTask>().configureEach {
    // Analyze Java 11 bytecode using the JDK that runs Gradle (17 locally, 25 in CI).
    launcher.set(javaToolchains.launcherFor {
        languageVersion = JavaLanguageVersion.of(JavaVersion.current().majorVersion)
    })
    reports.create("html") { required = true }
    reports.create("xml") { required = true }
}

pitest {
    pitestVersion.set("1.22.1")
    junit5PluginVersion.set("1.2.3")
    targetClasses.set(setOf(
        "application.*", "bot.*", "desktop.*", "domain.*", "persistence.*", "security.*"
    ))
    targetTests.set(setOf(
        "domain.model.*Test", "application.*Test", "integration.*Test",
        "persistence.*Test", "security.*Test", "desktop.*Test",
        "bot.*Test", "bot.learning.*Test", "bot.policy.*Test"
    ))
    threads.set(2)
    mutators.set(setOf("DEFAULTS"))
    outputFormats.set(setOf("HTML", "XML"))
    timestampedReports.set(false)
    exportLineCoverage.set(true)
    // A mutated loop can hang; allow baseline time * 2 plus 2 seconds per test.
    timeoutFactor.set(BigDecimal("2.0"))
    timeoutConstInMillis.set(2000)
}

tasks.check {
    dependsOn(tasks.jacocoTestReport, checkstyleSeatRules)
}
