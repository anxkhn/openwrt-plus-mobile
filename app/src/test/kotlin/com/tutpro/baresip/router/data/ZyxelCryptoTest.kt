package com.tutpro.baresip.router.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ZyxelCryptoTest {

    @Test
    fun decryptsRealOpenSslAes256CbcMd5Vector() {
        val openSslBase64 =
            "U2FsdGVkX187x7XsK/Jn9uniR+axQ2Hv1zxPftqJDvuwhL9Dje2O54cSrgvfY0km" +
                "TmwwpXSc0LPrTwdakpHBEjM5PjR++ig4EUmlWc7se6JAe9JucyjgZ4F+PVY6WMT2" +
                "4Om4JPKUD+6isXqYJ/ApZjmEmWEpOhR6ERSUP5vqWQFP/hRqHs05PK9Cu8Ao3eKx" +
                "a4K9h62P9091dePcgMewDg=="
        val encrypted = Base64.getDecoder().decode(openSslBase64)
        assertTrue(ZyxelCrypto.isEncryptedConfig(encrypted))

        val xml = ZyxelCrypto.decryptConfig(encrypted)
        assertEquals(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?><InternetGatewayDevice><DeviceInfo><ModelName>AOT5222ZY</ModelName></DeviceInfo></InternetGatewayDevice>",
            xml
        )
    }

    @Test
    fun roundTripEncryptAndDecryptPreservesXml() {
        val originalXml = """<?xml version="1.0" encoding="UTF-8"?>
<InternetGatewayDevice>
  <X_5067F0_RemoteMGMT><Enable>1</Enable></X_5067F0_RemoteMGMT>
</InternetGatewayDevice>"""

        val encrypted = ZyxelCrypto.encryptConfig(originalXml)
        assertTrue(ZyxelCrypto.isEncryptedConfig(encrypted))
        assertEquals(originalXml, ZyxelCrypto.decryptConfig(encrypted))
    }

    @Test
    fun rejectsNonSaltedBytes() {
        assertFalse(ZyxelCrypto.isEncryptedConfig("not-encrypted".toByteArray()))
    }
}
