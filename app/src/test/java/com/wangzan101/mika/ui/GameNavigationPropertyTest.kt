package com.wangzan101.mika.ui

import com.wangzan101.mika.core.testing.Properties
import org.junit.Assert.*
import org.junit.Test

class GameNavigationPropertyTest {
    @Test fun gameWorkspaceOpensDirectlyAndReturnsToTheSameDrawerWithoutBreakingOtherRoutes() {
        Properties.check("game-drawer-navigation", cases = 500, generate = { it.nextInt(0, 30) }) { repeats ->
            val nav = NavStack()
            repeat(repeats) { nav.pushFromDrawer(Route.Games) }
            if (repeats > 0) {
                assertEquals(listOf(Route.Chat, Route.Games), nav.stack)
                assertTrue(nav.back()); assertEquals(Route.Chat, nav.current); assertTrue(nav.reopenDrawer)
                nav.drawerReopened(); assertFalse(nav.reopenDrawer)
            }
            for (route in Route.entries.filter { it != Route.Chat }) {
                nav.push(route); assertEquals(route, nav.current)
                assertTrue(nav.back()); assertEquals(Route.Chat, nav.current)
            }
        }
    }
}
