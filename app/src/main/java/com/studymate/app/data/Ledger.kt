package com.studymate.app.data

/** Each move is (from account, to account, amount). An empty id means outside your accounts. */
fun balance(id: String, moves: List<Triple<String, String, Long>>): Long =
    moves.sumOf { (from, to, amount) -> (if (to == id) amount else 0L) - (if (from == id) amount else 0L) }
