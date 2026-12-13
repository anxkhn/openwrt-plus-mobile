package com.tutpro.baresip.router.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WifiQrParserTest {

    @Test
    fun parsesStandardAndroidWifiShareQr() {
        val parsed = WifiQrParser.parseWifiPayload("WIFI:T:WPA;S:Airtel_Home_5G;P:MyRouterPass123;;")
        assertNotNull(parsed)
        assertEquals("Airtel_Home_5G", parsed!!.ssid)
        assertEquals("MyRouterPass123", parsed.password)
        assertEquals("WPA", parsed.securityType)
    }

    @Test
    fun unescapesSpecialCharactersInPasswordAndSsid() {
        val parsed = WifiQrParser.parseWifiPayload("""WIFI:S:Airtel\:5G;T:SAE;P:P@ss\;word\\123;H:false;;""")
        assertNotNull(parsed)
        assertEquals("Airtel:5G", parsed!!.ssid)
        assertEquals("""P@ss;word\123""", parsed.password)
        assertEquals("SAE", parsed.securityType)
    }

    @Test
    fun rejectsNonWifiOrPasswordlessQr() {
        assertNull(WifiQrParser.parseWifiPayload("https://example.com"))
        assertNull(WifiQrParser.parseWifiPayload("WIFI:T:nopass;S:GuestWifi;;"))
    }
}
