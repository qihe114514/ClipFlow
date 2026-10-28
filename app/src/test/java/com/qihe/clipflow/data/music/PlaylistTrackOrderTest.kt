package com.qihe.clipflow.data.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 歌单曲目按 trackIds 排序。
 *
 * 网易云的 playlist/detail 用 trackIds 表达完整顺序，而内联 tracks 可能因为
 * 下架曲目而少几条。少掉的那几条 `indexOf` 返回 -1，直接 sortedBy 会被顶到
 * 列表最前面——所以这个顺序必须由纯函数保证。
 */
class PlaylistTrackOrderTest {

    private fun track(id: Long) = MusicTrack(id = id, name = "t$id", artists = "a")

    @Test
    fun ordersByTrackIds() {
        val tracks = listOf(track(3), track(1), track(2))

        val sorted = sortByTrackIds(tracks, listOf(1, 2, 3))

        assertEquals(listOf(1L, 2L, 3L), sorted.map { it.id })
    }

    @Test
    fun tracksMissingFromTrackIdsGoLast() {
        // 3 不在 trackIds 里：它必须排到末尾，而不是被 -1 顶到最前。
        val tracks = listOf(track(3), track(2), track(1))

        val sorted = sortByTrackIds(tracks, listOf(1, 2))

        assertEquals(listOf(1L, 2L, 3L), sorted.map { it.id })
    }

    @Test
    fun emptyTrackIdsKeepsOriginalOrder() {
        val tracks = listOf(track(3), track(1), track(2))

        assertEquals(
            listOf(3L, 1L, 2L),
            sortByTrackIds(tracks, emptyList()).map { it.id },
        )
    }

    @Test
    fun tracksNotInListAreDroppedByCallerNotHere() {
        // 本函数只排序不裁剪：trackIds 里没出现的曲目仍然保留。
        val sorted = sortByTrackIds(listOf(track(9)), listOf(1, 2))

        assertEquals(1, sorted.size)
        assertEquals(9L, sorted.single().id)
    }

    @Test
    fun duplicateIdsKeepStableOrder() {
        val tracks = listOf(track(1), track(1), track(2))

        val sorted = sortByTrackIds(tracks, listOf(1, 2))

        assertEquals(3, sorted.size)
        assertTrue(sorted.take(2).all { it.id == 1L })
        assertEquals(2L, sorted.last().id)
    }
}
