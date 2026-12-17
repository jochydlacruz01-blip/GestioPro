package com.gestiopro.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gestiopro.app.data.local.ProductEntity

/**
 * Tarjeta de catálogo del punto de venta.
 * Usa directamente ProductEntity y el almacenamiento de fotos existente;
 * agregar un artículo sigue pasando por el callback del flujo de venta real.
 */
@Composable
internal fun IntelligentSalesProductCard(
    product: ProductEntity,
    formattedPrice: String,
    formattedStock: String,
    formattedMargin: String,
    onAdd: () -> Unit
) {
    Card(
        modifier = Modifier.width(158.dp).clickable(onClick = onAdd),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF092A32)),
        border = BorderStroke(1.dp, Color(0xFF00D7E8).copy(alpha = 0.42f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ProductCatalogThumbnail(
                productId = product.id,
                productName = product.name,
                modifier = Modifier.fillMaxWidth().height(92.dp)
                    .clip(RoundedCornerShape(11.dp))
            )
            Text(
                product.name,
                color = Color(0xFFE7FBFF),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                formattedPrice,
                color = Color(0xFF35E6F2),
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Stock", color = Color(0xFF91B9C0), fontSize = 10.sp)
                Text(formattedStock, color = Color(0xFFB8F3D5), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Margen", color = Color(0xFF91B9C0), fontSize = 10.sp)
                Text(formattedMargin, color = Color(0xFF9DE6B6), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "＋ AGREGAR AL CARRITO",
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF07515B)).padding(vertical = 8.dp),
                color = Color(0xFFB9FAFF),
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}
