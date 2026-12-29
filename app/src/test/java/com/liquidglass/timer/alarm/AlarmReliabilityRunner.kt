package com.liquidglass.timer.alarm

import org.junit.runner.JUnitCore
import org.junit.runner.Request
import kotlin.system.exitProcess

/**
 * Deterministic JVM harness for :app:alarmReliabilityCheck.
 * Runs explicit production-policy test classes and fails on missing classes, zero tests,
 * ignored/skipped tests or any failure. Using a plain JavaExec runner keeps the mandatory
 * gate independent from Gradle/Android unit-test CLI --tests filters.
 */
object AlarmReliabilityRunner {
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) {
            System.err.println("alarmReliabilityCheck: no required test classes configured")
            exitProcess(2)
        }
        var totalRun = 0
        var totalFailures = 0
        var totalIgnored = 0
        var totalAssumptionFailures = 0
        var gateFailed = false

        for (className in args) {
            val clazz = try {
                Class.forName(className)
            } catch (t: Throwable) {
                System.err.println("alarmReliabilityCheck: missing required test class $className: ${t.message}")
                totalFailures += 1
                gateFailed = true
                continue
            }
            val result = try {
                JUnitCore().run(Request.aClass(clazz))
            } catch (t: Throwable) {
                System.err.println("alarmReliabilityCheck: failed to run $className: ${t.message}")
                totalFailures += 1
                gateFailed = true
                continue
            }
            totalRun += result.runCount
            totalFailures += result.failureCount
            totalIgnored += result.ignoreCount
            totalAssumptionFailures += result.assumptionFailureCount
            for (failure in result.failures) {
                System.err.println("alarmReliabilityCheck FAILED: ${failure.testHeader}")
                System.err.println(failure.trace)
            }
            println(
                "alarmReliabilityCheck: ${clazz.simpleName} " +
                    "run=${result.runCount} failed=${result.failureCount} ignored=${result.ignoreCount} " +
                    "assumptionFailed=${result.assumptionFailureCount}"
            )
            if (result.runCount <= 0) {
                System.err.println("alarmReliabilityCheck: ${clazz.simpleName} executed zero tests")
                gateFailed = true
            }
            if (result.ignoreCount > 0) {
                System.err.println("alarmReliabilityCheck: ${clazz.simpleName} has skipped/ignored tests")
                gateFailed = true
            }
            if (result.assumptionFailureCount > 0) {
                System.err.println("alarmReliabilityCheck: ${clazz.simpleName} has assumption-failed tests")
                gateFailed = true
            }
            if (result.failureCount > 0 || !result.wasSuccessful()) {
                gateFailed = true
            }
        }

        println(
            "alarmReliabilityCheck: total run=$totalRun failed=$totalFailures " +
                "ignored=$totalIgnored assumptionFailed=$totalAssumptionFailures classes=${args.size}"
        )
        if (totalRun <= 0 || totalFailures > 0 || totalIgnored > 0 ||
            totalAssumptionFailures > 0 || gateFailed
        ) {
            exitProcess(1)
        }
    }
}
