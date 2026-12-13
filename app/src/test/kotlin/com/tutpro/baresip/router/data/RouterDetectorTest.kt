package com.tutpro.baresip.router.data

import com.tutpro.baresip.router.domain.SupportedRouterModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouterDetectorTest {

    @Test
    fun detectsKnownZyxelAirtelOuis() {
        assertTrue(RouterDetector.isKnownAirtelZyxelOui("3c:f7:5d:a9:26:48"))
        assertTrue(RouterDetector.isKnownAirtelZyxelOui("50-67-F0-11-22-33"))
        assertFalse(RouterDetector.isKnownAirtelZyxelOui("AA:BB:CC:11:22:33"))
    }

    @Test
    fun extractsSupportedModelsFromLoginPageHtml() {
        val html = """<span id='WelcomeTo_Login'>Welcome to</span> AOT5222ZY <span id='ExplainText_Login'>configuration interface.</span>"""
        val model = ZyxelHttpClient.extractModelFromHtml(html)
        assertEquals("AOT5222ZY", model)
        assertEquals(SupportedRouterModel.AOT5222ZY, SupportedRouterModel.match(model!!))

        assertEquals(SupportedRouterModel.AOT5221ZY, SupportedRouterModel.match("PX5311-R0"))
        assertEquals(SupportedRouterModel.PMG5617_R20B, SupportedRouterModel.match("PMG5617-R20B"))
        assertNull(SupportedRouterModel.match("TP-LINK ARCHER C6"))
    }

    @Test
    fun encodesPasswordForZyxelLoginHash() {
        assertEquals("Pass%40123%21", ZyxelHttpClient.encodePasswordForZyxel("Pass@123!"))
        assertEquals("32-char md5", 32, ZyxelHttpClient.md5Hex("Pass%40123!:7a886500").length)
    }
}
