package com.fanjv.netproxy.feature.logs.data

import com.fanjv.netproxy.feature.routing.model.RuleField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionFormattersTest {

    @Test
    fun classifyRoute_identifiesNodeDirectBlockAndDefault() {
        val node = ConnectionFormatters.classifyRoute(listOf("yihao-y1rmcb88", "Proxy"), "rule_set=geosite/google")
        assertEquals(ConnectionRouteKind.NODE, node.kind)
        assertFalse(node.isDefaultRule)
        assertEquals("yihao-y1rmcb88", node.nodeName)
        assertEquals("Proxy → yihao-y1rmcb88", node.chainDisplay)

        val defaultNode = ConnectionFormatters.classifyRoute(listOf("hk-01", "Auto", "Proxy"), "final")
        assertEquals(ConnectionRouteKind.NODE, defaultNode.kind)
        assertTrue(defaultNode.isDefaultRule)
        assertEquals("hk-01", defaultNode.nodeName)
        assertEquals("Proxy → Auto → hk-01", defaultNode.chainDisplay)

        val direct = ConnectionFormatters.classifyRoute(listOf("direct"), "")
        assertEquals(ConnectionRouteKind.DIRECT, direct.kind)
        assertTrue(direct.isDefaultRule)
        assertEquals("", direct.nodeName)

        val block = ConnectionFormatters.classifyRoute(listOf("block"), "rule_set=block")
        assertEquals(ConnectionRouteKind.BLOCK, block.kind)
        assertFalse(block.isDefaultRule)
    }

    @Test
    fun extractDomainSuffix_handlesStandardAndTwoPartTlds() {
        assertEquals("google.com", ConnectionFormatters.extractDomainSuffix("www.google.com"))
        assertEquals("example.com.cn", ConnectionFormatters.extractDomainSuffix("api.v2.example.com.cn"))
        assertEquals(null, ConnectionFormatters.extractDomainSuffix("142.250.190.78"))
    }

    @Test
    fun buildQuickRuleOptions_buildsDomainPackageAndIpOptions() {
        val item = NetworkConnectionItem(
            id = "c1",
            appLabel = "Chrome",
            packageName = "com.android.chrome",
            iconKey = "icon1",
            uid = 10234,
            host = "api.github.com",
            destinationIp = "140.82.121.6",
            destinationPort = "443",
            targetDisplay = "api.github.com:443",
            network = "TCP",
            inboundType = "TProxy",
            routeKind = ConnectionRouteKind.NODE,
            isDefaultRule = false,
            nodeName = "hk-01",
            chainDisplay = "Proxy → hk-01",
            ruleDisplay = "rule_set=geosite/github",
            uploadBytes = 1024,
            downloadBytes = 2048,
            uploadSpeedBps = 512,
            downloadSpeedBps = 4096,
            startTime = "2026-12-09T04:14:21Z",
        )
        val options = ConnectionFormatters.buildQuickRuleOptions(item)
        assertEquals(
            listOf(
                QuickRuleOption(RuleField.DomainSuffix, "github.com"),
                QuickRuleOption(RuleField.Domain, "api.github.com"),
                QuickRuleOption(RuleField.PackageName, "com.android.chrome"),
                QuickRuleOption(RuleField.IpCidr, "140.82.121.6/32"),
            ),
            options,
        )
    }

    @Test
    fun formatSpeed_formatsUnitsCorrectly() {
        assertEquals("0 B/s", ConnectionFormatters.formatSpeed(0L))
        assertEquals("512 B/s", ConnectionFormatters.formatSpeed(512L))
        assertEquals("2.0 KB/s", ConnectionFormatters.formatSpeed(2048L))
        assertEquals("1.50 MB/s", ConnectionFormatters.formatSpeed((1.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun extractPackageNameParsesSingBoxProcessPathSuffix() {
        assertEquals("com.tencent.mm", ConnectionFormatters.extractPackageName("com.tencent.mm (u0_a234)"))
        assertEquals("com.android.chrome", ConnectionFormatters.extractPackageName("com.android.chrome (10234)"))
        assertEquals("org.telegram.messenger", ConnectionFormatters.extractPackageName("org.telegram.messenger"))
        assertEquals("", ConnectionFormatters.extractPackageName("/data/adb/modules/netproxy/bin/netproxyctl (root)"))
        assertEquals(null, ConnectionFormatters.wellKnownUidLabel(-1))
        assertEquals("root", ConnectionFormatters.wellKnownUidLabel(0))
    }
}
