package com.fadetechs.conviene.data

import kotlin.test.*

class MarketEndpointTest {
    @Test fun debugAllowsPrivatePcAndEmulatorAddresses() {
        for(host in listOf("localhost","127.0.0.1","10.0.2.2","192.168.1.4","172.16.0.5","172.31.255.1")) {
            assertEquals(host,marketEndpoint("http://$host:8080",true).host)
        }
    }
    @Test fun releaseRejectsHttpEvenOnPrivateNetworks() {
        for(host in listOf("localhost","192.168.1.4","10.0.2.2"))assertFailsWith<IllegalArgumentException>{marketEndpoint("http://$host:8080",false)}
        assertEquals("https",marketEndpoint("https://api.example.com",false).scheme)
    }
    @Test fun debugDoesNotAllowPublicHttpOrCredentialBearingUrls() {
        for(url in listOf("http://example.com","http://192.169.1.4","http://172.32.0.1","http://192.168.1.999","http://010.0.0.1","http://user:password@192.168.1.4","https://api.example.com?token=value","https://api.example.com#token","http://192.168.1.4:99999","")) {
            assertFailsWith<IllegalArgumentException>{marketEndpoint(url,true)}
        }
    }
}
