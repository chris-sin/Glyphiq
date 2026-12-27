package com.glyphiq.core.progress

import com.glyphiq.core.render.art

/**
 * What an app's small icon says, drawn LED by LED: [big] for the 25×25, [small] for the 13×13.
 * [SignReader] tells which one an icon is. A sharp turn is shown as the plain one.
 */
enum class Sign(big: String, small: String) {
    STRAIGHT(
        """
        ....#....
        ...###...
        ..#####..
        .#######.
        ...###...
        ...###...
        ...###...
        ...###...
        """,
        """
        ..#..
        .###.
        #####
        ..#..
        ..#..
        """,
    ),
    LEFT(
        """
        ...#.....
        ..##.....
        .#######.
        #########
        .########
        ..##..###
        ...#..###
        ......###
        """,
        """
        ..#...
        .##...
        ######
        .##..#
        ..#..#
        """,
    ),
    SLIGHT_LEFT(
        """
        #####...
        ####....
        #####...
        ##.###..
        #...###.
        .....###
        .....###
        .....###
        """,
        """
        ####.
        ###..
        ##.#.
        #...#
        ....#
        """,
    ),
    U_TURN_LEFT(
        """
        ...#####.
        ..#######
        ..##...##
        ..##...##
        ######.##
        .####..##
        ..##...##
        .......##
        """,
        """
        ..#####
        ..#...#
        #####.#
        .###..#
        ..#...#
        """,
    ),
    PIN(
        """
        ..#####..
        .#######.
        ###...###
        ###...###
        .#######.
        ..#####..
        ...###...
        ....#....
        """,
        """
        .###.
        ##.##
        #####
        .###.
        ..#..
        """,
    ),
    DOWNLOAD(
        """
        ...###...
        ...###...
        ...###...
        .#######.
        ..#####..
        ...###...
        ....#....
        .........
        #########
        """,
        """
        ..###..
        ..###..
        #######
        .#####.
        ..###..
        ...#...
        .......
        #######
        """,
    );

    internal val big: List<String> = art(big)
    internal val small: List<String> = art(small)

    /** The arrow has a left and a right. */
    internal val turns get() = this == LEFT || this == SLIGHT_LEFT || this == U_TURN_LEFT
}

/** [sign], to the right with [mirrored]. */
data class Shown(val sign: Sign, val mirrored: Boolean = false) {
    internal fun rows(small: Boolean): List<String> = (if (small) sign.small else sign.big).let { rows -> if (mirrored) rows.map { it.reversed() } else rows }
}
