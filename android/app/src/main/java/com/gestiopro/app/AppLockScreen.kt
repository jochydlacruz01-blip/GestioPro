package com.gestiopro.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun AppLockedScreen(onUnlock: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF07111F), Color(0xFF0B2340), Color(0xFF21183F))))
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(92.dp).background(Color(0xFF08DFFF).copy(alpha = 0.14f), RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Security, contentDescription = null, tint = Color(0xFF08DFFF), modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("PrimordiaSyn", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(14.dp))
        Text(
            "Tu información está protegida. Desbloquea con la huella, rostro o credencial segura configurada en este dispositivo.",
            color = Color(0xFFB7DCE8),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(Modifier.height(26.dp))
        Button(
            onClick = onUnlock,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF08DFFF))
        ) {
            Text("Desbloquear", color = Color(0xFF071B2B), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun DeviceSecuritySetupScreen(onOpenSettings: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF07111F), Color(0xFF0B2340), Color(0xFF21183F))))
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(82.dp).background(Color(0xFF9B70FF).copy(alpha = 0.16f), RoundedCornerShape(25.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Security, contentDescription = null, tint = Color(0xFFB98CFF), modifier = Modifier.size(43.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("Protege tu dispositivo", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Text(
            "Para utilizar PrimordiaSyn debes configurar primero un bloqueo de pantalla seguro (PIN, patrón o contraseña) en Android. Después podrás desbloquear con la biometría si está configurada.",
            color = Color(0xFFB7DCE8),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9B70FF))
        ) {
            Text("Configurar seguridad", color = Color(0xFF071B2B), fontWeight = FontWeight.Bold)
        }
    }
}
