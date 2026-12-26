package com.arrowescape.game.game

import org.json.JSONObject

object Levels {
    const val TUTORIAL_LEVELS = 10
    const val TOTAL = 500 // one block; clearing a block's last level shows the next one (the generator is unbounded)
    /** Levels shown: whole blocks of [TOTAL], enough to include [unlocked]. 500 until level 500 is cleared, then 1000, … */
    fun total(unlocked: Int) = ((unlocked - 1) / TOTAL + 1) * TOTAL

    /** Daily challenges are numbered [DAILY_BASE] + local day, so each day has its own seed. Never stored as stars. */
    const val DAILY_BASE = 1_000_000
    private const val DAILY_DIFFICULTY = 150 // a fixed, mid-game difficulty for everyone
    fun daily(day: Long) = DAILY_BASE + day.toInt()
    fun isDaily(n: Int) = n in DAILY_BASE until PICTURES_BASE

    /** Picture puzzles: small, easy boards shaped like a picture, numbered [PICTURES_BASE] + a random seed. Never stored. */
    const val PICTURES_BASE = 2_000_000
    private val PICTURES = DifficultyConfig(0, 10, 9, 0.75f, 2.5f, 0.10f, 3)
    fun pictures() = PICTURES_BASE + kotlin.random.Random.nextInt(1_000_000)
    fun isPictures(n: Int) = n >= PICTURES_BASE
    fun pictureShape(n: Int) = Shape.pictures[(n - PICTURES_BASE) % Shape.pictures.size]

    /** Tutorial levels come from assets/levels/N.json (read via [readAsset]); the rest are generated from the seed. */
    fun load(n: Int, readAsset: (String) -> String): Level = when {
        isDaily(n) -> Generator.generate(n, Difficulty.forLevel(DAILY_DIFFICULTY))
        isPictures(n) -> Generator.generate(n, PICTURES, pictureShape(n))
        n <= TUTORIAL_LEVELS -> parse(readAsset("levels/$n.json"))
        else -> Generator.generate(n)
    }

    /** Format: {"rows":R,"cols":C,"arrows":[{"dir":"UP","cells":[[r,c],...head first]}]} */
    fun parse(json: String): Level {
        val o = JSONObject(json)
        val arr = o.getJSONArray("arrows")
        val arrows = (0 until arr.length()).map { i ->
            val a = arr.getJSONObject(i)
            val cells = a.getJSONArray("cells")
            Arrow(
                cells = (0 until cells.length()).map { j -> cells.getJSONArray(j).let { Cell(it.getInt(0), it.getInt(1)) } },
                dir = Dir.valueOf(a.getString("dir")),
            )
        }
        return Level(o.getInt("rows"), o.getInt("cols"), arrows)
    }
}
