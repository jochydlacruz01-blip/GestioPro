package com.gestiopro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gestiopro.app.data.local.DashboardSummary
import com.gestiopro.app.data.local.GestionProDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

private val Navy = Color(0xFF07152F)
private val Panel = Color(0xFF10264A)
private val Blue = Color(0xFF1677F8)
private val Gold = Color(0xFFFFC629)
private val Muted = Color(0xFFB9C8DF)
private val Green = Color(0xFF28C987)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = GestionProDatabase.getInstance(applicationContext)
        setContent { GestionProApp(database) }
    }
}

@Composable
private fun GestionProApp(database: GestionProDatabase) {
    var refreshKey by remember { mutableStateOf(0) }
    var summary by remember { mutableStateOf<DashboardSummary?>(null) }
    var loadError by remember { mutableStateOf(false) }

    LaunchedEffect(database, refreshKey) {
        loadError = false
        try {
            summary = withContext(Dispatchers.IO) {
                database.gestionProDao().dashboardSummary(LocalDate.now().toString())
            }
        } catch (_: Exception) {
            loadError = true
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Blue,
        secondary = Gold,
        background = Navy,
        surface = Panel,
        onBackground = Color.White,
        onSurface = Color.White
    )) {
        Surface(modifier = Modifier.fillMaxSize(), color = Navy) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item { Header() }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MetricCard(
                                "Ventas de hoy",
                                summary?.let { formatMoney(it.salesTodayCents) } ?: "—",
                                "Ventas no anuladas",
                                Blue,
                                Modifier.weight(1f)
                            )
                            MetricCard(
                                "Por cobrar",
                                summary?.let { formatMoney(it.receivablesCents) } ?: "—",
                                "Saldo pendiente real",
                                Color(0xFFD98516),
                                Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MetricCard(
                                "Clientes",
                                summary?.customerCount?.toString() ?: "—",
                                "Registros guardados",
                                Green,
                                Modifier.weight(1f)
                            )
                            MetricCard(
                                "Productos activos",
                                summary?.activeProductCount?.toString() ?: "—",
                                "En el catálogo",
                                Color(0xFF7655D9),
                                Modifier.weight(1f)
                            )
                        }
                    }
                }
                item {
                    SectionCard(
                        "Estado de los datos",
                        when {
                            loadError -> listOf("No se pudieron leer los datos locales.", "Comprueba el almacenamiento e inténtalo de nuevo.")
                            summary == null -> listOf("Cargando información guardada…")
                            else -> listOf("Panel conectado a la base local Room.", "Las cifras se calculan desde ventas, clientes y productos registrados.")
                        }
                    )
                }
                item {
                    Button(
                        onClick = { refreshKey++ },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Actualizar resumen") }
                }
                item {
                    Text(
                        "GestiónPro Android · Datos locales en este dispositivo",
                        color = Muted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 24.dp)
                    )
                }
            }
        }
    }
}

private fun formatMoney(cents: Long): String {
    val formatter = NumberFormat.getNumberInstance(Locale("es", "DO")).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    return "RD$ " + formatter.format(cents / 100.0)
}

@Composable
private fun Header() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text("GestiónPro", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
            Text("Tu negocio en control", color = Muted, fontSize = 13.sp)
        }
        Box(
            modifier = Modifier.background(Panel, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp)
        ) { Text("●", color = Green, fontSize = 14.sp) }
    }
}

@Composable
private fun MetricCard(title: String, value: String, detail: String, accent: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = Muted, fontSize = 12.sp)
            Text(value, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(detail, color = accent, fontSize = 11.sp)
        }
    }
}

@Composable
private fun SectionCard(title: String, lines: List<String>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            lines.forEach { line ->
                Text(line, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 5.dp))
            }
        }
    }
}
