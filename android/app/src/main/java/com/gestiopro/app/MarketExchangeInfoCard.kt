package com.gestiopro.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val BANCO_CENTRAL_MARKET_URL =
    "https://www.bancentral.gov.do/a/CustomView/2538-mercado-cambiario"

/**
 * Compact, read-only shortcut to the Banco Central's official exchange-market
 * publication. It deliberately does not cache or invent rates and does not
 * participate in any business currency, price, inventory, or accounting flow.
 */
@Composable
fun MarketExchangeInfoCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(BANCO_CENTRAL_MARKET_URL))
                )
            },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.48f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF15506A), Color(0xFF142B50), Color(0xFF1D2048), Color(0xFF30204F))
                    )
                )
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.CurrencyExchange,
                contentDescription = null,
                tint = Color(0xFF08DFFF)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Mercado cambiario USD/DOP",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Consulta tasas oficiales de referencia y cotizaciones de compra y venta en el Banco Central.",
                    color = Color(0xFFC2D5EE),
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
                Text(
                    text = "Abrir información oficial",
                    color = Color(0xFF5CE7FF),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Icon(
                imageVector = Icons.Filled.OpenInNew,
                contentDescription = "Abrir Banco Central",
                tint = Color(0xFF5CE7FF)
            )
        }
    }
}
