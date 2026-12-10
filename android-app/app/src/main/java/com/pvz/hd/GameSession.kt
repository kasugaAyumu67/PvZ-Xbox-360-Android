package com.pvz.hd

/**
 * True while a GameActivity exists in this process. The game keeps its save files open and its profile in memory,
 * so its saves must not be replaced while it runs: the importer checks this before it swaps the user folder.
 */
object GameSession {
    @Volatile var running = false
}
