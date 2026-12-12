package com.wangzan101.mika.chat.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerNavTest {
    private val keys = listOf("saved", "plans", "files", "browser", "mini", "calls", "memory", "teach")

    @Test
    fun firstOpenUsesDefaultOrder() {
        assertEquals(DefaultNavOrder, normalizeNavOrder(null, keys))
    }

    /** 存下的顺序里不认识的功能丢掉;后来新加的功能接在最后,也就是收在「全部功能」里。 */
    @Test
    fun savedOrderDropsUnknownAndAppendsNew() {
        val saved = listOf("calls", "gone", NAV_DIVIDER, "saved")
        assertEquals(
            listOf("calls", NAV_DIVIDER, "saved", "plans", "files", "browser", "mini", "memory", "teach"),
            normalizeNavOrder(saved, keys),
        )
    }

    /** 拖动:挪到哪一位就在哪一位,越过分界线就是放进或拿出侧栏。 */
    @Test
    fun movingAcrossDividerPinsAndUnpins() {
        val order = DefaultNavOrder
        val pinned = moveNav(order, "calls", 1)
        assertEquals(listOf("saved", "calls", "plans", "files", NAV_DIVIDER, "browser", "mini", "memory", "teach"), pinned)
        val unpinned = moveNav(order, "saved", order.size - 1)
        assertEquals(listOf("plans", "files", NAV_DIVIDER, "browser", "mini", "calls", "memory", "teach", "saved"), unpinned)
    }

    /** 无障碍:放到侧栏是侧栏里最后一个,移走是全部功能里第一个。 */
    @Test
    fun pinAndUnpinLandNextToDivider() {
        assertEquals(listOf("saved", "plans", "files", "teach", NAV_DIVIDER, "browser", "mini", "calls", "memory"), pinNav(DefaultNavOrder, "teach"))
        assertEquals(listOf("plans", "files", NAV_DIVIDER, "saved", "browser", "mini", "calls", "memory", "teach"), unpinNav(DefaultNavOrder, "saved"))
    }
}
