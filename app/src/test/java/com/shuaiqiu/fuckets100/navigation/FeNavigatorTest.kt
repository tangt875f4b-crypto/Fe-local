package com.shuaiqiu.fuckets100.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class FeNavigatorTest {
    @Test
    fun popUntilKeepsRootMain() {
        val navigator = FeNavigator(FeRoute.Main)
        navigator.push(FeRoute.Activation)
        navigator.push(FeRoute.Donate)

        navigator.popUntil { it is FeRoute.Main }

        assertEquals(FeRoute.Main, navigator.current())
    }

    @Test
    fun accountSubpageBackReturnsToAccount() {
        val navigator = FeNavigator(FeRoute.Main)
        navigator.push(FeRoute.Account)
        navigator.push(FeRoute.AccountDevices)

        navigator.pop()

        assertEquals(FeRoute.Account, navigator.current())
    }

    @Test
    fun accountFormsBackReturnToAccount() {
        listOf(
            FeRoute.AccountBindings(false),
            FeRoute.AccountBindings(true),
            FeRoute.AccountChangePassword,
            FeRoute.AccountSessions,
        ).forEach { route ->
            val navigator = FeNavigator(FeRoute.Main)
            navigator.push(FeRoute.Account)
            navigator.push(route)
            navigator.pop()
            assertEquals(FeRoute.Account, navigator.current())
        }
    }

    @Test
    fun passwordChangeNavigationCanReturnToRoot() {
        val navigator = FeNavigator(FeRoute.Main)
        navigator.push(FeRoute.Account)
        navigator.push(FeRoute.AccountChangePassword)
        navigator.popUntil { it is FeRoute.Main }
        assertEquals(FeRoute.Main, navigator.current())
    }

    @Test
    fun legalBackReturnsToAbout() {
        val navigator = FeNavigator(FeRoute.Main)
        navigator.push(FeRoute.About)
        navigator.push(FeRoute.Legal)

        navigator.pop()

        assertEquals(FeRoute.About, navigator.current())
    }

    @Test
    fun donateBackReturnsToAbout() {
        val navigator = FeNavigator(FeRoute.Main)
        navigator.push(FeRoute.About)
        navigator.push(FeRoute.Donate)

        navigator.pop()

        assertEquals(FeRoute.About, navigator.current())
    }

}
