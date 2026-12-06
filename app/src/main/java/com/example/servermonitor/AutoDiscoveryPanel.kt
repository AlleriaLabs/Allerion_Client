package com.example.servermonitor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class AutoDiscoveredService(
    val name: String, val category: String, val discoveryState: String, val runtimeState: String,
    val healthState: String, val configurationState: String, val confidence: Double,
    val endpointSummary: String, val sourceSummary: String
)
private data class AutoDiscoveryData(
    val platform: String = "Unknown", val lastScanState: String = "Not scanned",
    val count: Int = 0, val collectors: String = "", val items: List<AutoDiscoveredService> = emptyList(),
    val error: String? = null, val docker: DockerSummary? = null
)

private data class DockerContainerSummary(
    val id: String, val name: String, val image: String, val state: String,
    val health: String, val status: String, val ports: String
)
private data class DockerSummary(
    val available: Boolean, val version: String, val os: String,
    val running: Int, val stopped: Int, val count: Int,
    val errorCode: String, val containers: List<DockerContainerSummary>
)

private fun parseDocker(status: JSONObject, inventory: JSONObject): DockerSummary {
    val rows = inventory.optJSONArray("items")
    val containers = if (rows == null) emptyList() else (0 until rows.length()).mapNotNull { index ->
        val item = rows.optJSONObject(index) ?: return@mapNotNull null
        val ports = item.optJSONArray("ports")
        val portText = if (ports == null) "" else (0 until ports.length()).mapNotNull { portIndex ->
            val port = ports.optJSONObject(portIndex) ?: return@mapNotNull null
            val internal = port.optInt("private_port", -1)
            val external = port.optInt("public_port", -1)
            val protocol = port.optString("type").ifBlank { "tcp" }
            when {
                external > 0 && internal > 0 -> "$external → $internal/$protocol"
                internal > 0 -> "$internal/$protocol"
                else -> null
            }
        }.distinct().take(5).joinToString(" · ")
        DockerContainerSummary(
            item.optString("id"), item.optString("name").ifBlank { "Unnamed container" },
            item.optString("image"), item.optString("state").ifBlank { "unknown" },
            item.optString("health_state").ifBlank { "not_checked" },
            item.optString("status"), portText
        )
    }
    return DockerSummary(
        available = status.optBoolean("available", false),
        version = status.optString("version").ifBlank { "Unknown" },
        os = status.optString("os").ifBlank { "Unknown" },
        running = status.optInt("running_count", 0),
        stopped = status.optInt("stopped_count", 0),
        count = status.optInt("container_count", containers.size),
        errorCode = status.optString("error_code"), containers = containers
    )
}

private fun parseAutoDiscovery(status: JSONObject, services: JSONObject): AutoDiscoveryData {
    val rows = services.optJSONArray("items")
    val items = if (rows == null) emptyList() else (0 until rows.length()).mapNotNull { index ->
        val item = rows.optJSONObject(index) ?: return@mapNotNull null
        val endpoints = item.optJSONArray("endpoints")
        val endpointText = if (endpoints == null) "" else (0 until endpoints.length()).mapNotNull { endpointIndex ->
            val endpoint = endpoints.optJSONObject(endpointIndex) ?: return@mapNotNull null
            val port = endpoint.optInt("port", -1)
            if (port > 0) endpoint.optString("protocol").ifBlank { "tcp" } + "/" + port else null
        }.distinct().take(4).joinToString(" · ")
        val sources = item.optJSONArray("source")
        val sourceText = if (sources == null) "" else (0 until sources.length())
            .mapNotNull { sources.optString(it).takeIf { value -> value.isNotBlank() } }
            .distinct().joinToString(", ")
        AutoDiscoveredService(
            item.optString("name").ifBlank { "Unknown service" },
            item.optString("category").ifBlank { "other" },
            item.optString("discovery_state").ifBlank { "discovered" },
            item.optString("runtime_state").ifBlank { "unknown" },
            item.optString("health_state").ifBlank { "not_checked" },
            item.optString("configuration_state").ifBlank { "unconfigured" },
            item.optDouble("confidence", 0.0), endpointText, sourceText
        )
    }
    val scan = status.optJSONObject("last_scan")
    val collectors = status.optJSONObject("collectors")
    val collectorText = collectors?.keys()?.asSequence()?.mapNotNull { key ->
        val available = collectors.optJSONObject(key)?.optBoolean("available") ?: false
        "$key: " + if (available) "available" else "unavailable"
    }?.joinToString(" · ").orEmpty()
    return AutoDiscoveryData(
        platform = status.optString("platform").ifBlank { "Unknown" },
        lastScanState = scan?.optString("state")?.ifBlank { "Not scanned" } ?: "Not scanned",
        count = services.optInt("count", items.size), collectors = collectorText, items = items
    )
}

