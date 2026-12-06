package com.example.servermonitor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private data class ServerModule(val id: String, val title: String, val description: String, val icon: Ic, val tint: Color)
private data class DiscoveredService(val name: String, val detail: String, val state: String)
private val serverModules = listOf(
    ServerModule("server", "Server Management", "Live health, resources, network and power", Ic.Server, Color(0xFF28D7E5)),
    ServerModule("live", "Live activity", "Connected clients and active sessions", Ic.Activity, Color(0xFF54D6B0)),
    ServerModule("users", "Account management", "Accounts, invitations and access controls", Ic.Heart, Color(0xFF9A8CFF)),
    ServerModule("requests", "Media requests", "Requests, status and availability", Ic.Download, Color(0xFFFFC477)),
    ServerModule("analytics", "Media analytics", "Usage trends and service reports", Ic.Chart, Color(0xFF8FB8FF)),
    ServerModule("adguard", "AdGuard Management", "DNS protection, clients and filtering", Ic.Plug, Color(0xFF7ED7C5))
)

private fun advertisedFeature(caps: JSONObject?, integrations: JSONObject?, id: String): Boolean {
    val keys = when (id) {
        "live" -> listOf("live_users", "jellyfin_live_users")
        "users" -> listOf("user_management", "jellyfin_user_management", "jfago")
        "requests" -> listOf("allervue_requests", "seerr_requests", "jellyseerr")
        "analytics" -> listOf("jellyfin_analysis", "jellyfin_analytics", "allerflux")
        "adguard" -> listOf("adguard", "adguard_management")
        else -> emptyList()
    }
    val features = caps?.optJSONObject("features") ?: caps
    if (keys.any { key -> features?.optBoolean(key, false) == true }) return true
    val items = integrations?.optJSONArray("items") ?: integrations?.optJSONArray("integrations") ?: JSONArray()
    val terms = when (id) {
        "live" -> listOf("live users", "jellyfin")
        "users" -> listOf("user management", "jfa-go", "jfago")
        "requests" -> listOf("allervue", "seerr", "jellyseerr")
        "analytics" -> listOf("allerflux", "jellyfin analysis", "jellyfin analytics")
        "adguard" -> listOf("adguard")
        else -> emptyList()
    }
    for (i in 0 until items.length()) {
        val item = items.optJSONObject(i) ?: continue
        val name = (item.optString("name") + " " + item.optString("id") + " " + item.optString("type")).lowercase()
        val configured = item.optBoolean("configured", false) || item.optBoolean("enabled", false) || item.optString("status").equals("connected", true)
        if (configured && terms.any { name.contains(it) }) return true
    }
    return false
}

private fun metricText(json: JSONObject, suffix: String = "%", vararg keys: String): String {
    for (key in keys) {
        if (json.has(key) && !json.isNull(key)) {
            val value = json.opt(key)
            if (value is Number) return "%.1f".format(value.toDouble()) + suffix
            if (value is String && value.isNotBlank()) return value
        }
    }
    return "—"
}

