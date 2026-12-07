package com.example.servermonitor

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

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
    val count = rows?.length() ?: 0
    val running = (0 until count).count { rows?.optJSONObject(it)?.optString("state") == "running" }
    val stopped = count - running

    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label("Docker Engine")
                Text("Containers on this server", color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold)
                Text("Read-only container inventory", color = Mut, fontSize = AppType.caption)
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
                DockerMetric("TOTAL", count.toString(), Modifier.weight(1f))
                DockerMetric("RUNNING", running.toString(), Modifier.weight(1f))
                DockerMetric("STOPPED", stopped.toString(), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Text("SOURCE  ·  Docker Engine API", color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold)
            if (count == 0) {
                Spacer(Modifier.height(8.dp))
                Text("Docker is connected, but no containers were returned.", color = Mut, fontSize = AppType.small)
            } else {
                for (index in 0 until count) {
                    val item = rows?.optJSONObject(index) ?: continue
                    val name = item.optString("name").ifBlank { "Unnamed container" }
                    val state = item.optString("state", "unknown")
                    val ports = item.optJSONArray("ports")
                    val portText = if (ports == null || ports.length() == 0) "No published ports" else
                        (0 until ports.length()).mapNotNull { portIndex ->
                            val port = ports.optJSONObject(portIndex) ?: return@mapNotNull null
                            val publicPort = if (port.isNull("public_port")) "" else port.optString("public_port") + " → "
                            val privatePort = if (port.isNull("private_port")) "?" else port.optString("private_port")
                            publicPort + privatePort + "/" + port.optString("type", "tcp")
                        }.distinct().joinToString(" · ")
                    HorizontalDivider(color = Line.copy(alpha = 0.65f), modifier = Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(name, color = Txt, fontSize = AppType.small, fontWeight = FontWeight.SemiBold)
                            Text(item.optString("image"), color = Mut, fontSize = AppType.caption, maxLines = 2)
                            Text(portText, color = Dim, fontSize = AppType.caption)
                            Text("Status: " + item.optString("status", state), color = Mut, fontSize = AppType.caption)
                        }
                        Text(
                            state.replaceFirstChar { it.uppercase() },
                            color = if (state == "running") Green else Amber,
                            fontSize = AppType.caption,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Text("Container controls are disabled. Allerion only reads Docker status and metadata.", color = Dim, fontSize = AppType.caption)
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
