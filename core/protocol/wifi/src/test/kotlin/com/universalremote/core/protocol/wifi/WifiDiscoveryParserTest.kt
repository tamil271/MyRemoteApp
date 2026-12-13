package com.universalremote.core.protocol.wifi

import com.universalremote.core.model.CompatibilityStatus
import com.universalremote.core.model.ProtocolType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiDiscoveryParserTest {

    @Test
    fun `parseSsdpResponse identifies LG webOS TV`() {
        val raw = """
            HTTP/1.1 200 OK
            SERVER: Linux/4.0 UPnP/1.0 LGE WebOS TV/5.0
            ST: urn:lge-com:service:webos-second-screen:1
            LOCATION: http://192.168.1.42:1900/
        """.trimIndent()

        val result = WifiDiscoveryParser.parseSsdpResponse("192.168.1.42", raw)!!
        assertEquals("LG", result.manufacturer)
        assertEquals(ProtocolType.LG_WEBOS_SSAP, result.detectedProtocol)
        assertEquals(CompatibilityStatus.REQUIRES_PAIRING, result.compatibilityStatus)
    }

    @Test
    fun `mapMdnsService marks unknown service as UNSUPPORTED`() {
        val result = WifiDiscoveryParser.mapMdnsService(
            serviceName = "Printer",
            serviceType = "_ipp._tcp.",
            host = "192.168.1.99",
            port = 631
        )
        assertNull(result.detectedProtocol)
        assertEquals(CompatibilityStatus.UNSUPPORTED, result.compatibilityStatus)
    }
}
