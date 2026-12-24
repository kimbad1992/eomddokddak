package com.liquidglass.timer.alarm.mission

import com.liquidglass.timer.alarm.MissionDifficulty
import kotlin.random.Random

data class MathProblem(
    val expression: String,
    val answer: Int
)

object MathMissionGenerator {

    fun problemCount(difficulty: MissionDifficulty): Int = when (difficulty) {
        MissionDifficulty.EASY -> 2
        MissionDifficulty.MEDIUM -> 3
        MissionDifficulty.HARD -> 3
    }

    fun generateSet(
        difficulty: MissionDifficulty,
        random: Random = Random.Default
    ): List<MathProblem> {
        val count = problemCount(difficulty)
        return List(count) { generateOne(difficulty, random) }
    }

    fun generateOne(
        difficulty: MissionDifficulty,
        random: Random = Random.Default
    ): MathProblem = when (difficulty) {
        MissionDifficulty.EASY -> {
            val a = random.nextInt(12, 55)
            val b = random.nextInt(11, 45)
            if (random.nextBoolean()) {
                MathProblem("$a + $b", a + b)
            } else {
                val hi = maxOf(a, b)
                val lo = minOf(a, b)
                MathProblem("$hi - $lo", hi - lo)
            }
        }
        MissionDifficulty.MEDIUM -> {
            if (random.nextBoolean()) {
                val a = random.nextInt(25, 89)
                val b = random.nextInt(18, 79)
                MathProblem("$a + $b", a + b)
            } else {
                val a = random.nextInt(6, 15)
                val b = random.nextInt(3, 10)
                MathProblem("$a × $b", a * b)
            }
        }
        MissionDifficulty.HARD -> {
            val a = random.nextInt(7, 16)
            val b = random.nextInt(4, 10)
            val c = random.nextInt(12, 48)
            val product = a * b
            if (random.nextBoolean() || product <= c) {
                MathProblem("$a × $b + $c", product + c)
            } else {
                MathProblem("$a × $b - $c", product - c)
            }
        }
    }
}

data class MemoryRound(
    val gridSize: Int,
    val targetIndices: Set<Int>
)

object MemoryMissionGenerator {

    fun roundCount(difficulty: MissionDifficulty): Int = when (difficulty) {
        MissionDifficulty.EASY -> 2
        MissionDifficulty.MEDIUM -> 2
        MissionDifficulty.HARD -> 3
    }

    fun gridSize(difficulty: MissionDifficulty): Int = when (difficulty) {
        MissionDifficulty.EASY, MissionDifficulty.MEDIUM -> 3
        MissionDifficulty.HARD -> 4
    }

    fun tileCount(difficulty: MissionDifficulty): Int = when (difficulty) {
        MissionDifficulty.EASY -> 4
        MissionDifficulty.MEDIUM -> 5
        MissionDifficulty.HARD -> 6
    }

    fun generateRound(
        difficulty: MissionDifficulty,
        random: Random = Random.Default
    ): MemoryRound {
        val size = gridSize(difficulty)
        val totalCells = size * size
        val picks = tileCount(difficulty).coerceAtMost(totalCells - 1)
        val chosen = (0 until totalCells).shuffled(random).take(picks).toSet()
        return MemoryRound(gridSize = size, targetIndices = chosen)
    }
}
