package com.gestiopro.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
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
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SecurityBrandMark(92.dp, Color(0xFF08DFFF))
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
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF08DFFF)),
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 9.dp,
                pressedElevation = 13.dp,
                focusedElevation = 11.dp,
                hoveredElevation = 11.dp
            )
        ) {
            Text("Desbloquear", color = Color(0xFF071B2B), fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun DeviceSecuritySetupScreen(onOpenSettings: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF07111F), Color(0xFF0B2340), Color(0xFF21183F))))
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SecurityBrandMark(82.dp, Color(0xFFB98CFF))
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
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9B70FF))
        ) {
            Text("Configurar seguridad", color = Color(0xFF071B2B), fontWeight = FontWeight.Bold, maxLines = 2, softWrap = true, textAlign = TextAlign.Center)
        }
    }
}


@Composable
private fun SecurityBrandMark(size: androidx.compose.ui.unit.Dp, accent: Color) {
    Box(
        modifier = Modifier.size(size)
            .background(
                Brush.linearGradient(listOf(Color(0xFF06283D), Color(0xFF123F72), Color(0xFF102044))),
                RoundedCornerShape(size * 0.28f)
            )
            .border(
                androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.72f)),
                RoundedCornerShape(size * 0.28f)
            ),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.layout.Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text("P", color = Color(0xFF37E1D1), fontSize = (size.value * 0.48f).sp, fontWeight = FontWeight.Black)
            Text("S", color = Color(0xFFF5C45D), fontSize = (size.value * 0.48f).sp, fontWeight = FontWeight.Black)
        }
        Box(
            Modifier.align(Alignment.BottomEnd)
                .padding(4.dp)
                .size(size * 0.30f)
                .background(Color(0xFF07182D), androidx.compose.foundation.shape.CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Lock, contentDescription = "Seguridad del dispositivo", tint = accent, modifier = Modifier.size(size * 0.18f))
        }
    }
}
