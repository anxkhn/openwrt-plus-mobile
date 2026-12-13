package com.tutpro.baresip.router.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZyxelXmlPatcherTest {

    private val sampleXml = """<?xml version="1.0" encoding="UTF-8"?>
<InternetGatewayDevice>
  <X_5067F0_Ext>
    <LoginPrivilegeMgmt>
      <i1>
        <UserName>admin</UserName>
        <UserLevel>1</UserLevel>
      </i1>
    </LoginPrivilegeMgmt>
  </X_5067F0_Ext>
  <X_5067F0_RemoteMGMT>
    <Enable>0</Enable>
    <SSH>
      <Interface>WAN</Interface>
      <Port>2222</Port>
    </SSH>
  </X_5067F0_RemoteMGMT>
  <Services>
    <VoiceService>
      <i1>
        <VoiceProfile>
          <i1>
            <SIP>
              <RegistrarServer>mu.ims.airtel.in</RegistrarServer>
              <OutboundProxy>10.5.109.197</OutboundProxy>
              <X_5067F0_StandbyOutboundProxy>10.5.109.213</X_5067F0_StandbyOutboundProxy>
            </SIP>
            <Line>
              <i1>
                <DirectoryNumber>+912240001234</DirectoryNumber>
                <SIP>
                  <AuthUserName>+912240001234@mu.ims.airtel.in</AuthUserName>
                  <AuthPassword>secretSipPass</AuthPassword>
                </SIP>
              </i1>
            </Line>
          </i1>
        </VoiceProfile>
      </i1>
    </VoiceService>
  </Services>
</InternetGatewayDevice>"""

    @Test
    fun patchesAdminUserLevelAndLanSshPort22() {
        val patched = ZyxelXmlPatcher.patchXmlForSsh(sampleXml, username = "admin", sshPort = 22)
        assertTrue(patched.contains("<UserLevel>0</UserLevel>"))
        assertTrue(patched.contains("<Enable>1</Enable>"))
        assertTrue(patched.contains("<Interface>LAN</Interface>"))
        assertTrue(patched.contains("<Port>22</Port>"))
    }

    @Test
    fun extractsAirtelVoipImsCredentialsAndSubnet() {
        val creds = ZyxelXmlPatcher.extractVoipCredentials(sampleXml, localSipPass = "MyLanPass")
        assertNotNull(creds)
        assertEquals("+912240001234", creds!!.phoneNumber)
        assertEquals("+912240001234@mu.ims.airtel.in", creds.authUserName)
        assertEquals("secretSipPass", creds.authPassword)
        assertEquals("mu.ims.airtel.in", creds.registrarServer)
        assertEquals("10.5.109.197", creds.outboundProxy)
        assertEquals("10.5.109.213", creds.standbyOutboundProxy)
        assertEquals("10.5.0.0/16", creds.imsSubnet)
        assertEquals("MyLanPass", creds.localSipPass)
        assertEquals(5068, creds.localSipPort)
    }
}