@Composable
fun AutoDiscoveryPanel(server: Server, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var data by remember(server.url, server.token) { mutableStateOf(AutoDiscoveryData()) }
    var loading by remember(server.url, server.token) { mutableStateOf(true) }
    var scanning by remember(server.url, server.token) { mutableStateOf(false) }
    var message by remember(server.url, server.token) { mutableStateOf<String?>(null) }
    var selectedContainerId by remember(server.url, server.token) { mutableStateOf<String?>(null) }
    var selectedContainerDetails by remember(server.url, server.token) { mutableStateOf<JSONObject?>(null) }
    var containerDetailsLoading by remember(server.url, server.token) { mutableStateOf(false) }
    var containerDetailsError by remember(server.url, server.token) { mutableStateOf<String?>(null) }

    suspend fun refreshDiscovery() {
        data = withContext(Dispatchers.IO) {
            val status = ApiClient.getJson(server.url, server.token, "/api/discovery/status", connectTimeoutMs = 3500, readTimeoutMs = 6000)
            val services = ApiClient.getJson(server.url, server.token, "/api/discovery/services", connectTimeoutMs = 3500, readTimeoutMs = 8000)
            val base = parseAutoDiscovery(status, services)
            val docker = try {
                val dockerStatus = ApiClient.getJson(server.url, server.token, "/api/docker/status", connectTimeoutMs = 3000, readTimeoutMs = 5000)
                val inventory = if (dockerStatus.optBoolean("available", false)) {
                    ApiClient.getJson(server.url, server.token, "/api/containers", connectTimeoutMs = 3000, readTimeoutMs = 6000)
                } else JSONObject()
                parseDocker(dockerStatus, inventory)
            } catch (_: Exception) { null }
            base.copy(docker = docker)
        }
    }

    LaunchedEffect(server.url, server.token) {
        loading = true
        try { refreshDiscovery(); message = null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { data = data.copy(error = friendlyError(error)) }
        finally { loading = false }
    }

    LaunchedEffect(server.url, server.token, selectedContainerId) {
        val containerId = selectedContainerId
        if (containerId.isNullOrBlank()) {
            selectedContainerDetails = null
            containerDetailsError = null
        } else {
            containerDetailsLoading = true
            containerDetailsError = null
            try {
                selectedContainerDetails = withContext(Dispatchers.IO) {
                    ApiClient.getJson(server.url, server.token, "/api/containers/$containerId", connectTimeoutMs = 3500, readTimeoutMs = 6000)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { selectedContainerDetails = null; containerDetailsError = friendlyError(error) }
            finally { containerDetailsLoading = false }
        }
    }

    Panel(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("AUTOMATIC DISCOVERY", color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                Text("Services found on this server", color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold)
                Text("Read-only inventory. A detected port does not prove that a service is healthy or configured.", color = Mut, fontSize = AppType.caption)
            }
            OutlinedButton(onClick = {
                scope.launch {
                    scanning = true; message = null
                    try {
                        val queued = withContext(Dispatchers.IO) {
                            ApiClient.getJson(server.url, server.token, "/api/discovery/scan", JSONObject(), connectTimeoutMs = 3500, readTimeoutMs = 6000)
                        }
                        val scanId = queued.optString("scan_id")
                        if (scanId.isBlank()) throw ApiException("The server did not return a scan ID.")
                        var finished = false
                        repeat(18) {
                            if (!finished) {
                                delay(1500)
                                val scan = withContext(Dispatchers.IO) {
                                    ApiClient.getJson(server.url, server.token, "/api/discovery/scans/$scanId", connectTimeoutMs = 3500, readTimeoutMs = 6000)
                                }
                                val state = scan.optString("state")
                                finished = state == "completed" || state == "failed"
                            }
                        }
                        refreshDiscovery()
                        message = if (finished) "Discovery scan finished." else "Scan is still running. Refresh in a moment."
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { message = friendlyError(error) }
                    finally { scanning = false }
                }
            }, enabled = !scanning && !loading) { Text(if (scanning) "Scanning…" else "Scan now") }
        }
        Spacer(Modifier.height(10.dp))
        when {
            loading -> Text("Loading discovered services…", color = Mut, fontSize = AppType.small)
            data.error != null -> {
                Text("Automatic discovery is not available on this server yet.", color = Amber, fontSize = AppType.small, fontWeight = FontWeight.SemiBold)
                Text(data.error!!, color = Mut, fontSize = AppType.caption)
            }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("PLATFORM", color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold)
                        Text(data.platform.replaceFirstChar { it.uppercase() }, color = Txt, fontSize = AppType.small)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("SERVICES FOUND", color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold)
                        Text(data.count.toString(), color = Txt, fontSize = AppType.small, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("LAST SCAN", color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold)
                        Text(data.lastScanState.replaceFirstChar { it.uppercase() }, color = Txt, fontSize = AppType.small)
                    }
                }
                if (data.collectors.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(data.collectors, color = Dim, fontSize = AppType.caption) }
                if (data.items.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("No listening services have been discovered yet. Run a scan to refresh the inventory.", color = Mut, fontSize = AppType.small)
                } else {
                    Spacer(Modifier.height(8.dp))
                    data.items.take(40).forEach { service ->
                        HorizontalDivider(color = Line.copy(alpha = 0.65f))
                        Column(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(service.name, color = Txt, fontSize = AppType.small, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(service.discoveryState.replace('_', ' '), color = Blue, fontSize = AppType.caption, fontWeight = FontWeight.Medium)
                            }
                            Text("${service.category} · ${service.runtimeState.replace('_', ' ')} · ${service.configurationState.replace('_', ' ')}", color = Mut, fontSize = AppType.caption)
                            if (service.endpointSummary.isNotBlank()) Text(service.endpointSummary, color = Mut, fontSize = AppType.caption)
                            Text("Confidence ${(service.confidence * 100).toInt()}% · Health ${service.healthState.replace('_', ' ')}" +
                                (if (service.sourceSummary.isNotBlank()) " · ${service.sourceSummary}" else ""), color = Dim, fontSize = AppType.caption)
                        }
                    }
                    if (data.items.size > 40) Text("Showing 40 of ${data.items.size} discovered entries.", color = Dim, fontSize = AppType.caption)
                }
            }
        }
        data.docker?.let { docker ->
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = Line.copy(alpha = 0.65f))
            Spacer(Modifier.height(10.dp))
            Text("DOCKER ENGINE", color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Text(if (docker.available) "Docker is available · v${docker.version}" else "Docker Engine is not available on this server",
                color = if (docker.available) Txt else Mut, fontSize = AppType.small, fontWeight = FontWeight.SemiBold)
            if (docker.available) {
                Text("${docker.running} running · ${docker.stopped} stopped · ${docker.count} total · ${docker.os}",
                    color = Mut, fontSize = AppType.caption)
                if (docker.containers.isEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("No containers were returned by Docker.", color = Mut, fontSize = AppType.caption)
                } else {
                    docker.containers.take(20).forEach { container ->
                        HorizontalDivider(color = Line.copy(alpha = 0.45f))
                        Column(
                            Modifier.fillMaxWidth().clickable {
                                selectedContainerId = if (selectedContainerId == container.id) null else container.id
                            }.padding(vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(container.name, color = Txt, fontSize = AppType.small, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f))
                                Text(container.state.replace('_', ' '), color = Blue, fontSize = AppType.caption)
                            }
                            Text(container.image, color = Mut, fontSize = AppType.caption)
                            Text("Health ${container.health.replace('_', ' ')}" +
                                (if (container.ports.isNotBlank()) " · ${container.ports}" else ""),
                                color = Dim, fontSize = AppType.caption)
                            if (selectedContainerId == container.id) {
                                when {
                                    containerDetailsLoading -> Text("Loading container details…", color = Mut, fontSize = AppType.caption)
                                    containerDetailsError != null -> Text(containerDetailsError!!, color = Amber, fontSize = AppType.caption)
                                    selectedContainerDetails != null -> {
                                        val detail = selectedContainerDetails!!
                                        Text("Engine state: ${detail.optString("engine_state", "unknown")} · Restarts: ${detail.optInt("restart_count", 0)}",
                                            color = Mut, fontSize = AppType.caption)
                                        Text("Exit code: ${if (detail.isNull("exit_code")) "—" else detail.optInt("exit_code")}",
                                            color = Mut, fontSize = AppType.caption)
                                        val networks = detail.optJSONArray("networks")
                                        if (networks != null && networks.length() > 0) {
                                            val names = (0 until networks.length()).map { networks.optString(it) }.filter { it.isNotBlank() }
                                            if (names.isNotEmpty()) Text("Networks: ${names.joinToString(", ")}", color = Dim, fontSize = AppType.caption)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (docker.containers.size > 20) Text("Showing 20 of ${docker.containers.size} containers.", color = Dim, fontSize = AppType.caption)
                }
            } else if (docker.errorCode.isNotBlank()) {
                Text("Docker status: ${docker.errorCode.replace('_', ' ')}", color = Dim, fontSize = AppType.caption)
            }
            Text("Read-only view. Allerion will not start, stop, restart, or modify containers.",
                color = Dim, fontSize = AppType.caption)
        }
        message?.let { Spacer(Modifier.height(6.dp)); Text(it, color = if (it.contains("finished")) Green else Amber, fontSize = AppType.caption) }
    }
}