@Composable
fun ServerModuleHub(server: Server, onBack: () -> Unit, onOpenModule: (String) -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    var loading by remember(server.url, server.token) { mutableStateOf(true) }
    var error by remember(server.url, server.token) { mutableStateOf<String?>(null) }
    var stats by remember(server.url, server.token) { mutableStateOf<JSONObject?>(null) }
    var supported by remember(server.url, server.token) { mutableStateOf(setOf<String>()) }
    var discoveredServices by remember(server.url, server.token) { mutableStateOf<List<DiscoveredService>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(server.url, server.token, refresh) {
        loading = true; error = null
        try {
            val result = withContext(Dispatchers.IO) {
                val live = ApiClient.getJson(server.url, server.token, "/api/stats", connectTimeoutMs = 4000, readTimeoutMs = 6000)
                if (!live.has("cpu")) throw ApiException("Monitoring service did not return valid server statistics.")
                val caps = runCatching { ApiClient.getJson(server.url, server.token, "/api/capabilities", connectTimeoutMs = 2500, readTimeoutMs = 4000) }.getOrNull()
                val integrations = runCatching { ApiClient.getJson(server.url, server.token, "/api/integrations", connectTimeoutMs = 2500, readTimeoutMs = 4000) }.getOrNull()
                Triple(live, caps, integrations)
            }
            stats = result.first
            supported = setOf("server") + serverModules.filter { it.id != "server" && advertisedFeature(result.second, result.third, it.id) }.map { it.id }
            val items = result.third?.optJSONArray("items") ?: result.third?.optJSONArray("integrations") ?: JSONArray()
            discoveredServices = (0 until items.length()).mapNotNull { index ->
                val item = items.optJSONObject(index) ?: return@mapNotNull null
                val name = item.optString("name").ifBlank { item.optString("display_name") }.ifBlank { item.optString("id") }.ifBlank { item.optString("type") }
                if (name.isBlank()) return@mapNotNull null
                val state = item.optString("status").ifBlank {
                    when {
                        item.optBoolean("configured", false) || item.optBoolean("enabled", false) -> "Configured"
                        else -> "Not configured"
                    }
                }
                val detail = item.optString("description").ifBlank { item.optString("type").takeIf { it.isNotBlank() } ?: "Discovered integration" }
                DiscoveredService(name, detail, state)
            }.distinctBy { it.name.lowercase() }
        } catch (e: Exception) { stats = null; supported = emptySet(); discoveredServices = emptyList(); error = friendlyError(e) }
        finally { loading = false }
    }
    val online = stats != null
    Column(Modifier.fillMaxSize().background(Bg).systemBarsPadding()) {
        HubHeader(onSettings = onEdit, onBack = onBack, showSettings = true)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("SERVER WORKSPACE", color = Red, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.7.sp)
                    Text(server.name, color = Txt, fontSize = AppType.displaySmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(server.url, color = Mut, fontSize = AppType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconBtn(Ic.Refresh, "Refresh server status", onClick = { refresh++ })
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Status(online)
                Text(if (loading) "Checking services…" else if (online) "Connected · ${supported.size} modules available" else "Connection unavailable", color = Mut, fontSize = AppType.caption)
            }
            if (loading && stats == null) Panel { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Connecting to ${server.name}", color = Mut, fontSize = AppType.small) } }
            error?.let { Panel { Text("Server connection failed", color = Txt, fontWeight = FontWeight.Bold); Text(it, color = Mut, fontSize = AppType.small); TextButton(onClick = onEdit) { Text("Review connection settings") } } }
            stats?.let { live ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkspaceMetric("CPU", metricText(live, "%", "cpu"), Ic.Cpu, Modifier.weight(1f))
                    WorkspaceMetric("MEMORY", metricText(live, "%", "ram", "memory"), Ic.Memory, Modifier.weight(1f))
                    WorkspaceMetric("TEMP", metricText(live, "°C", "temp", "temperature"), Ic.Thermo, Modifier.weight(1f))
                }
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("SYSTEM STATUS", color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp); Text(live.optString("hostname", live.optString("host", server.name)), color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold) }
                        PulseDot(Green, true, 7.dp); Text("HEALTHY", color = Green, fontSize = AppType.micro, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { Text("Uptime  " + live.optString("uptime", live.optString("uptime_human", "Monitoring active")), color = Mut, fontSize = AppType.caption); Text("Cores  " + live.optString("cores", "—"), color = Mut, fontSize = AppType.caption) }
                }
            }
            Text("AVAILABLE MODULES", color = Dim, fontSize = AppType.caption, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            if (!loading && online) {
                serverModules.filter { it.id in supported }.forEachIndexed { index, module ->
                    Panel(Modifier.staggerIn(index), onClick = { onOpenModule(module.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(48.dp).background(module.tint.copy(alpha = 0.12f), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) { Icon24(module.icon, module.tint, 23.dp) }
                            Spacer(Modifier.width(13.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { Text(module.title, color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold); Text(module.description, color = Mut, fontSize = AppType.small) }
                            Icon24(Ic.ChevronD, Dim, 19.dp, Modifier.graphicsLayer { rotationZ = -90f })
                        }
                    }
                }
                if (supported.size == 1 && discoveredServices.isEmpty()) Panel { Text("No additional integrations detected", color = Txt, fontWeight = FontWeight.SemiBold); Text("This server is still monitored for its core health and performance. Optional modules appear when supported services are advertised.", color = Mut, fontSize = AppType.small) }
                if (discoveredServices.isNotEmpty()) {
                    Text("DISCOVERED SERVICES", color = Dim, fontSize = AppType.caption, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    discoveredServices.forEachIndexed { index, service ->
                        Panel(Modifier.staggerIn(index)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(38.dp).background(Blue.copy(alpha = 0.12f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                    Icon24(Ic.Plug, Blue, 19.dp)
                                }
                                Spacer(Modifier.width(11.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(service.name, color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(service.detail, color = Mut, fontSize = AppType.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Text(service.state, color = if (service.state.equals("connected", true) || service.state.equals("configured", true) || service.state.equals("running", true)) Green else Dim,
                                    fontSize = AppType.micro, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                AccountAccessPanel(server)
            }
            Spacer(Modifier.height(26.dp))
        }
    }
}

@Composable
private fun WorkspaceMetric(label: String, value: String, icon: Ic, modifier: Modifier) {
    Panel(modifier) { Icon24(icon, Red, 18.dp); Spacer(Modifier.height(8.dp)); Text(label, color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.sp); Text(value, color = Txt, fontSize = AppType.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
private fun AccountAccessPanel(server: Server) {
    val scope = rememberCoroutineScope()
    var revision by remember(server.url) { mutableIntStateOf(0) }
    var users by remember(server.url, server.token) { mutableStateOf<List<String>>(emptyList()) }
    var error by remember(server.url, server.token) { mutableStateOf<String?>(null) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(server.url, server.token, revision) {
        try {
            val result = withContext(Dispatchers.IO) {
                ApiClient.getJson(server.url, server.token, "/api/auth/users", connectTimeoutMs = 4000, readTimeoutMs = 6000)
            }
            val list = result.optJSONArray("users") ?: JSONArray()
            users = (0 until list.length()).mapNotNull { list.optJSONObject(it)?.optString("username") }
            error = null
        } catch (e: Exception) {
            users = emptyList()
            error = e.message ?: "Administrator access is required to manage accounts."
        }
    }
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("SERVER ACCOUNTS", color = Dim, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Text("Individual access", color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.Bold)
            Text("Create separate logins for people who need access to this server.", color = Mut, fontSize = AppType.small)
            if (error != null) {
                Text(error!!, color = Dim, fontSize = AppType.caption)
            } else {
                users.forEach { item ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(item, color = Txt, fontSize = AppType.small, modifier = Modifier.weight(1f))
                        Text("ACTIVE", color = Green, fontSize = AppType.micro, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedTextField(username, { username = it }, label = { Text("New username") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                OutlinedTextField(password, { password = it }, label = { Text("Temporary password · 12+ characters") }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                Button(onClick = {
                    creating = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                ApiClient.getJson(server.url, server.token, "/api/auth/users", body = JSONObject()
                                    .put("username", username.trim()).put("password", password).put("role", "user"))
                            }
                            username = ""
                            password = ""
                            revision++
                        } catch (e: Exception) {
                            error = e.message ?: "Could not create account."
                        } finally { creating = false }
                    }
                }, enabled = !creating && username.length >= 3 && password.length >= 12,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Txt)) {
                    Text(if (creating) "Creating…" else "Create user account")
                }
            }
        }
    }
}
