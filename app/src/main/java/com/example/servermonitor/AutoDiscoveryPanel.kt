package com.example.servermonitor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
    val error: String? = null
)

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

private fun AutoDiscoveredService.isConfigured() =
    configurationState.equals("configured", ignoreCase = true)

private fun AutoDiscoveredService.needsAttention(): Boolean {
    val health = healthState.lowercase()
    val runtime = runtimeState.lowercase()
    return health in setOf("unhealthy", "critical", "degraded", "failed", "error") ||
        runtime in setOf("failed", "error", "crashed")
}

@Composable
fun AutoDiscoveryPanel(server: Server, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var data by remember(server.url, server.token) { mutableStateOf(AutoDiscoveryData()) }
    var loading by remember(server.url, server.token) { mutableStateOf(true) }
    var scanning by remember(server.url, server.token) { mutableStateOf(false) }
    var message by remember(server.url, server.token) { mutableStateOf<String?>(null) }
    var search by remember(server.url, server.token) { mutableStateOf("") }
    var selectedFilter by remember(server.url, server.token) { mutableStateOf("All") }
    var expandedServices by remember(server.url, server.token) { mutableStateOf(emptySet<String>()) }
    var visibleLimit by remember(server.url, server.token) { mutableIntStateOf(30) }

    suspend fun refreshDiscovery() {
        data = withContext(Dispatchers.IO) {
            val status = ApiClient.getJson(server.url, server.token, "/api/discovery/status", connectTimeoutMs = 3500, readTimeoutMs = 6000)
            val services = ApiClient.getJson(server.url, server.token, "/api/discovery/services", connectTimeoutMs = 3500, readTimeoutMs = 8000)
            parseAutoDiscovery(status, services)
        }
    }

    LaunchedEffect(server.url, server.token) {
        loading = true
        try { refreshDiscovery(); message = null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { data = data.copy(error = friendlyError(error)) }
        finally { loading = false }
    }

    val configuredCount = data.items.count { it.isConfigured() }
    val attentionCount = data.items.count { it.needsAttention() }
    val setupCount = data.items.size - configuredCount
    val filteredItems = data.items.filter { service ->
        val matchesSearch = search.isBlank() ||
            service.name.contains(search, ignoreCase = true) ||
            service.category.contains(search, ignoreCase = true) ||
            service.endpointSummary.contains(search, ignoreCase = true) ||
            service.sourceSummary.contains(search, ignoreCase = true)
        val matchesFilter = when (selectedFilter) {
            "Configured" -> service.isConfigured()
            "Needs setup" -> !service.isConfigured()
            "Attention" -> service.needsAttention()
            else -> true
        }
        matchesSearch && matchesFilter
    }
    val visibleItems = filteredItems.take(visibleLimit)
    val groupedItems = visibleItems.groupBy { it.category.ifBlank { "other" } }.toSortedMap()

    Panel(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("AUTOMATIC DISCOVERY", color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                Text("Discovered services", color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold)
                Text("Read-only inventory of services detected on this server.", color = Mut, fontSize = AppType.caption)
            }
            OutlinedButton(onClick = {
                scope.launch {
                    scanning = true
                    message = null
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
            }, enabled = !scanning && !loading) {
                Text(if (scanning) "Scanning…" else "Scan now")
            }
        }

        Spacer(Modifier.height(12.dp))
        when {
            loading -> Text("Loading discovered services…", color = Mut, fontSize = AppType.small)
            data.error != null -> {
                Text("Automatic discovery is not available on this server yet.", color = Amber, fontSize = AppType.small, fontWeight = FontWeight.SemiBold)
                Text(data.error!!, color = Mut, fontSize = AppType.caption)
            }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DiscoveryMetric("TOTAL", data.items.size.toString(), Modifier.weight(1f))
                    DiscoveryMetric("CONFIGURED", configuredCount.toString(), Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DiscoveryMetric("NEEDS SETUP", setupCount.toString(), Modifier.weight(1f))
                    DiscoveryMetric("ATTENTION", attentionCount.toString(), Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Platform", color = Mut, fontSize = AppType.caption)
                    Spacer(Modifier.width(5.dp))
                    Text(data.platform.replaceFirstChar { it.uppercase() }, color = Txt, fontSize = AppType.caption, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.weight(1f))
                    Text("Last scan: ${data.lastScanState.replace('_', ' ')}", color = Mut, fontSize = AppType.caption)
                }
                if (data.collectors.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(data.collectors, color = Dim, fontSize = AppType.micro)
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it; visibleLimit = 30 },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Search services, categories, ports…") },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    listOf("All", "Needs setup", "Configured", "Attention").forEach { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter; visibleLimit = 30 },
                            label = { Text(filter, fontSize = AppType.caption) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("RESULTS", color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${filteredItems.size} services", color = Mut, fontSize = AppType.caption)
                }
                if (filteredItems.isEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (data.items.isEmpty()) "No listening services have been discovered yet. Run a scan to refresh the inventory."
                        else "No services match this search or filter.",
                        color = Mut, fontSize = AppType.small
                    )
                } else {
                    groupedItems.forEach { (category, services) ->
                        Spacer(Modifier.height(8.dp))
                        Text(category.replace('_', ' ').uppercase(), color = Blue, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        services.forEach { service ->
                            val expanded = expandedServices.contains(service.name + service.endpointSummary)
                            Column(
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        val key = service.name + service.endpointSummary
                                        expandedServices = if (expanded) expandedServices - key else expandedServices + key
                                    }
                                    .padding(vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(service.name, color = Txt, fontSize = AppType.small, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            listOfNotNull(
                                                service.endpointSummary.takeIf { it.isNotBlank() },
                                                service.runtimeState.replace('_', ' ').takeIf { it.isNotBlank() }
                                            ).joinToString("  ·  ").ifBlank { "No endpoint details" },
                                            color = Mut, fontSize = AppType.caption
                                        )
                                    }
                                    val statusLabel = when {
                                        service.needsAttention() -> "Attention"
                                        service.isConfigured() -> "Configured"
                                        else -> "Needs setup"
                                    }
                                    Text(
                                        statusLabel,
                                        color = when (statusLabel) { "Attention" -> Amber; "Configured" -> Green; else -> Blue },
                                        fontSize = AppType.caption,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(if (expanded) "−" else "+", color = Mut, fontSize = AppType.bodyStrong)
                                }
                                if (expanded) {
                                    Text("Discovery: ${service.discoveryState.replace('_', ' ')}  ·  Health: ${service.healthState.replace('_', ' ')}", color = Mut, fontSize = AppType.caption)
                                    Text("Configuration: ${service.configurationState.replace('_', ' ')}  ·  Confidence: ${(service.confidence * 100).toInt()}%", color = Mut, fontSize = AppType.caption)
                                    if (service.sourceSummary.isNotBlank()) Text("Detected by: ${service.sourceSummary}", color = Dim, fontSize = AppType.caption)
                                }
                            }
                            HorizontalDivider(color = Line.copy(alpha = 0.55f))
                        }
                    }
                    if (filteredItems.size > visibleItems.size) {
                        TextButton(
                            onClick = { visibleLimit = (visibleLimit + 30).coerceAtMost(filteredItems.size) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Show more (${filteredItems.size - visibleItems.size} remaining)") }
                    }
                }
            }
        }
        message?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = if (it.contains("finished")) Green else Amber, fontSize = AppType.caption)
        }
    }
}

@Composable
private fun DiscoveryMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = Mut, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
            Text(value, color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.Bold)
        }
    }
}
