package com.example.servermonitor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class DockerContainerTile(val name: String, val state: String)

@Composable
fun DockerContainersPanel(server: Server) {
    var containers by remember(server.url, server.token) { mutableStateOf<JSONObject?>(null) }
    var loading by remember(server.url, server.token) { mutableStateOf(true) }
    var error by remember(server.url, server.token) { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(server.url, server.token, refresh) {
        loading = true
        error = null
        try {
            val result = withContext(Dispatchers.IO) {
                val capabilities = ApiClient.getJson(server.url, server.token, "/api/capabilities", connectTimeoutMs = 3500, readTimeoutMs = 5000)
                if (!capabilities.optJSONObject("features")?.optBoolean("containers", false).orFalse()) {
                    throw ApiException("Docker visibility is not enabled by this server.")
                }
                ApiClient.getJson(server.url, server.token, "/api/containers", connectTimeoutMs = 4000, readTimeoutMs = 7000)
            }
            containers = result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            error = friendlyError(e)
        } finally {
            loading = false
        }
    }

    val rows = containers?.optJSONArray("items")
    val tiles = (0 until (rows?.length() ?: 0)).mapNotNull { index ->
        val item = rows?.optJSONObject(index) ?: return@mapNotNull null
        DockerContainerTile(
            name = item.optString("name").ifBlank { "Unnamed container" },
            state = item.optString("state").ifBlank { "unknown" }
        )
    }
    val running = tiles.count { it.state.equals("running", true) }
    val stopped = tiles.size - running

    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label("Docker Engine")
                Text("Containers on this server", color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = { refresh++ }, enabled = !loading) {
                Text(if (loading) "Loading…" else "Refresh", color = Red)
            }
        }

        if (loading && containers == null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Reading Docker Engine…", color = Mut, fontSize = AppType.small)
            }
        } else if (error != null && containers == null) {
            Spacer(Modifier.height(8.dp))
            Text("Docker containers are unavailable", color = Amber, fontWeight = FontWeight.SemiBold, fontSize = AppType.small)
            Text(error!!, color = Mut, fontSize = AppType.caption)
        } else {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DockerMetric("TOTAL", tiles.size.toString(), Modifier.weight(1f))
                DockerMetric("RUNNING", running.toString(), Modifier.weight(1f))
                DockerMetric("STOPPED", stopped.toString(), Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            if (tiles.isEmpty()) {
                Text("Docker is connected, but no containers were returned.", color = Mut, fontSize = AppType.small)
            } else {
                tiles.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { container ->
                            DockerContainerGridTile(container, Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
            Text("Read-only Docker inventory", color = Dim, fontSize = AppType.caption)
        }
    }
}

@Composable
private fun DockerContainerGridTile(container: DockerContainerTile, modifier: Modifier = Modifier) {
    val isRunning = container.state.equals("running", true)
    val statusColor = if (isRunning) Green else Amber
    Surface(
        modifier = modifier.heightIn(min = 132.dp),
        color = Surf2,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            if (isRunning) Green.copy(alpha = 0.16f) else Dim.copy(alpha = 0.24f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = Red.copy(alpha = 0.12f)
                ) {
                    Box(
                        modifier = Modifier.size(42.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon24(Ic.Plug, Red, 24.dp)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = statusColor.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PulseDot(statusColor, isRunning, 6.dp)
                        Text(
                            text = container.state.replaceFirstChar { it.uppercase() },
                            color = statusColor,
                            fontSize = AppType.caption,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Text(
                text = container.name,
                color = Txt,
                fontSize = AppType.bodyStrong,
                fontWeight = FontWeight.SemiBold,
                lineHeight = AppType.bodyStrong,
                softWrap = true
            )
        }
    }
}

private fun Boolean?.orFalse(): Boolean = this == true

@Composable
private fun DockerMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = Surf2,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = Mut, fontSize = AppType.micro, fontWeight = FontWeight.Bold)
            Text(value, color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.Bold)
        }
    }
}
