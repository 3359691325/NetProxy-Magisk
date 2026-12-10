package com.fanjv.netproxy.feature.logs.presentation

import com.fanjv.netproxy.core.api.*

import com.fanjv.netproxy.feature.logs.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogsViewModelTest {
    @get:Rule val folder = TemporaryFolder()

    private fun output(content: String) = apiSuccess("""{"content":"$content"}""")

    @Test fun readFailureIsNotEmptyAndDoesNotAffectAnotherLogType() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val client = ModuleApiClient(transport = TestApiTransport { args ->
                if (args.query["kind"] == "service") error("read failed") else output("")
            })
            val vm = LogsViewModel(LogRepository(client, folder.root), scope)
            vm.refresh(LogType.SERVICE)
            vm.refresh(LogType.KERNEL)
            scope.coroutineContext.job.children.toList().joinAll()
            assertFalse(vm.state.value.service.loading)
            assertTrue(vm.state.value.service.error.isNotEmpty())
            assertTrue(vm.state.value.kernel.entries.isEmpty())
            assertFalse(vm.state.value.kernel.loading)
            assertEquals("", vm.state.value.kernel.error)
        } finally { scope.cancel() }
    }

    @Test fun refreshFailurePreservesLoadedLogsAndCanRecover() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        var fail = false
        try {
            val client = ModuleApiClient(transport = TestApiTransport { _ ->
                if (fail) error("read failed") else output("retained")
            })
            val vm = LogsViewModel(LogRepository(client, folder.root), scope)
            vm.refresh(LogType.KERNEL)
            scope.coroutineContext.job.children.toList().joinAll()
            fail = true
            vm.refresh(LogType.KERNEL)
            scope.coroutineContext.job.children.toList().joinAll()
            assertEquals("retained", vm.state.value.kernel.entries.single().rawLine)
            assertTrue(vm.state.value.kernel.error.isNotEmpty())
            fail = false
            vm.refresh(LogType.KERNEL)
            scope.coroutineContext.job.children.toList().joinAll()
            assertEquals("", vm.state.value.kernel.error)
        } finally { scope.cancel() }
    }

    @Test fun clearFailureDoesNotBecomeAReadFailure() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val client = ModuleApiClient(transport = TestApiTransport { args ->
                if (args.method == "DELETE") error("cannot clear") else output("")
            })
            val vm = LogsViewModel(LogRepository(client, folder.root), scope)
            vm.refresh(LogType.KERNEL)
            scope.coroutineContext.job.children.toList().joinAll()
            val result = CompletableDeferred<Boolean>()
            vm.clear(LogType.KERNEL) { result.complete(it) }
            assertFalse(result.await())
            assertFalse(vm.state.value.kernel.loading)
            assertEquals("", vm.state.value.kernel.error)
            assertTrue(vm.state.value.kernel.entries.isEmpty())
        } finally { scope.cancel() }
    }

    @Test fun clearInvalidatesReadsStartedDuringTheWrite() = runBlocking {
        val clearStarted = CompletableDeferred<Unit>()
        val clearFinish = CompletableDeferred<Unit>()
        val readStarted = CompletableDeferred<Unit>()
        val readFinish = CompletableDeferred<Unit>()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val client = ModuleApiClient(transport = TestApiTransport { args ->
                if (args.method == "DELETE") {
                    clearStarted.complete(Unit); clearFinish.await()
                } else {
                    readStarted.complete(Unit)
                    withContext(NonCancellable) { readFinish.await() }
                }
                output("obsolete")
            })
            val vm = LogsViewModel(LogRepository(client, folder.root), scope)
            val done = CompletableDeferred<Boolean>()
            vm.clear(LogType.KERNEL) { done.complete(it) }
            clearStarted.await()
            vm.refresh(LogType.KERNEL)
            readStarted.await()
            clearFinish.complete(Unit)
            assertTrue(done.await())
            readFinish.complete(Unit)
            scope.coroutineContext.job.children.toList().joinAll()
            assertTrue(vm.state.value.kernel.entries.isEmpty())
            assertEquals("", vm.state.value.kernel.error)
        } finally { scope.cancel() }
    }

    @Test fun onlyTheLatestRefreshPublishes() = runBlocking {
        val firstStarted = CompletableDeferred<Unit>()
        val firstFinish = CompletableDeferred<Unit>()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        var calls = 0
        try {
            val client = ModuleApiClient(transport = TestApiTransport { _ ->
                if (++calls == 1) {
                    firstStarted.complete(Unit)
                    withContext(NonCancellable) { firstFinish.await() }
                    output("obsolete")
                } else output("latest")
            })
            val vm = LogsViewModel(LogRepository(client, folder.root), scope)
            vm.refresh(LogType.KERNEL)
            firstStarted.await()
            vm.refresh(LogType.KERNEL)
            withTimeout(2_000) {
                while (vm.state.value.kernel.entries.isEmpty()) yield()
            }
            firstFinish.complete(Unit)
            scope.coroutineContext.job.children.toList().joinAll()
            assertEquals("latest", vm.state.value.kernel.entries.single().rawLine)
            assertEquals("", vm.state.value.kernel.error)
        } finally { scope.cancel() }
    }

    @Test fun activeConnectionTransitionsToCompletedWithTimestampAndExpires() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        var nowMs = 1_765_260_000_000L
        var activePresent = true
        try {
            val client = ModuleApiClient(transport = TestApiTransport { _ ->
                if (activePresent) {
                    apiSuccess(
                        """
                        {
                          "running": true,
                          "upload_total": 100,
                          "download_total": 200,
                          "connections": [
                            {
                              "id": "conn-1",
                              "active": true,
                              "upload": 100,
                              "download": 200,
                              "start": "2026-12-09T06:00:00Z",
                              "chains": ["HK-01", "Proxy"],
                              "rule": "RuleSet",
                              "metadata": {
                                "network": "tcp",
                                "host": "example.com",
                                "destination_ip": "93.184.216.34",
                                "destination_port": "443",
                                "uid": 10200,
                                "process_path": "com.example.app"
                              }
                            }
                          ]
                        }
                        """.trimIndent()
                    )
                } else {
                    apiSuccess("""{"running":true,"upload_total":100,"download_total":200,"connections":[]}""")
                }
            })
            val vm = LogsViewModel(LogRepository(client, folder.root), scope, clockMs = { nowMs })
            vm.refreshConnections()
            val first = vm.state.value.connections.items.single()
            assertTrue(first.active)
            assertEquals(0L, first.completedAtMs)

            nowMs += 2_000L
            activePresent = false
            vm.refreshConnections()
            val completed = vm.state.value.connections.items.single()
            assertFalse(completed.active)
            assertEquals(nowMs, completed.completedAtMs)
            assertTrue(completed.completedTime.isNotEmpty())
            assertEquals(0L, completed.uploadSpeedBps)
            assertEquals(0L, completed.downloadSpeedBps)

            nowMs += 4 * 60 * 1000L
            vm.refreshConnections()
            assertTrue(vm.state.value.connections.items.isEmpty())
        } finally { scope.cancel() }
    }

    @Test fun clearConnectionsHidesExistingAndShowsSubsequentNewRequests() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        var nowMs = 1_765_260_000_000L
        var stage = 0
        try {
            val client = ModuleApiClient(transport = TestApiTransport { _ ->
                val json = when (stage) {
                    0 -> """
                        {
                          "running": true,
                          "connections": [
                            {
                              "id": "old-active",
                              "active": true,
                              "chains": ["direct"],
                              "metadata": {"network": "tcp", "destination_ip": "1.1.1.1", "destination_port": "443", "uid": 10200}
                            },
                            {
                              "id": "log-1-direct",
                              "active": false,
                              "start": "2026-12-09T06:00:00Z",
                              "chains": ["direct"],
                              "metadata": {"network": "tcp", "host": "old.example.com", "destination_port": "443", "uid": 10200}
                            }
                          ]
                        }
                    """.trimIndent()
                    else -> """
                        {
                          "running": true,
                          "connections": [
                            {
                              "id": "old-active",
                              "active": true,
                              "chains": ["direct"],
                              "metadata": {"network": "tcp", "destination_ip": "1.1.1.1", "destination_port": "443", "uid": 10200}
                            },
                            {
                              "id": "new-active",
                              "active": true,
                              "chains": ["HK-01", "Proxy"],
                              "metadata": {"network": "tcp", "host": "new.example.com", "destination_port": "443", "uid": 10201}
                            }
                          ]
                        }
                    """.trimIndent()
                }
                apiSuccess(json)
            })
            val vm = LogsViewModel(LogRepository(client, folder.root), scope, clockMs = { nowMs })
            vm.refreshConnections()
            assertEquals(2, vm.state.value.connections.items.size)

            nowMs += 1_000L
            vm.clearConnections()
            assertTrue(vm.state.value.connections.items.isEmpty())

            nowMs += 1_000L
            stage = 1
            vm.refreshConnections()
            val items = vm.state.value.connections.items
            assertEquals(1, items.size)
            assertEquals("new-active", items.single().id)
            assertTrue(items.single().active)
        } finally { scope.cancel() }
    }

    @Test fun kernelDirectConnectionsReportTrafficAndContributeToTotalSpeed() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        var nowMs = 1_765_260_000_000L
        var directUp = 1_000L
        var directDown = 10_000L
        try {
            val client = ModuleApiClient(transport = TestApiTransport { _ ->
                apiSuccess(
                    """
                    {
                      "running": true,
                      "upload_total": 0,
                      "download_total": 0,
                      "connections": [
                        {
                          "id": "kernel:10234|tcp|163.177.115.79:443",
                          "active": true,
                          "upload": $directUp,
                          "download": $directDown,
                          "start": "",
                          "chains": ["direct"],
                          "rule": "内核直连",
                          "metadata": {
                            "network": "tcp",
                            "type": "direct",
                            "destination_ip": "163.177.115.79",
                            "destination_port": "443",
                            "uid": 10234
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            })
            val vm = LogsViewModel(LogRepository(client, folder.root), scope, clockMs = { nowMs })
            vm.refreshConnections()

            nowMs += 2_000L
            directUp = 5_000L
            directDown = 110_000L
            vm.refreshConnections()

            val content = vm.state.value.connections
            val item = content.items.single()
            assertEquals(5_000L, item.uploadBytes)
            assertEquals(110_000L, item.downloadBytes)
            assertEquals(2_000L, item.uploadSpeedBps)
            assertEquals(50_000L, item.downloadSpeedBps)
            assertEquals(2_000L, content.uploadSpeedTotalBps)
            assertEquals(50_000L, content.downloadSpeedTotalBps)
            assertEquals(5_000L, content.uploadTotal)
            assertEquals(110_000L, content.downloadTotal)
        } finally { scope.cancel() }
    }
}
