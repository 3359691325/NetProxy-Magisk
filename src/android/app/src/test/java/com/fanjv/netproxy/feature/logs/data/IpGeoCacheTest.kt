package com.fanjv.netproxy.feature.logs.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IpGeoCacheTest {
    @Test fun classifiesLocalAndPrivateAddresses() {
        assertEquals("本机", IpGeoCache.classifyLocalIp("127.0.0.1"))
        assertEquals("本机", IpGeoCache.classifyLocalIp("::1"))
        assertEquals("局域网", IpGeoCache.classifyLocalIp("192.168.1.10"))
        assertEquals("局域网", IpGeoCache.classifyLocalIp("10.0.0.1"))
        assertEquals("局域网", IpGeoCache.classifyLocalIp("172.16.0.5"))
        assertEquals("运营商内网", IpGeoCache.classifyLocalIp("100.64.1.2"))
        assertEquals("局域网", IpGeoCache.classifyLocalIp("fc00::1"))
        assertNull(IpGeoCache.classifyLocalIp("8.8.8.8"))
    }

    @Test fun parsesBaiduLocationResponse() {
        val body = """{"status":"0","data":[{"location":"广东省深圳市 电信"}]}"""
        assertEquals("广东省深圳市 电信", IpGeoCache.parseBaiduLocation(body))
    }

    @Test fun parsesGeoJsonResponse() {
        val body = """{"country_code":"US","country":"United States","region":"California","city":"Mountain View"}"""
        assertEquals("美国 · California", IpGeoCache.parseGeoJsonLocation(body))

        val hkBody = """{"country_code":"HK","country":"Hong Kong","region":"Hong Kong"}"""
        assertEquals("中国香港", IpGeoCache.parseGeoJsonLocation(hkBody))

        val failBody = """{"success":false,"message":"invalid ip"}"""
        assertEquals("", IpGeoCache.parseGeoJsonLocation(failBody))
    }
}
